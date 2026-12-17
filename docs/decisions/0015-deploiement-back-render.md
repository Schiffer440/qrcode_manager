# 0015 — Déploiement du back sur Render, à partir du Dockerfile

- **Statut** : Proposée
- **Date** : 2026-12-17

## Contexte
Le front part sur Netlify, mais Netlify n'exécute pas de JVM : l'API Spring Boot doit être hébergée ailleurs. La base est Supabase (ADR 0003). Le back a déjà un `backend/Dockerfile` (build Maven puis image JRE 21, utilisateur non root).

Render n'a pas d'environnement Java natif (Node, Python, Ruby, Go, Rust, Elixir seulement) : une application Java s'y déploie avec Docker. Render construit lui-même l'image depuis GitHub, sans Docker sur nos postes.

## Décision
- **Render, service web Docker**, décrit dans `render.yaml` à la racine du dépôt (Blueprint) : `rootDir: backend`, région Francfort, branche `main`, déploiement automatique une fois la CI au vert (`autoDeployTrigger: checksPass`).
- **Port** : Render impose le sien par la variable `PORT` (10000 par défaut). `server.port=${PORT:8080}` : rien ne change en local.
- **Mémoire** : `-XX:MaxRAMPercentage=75` dans l'`ENTRYPOINT`, pour que le tas suive la limite du conteneur et pas la mémoire de la machine hôte.
- **Sonde de santé** : `/api/actuator/health`. Render n'envoie du trafic à une nouvelle version qu'une fois la sonde en 2xx ; sinon l'ancienne reste en ligne (abandon au bout de 15 min).
- **Variables** :
  - `DB_URL`, `DB_USER`, `DB_PASSWORD` : chaîne « Session pooler » de Supabase (IPv4), saisies à la création du Blueprint ;
  - `JWT_SECRET` généré par Render (256 bits en base64, 44 caractères, au-dessus du minimum de 32 octets) ;
  - `BREVO_API_KEY` saisie à la création ;
  - `TZ=Europe/Paris`.
  - **Pas de `SPRING_FLYWAY_BASELINE_ON_MIGRATE`** : Flyway crée tout le schéma Supabase depuis V1, comme en local et en CI. Cela remplace la consigne de l'ADR 0010 pour le premier déploiement.
    - Au 2026-12-17, les tables existent sur Supabase mais ne contiennent **aucune donnée**. Si elles ont été créées à la main (pas de table `flyway_schema_history`), on les **supprime** et Flyway les recrée : rien à perdre, et le schéma déployé est garanti identique au dépôt.
    - Le baseline est écarté parce qu'il suppose, sans le vérifier, que le schéma fait à la main correspond exactement à une version des migrations. Le dashboard a déjà divergé du dépôt (V3 « rattrapage », `constraints.sql` lancé à la main) : avec un baseline en V1, V2 à V4 rejoueraient des changements peut-être déjà faits (échec au démarrage), ou en sauteraient d'autres (schéma différent du local, sans erreur visible).
    - Sans l'option, des tables présentes sans historique Flyway arrêtent le démarrage avec un message explicite (« non-empty schema … without schema history table ») : rien ne se passe en silence.
  - **Jamais `FLYWAY_LOCATIONS`** : la valeur de `docker-compose.yml` chargerait les comptes de démo (`demo1234`) en production.
- **Front sur Netlify** (`netlify.toml` à la racine : `base = "frontend"`, `npm run build`, publication de `dist/emargement/browser`, Node de `frontend/.nvmrc`). Il appelle `/api` en relatif : `frontend/public/_redirects` relaie `/api/*` vers l'URL Render (statut 200 = proxy), **avant** la règle de l'application Angular, car Netlify applique la première règle qui correspond. Même origine pour le navigateur : la CSP de `_headers` (`connect-src 'self'`) reste valable.
  - **CORS quand même ouvert au site Netlify** (`CORS_ORIGINES` dans `render.yaml`, propriété `app.cors.origines`). Constaté au premier déploiement : le navigateur envoie l'en-tête `Origin` sur tout POST, PATCH ou DELETE, même vers sa propre origine, et le proxy le transmet tel quel. Spring le compare à l'hôte de Render, conclut à une requête d'une autre origine et la refuse en 403 « Invalid CORS request » : connexion, signature et toute modification étaient bloquées, alors que les GET passaient. Écarté : faire croire à Spring qu'il est sur l'hôte Netlify en lisant les en-têtes `X-Forwarded-*` (`server.forward-headers-strategy`). Le service Render est joignable directement, sans passer par Netlify : n'importe qui pourrait fabriquer ces en-têtes, et leur transmission par Netlify n'est pas documentée. Le joker `*` est refusé au démarrage (`CorsProperties`), et un nouveau site (domaine personnalisé) doit être ajouté à la variable.

- **API REST de Supabase fermée (migration V5)** : Supabase expose le schéma `public` par son API REST, avec une clé publique ; selon l'âge du projet, les tables créées par Flyway peuvent recevoir les droits des rôles `anon` et `authenticated`, ce qui rendrait la table `compte` (mails, hachés) lisible et toutes les tables modifiables sans passer par Spring. L'application n'utilise pas cette API :
  - RLS activée **sans politique** sur les 8 tables : un rôle non propriétaire ne voit aucune ligne et n'écrit rien. Spring, propriétaire des tables, n'y est pas soumis (jamais de `FORCE ROW LEVEL SECURITY`) ;
  - sur Supabase seulement (rôles absents en local et en CI), retrait de tous les droits de `anon` et `authenticated` sur les tables existantes : la RLS ne couvre pas `TRUNCATE`, ni l'historique de Flyway ;
  - l'historique de Flyway ne peut pas recevoir la RLS : Flyway garde un verrou sur cette table depuis une autre connexion pendant la migration, et un `ALTER TABLE` dessus attend indéfiniment (constaté : démarrage bloqué) ;
  - vérifié sur une base jetable reproduisant Supabase (propriétaire non superutilisateur, rôles `anon`/`authenticated` avec droits par défaut) : le propriétaire lit et écrit, `anon` voit 0 ligne, ne modifie rien, ne peut ni insérer ni lire l'historique ; un second démarrage ne rejoue rien. `SecuriteBaseTest` échoue sur une base en V4 et passe en V5 ;
  - chaque nouvelle table doit activer sa RLS dans sa migration (règle dans `AGENTS.md`, contrôlée par `SecuriteBaseTest`).

## Conséquences
Mesuré le 2026-12-17 avec l'image du projet limitée comme l'offre gratuite (`docker run -m 512m --cpus 0.1`, base locale) :

| Mesure | Résultat |
|---|---|
| Démarrage jusqu'à la sonde `UP` | **372 s** (Spring : « Started in 334 s ») |
| Mémoire après démarrage | 277 Mo sur 512 |
| Première connexion (BCrypt + JIT à froid) | 13 s |
| Connexions suivantes | 2,2 s |

- Avec 0,1 CPU, Spring met environ **6 minutes** à démarrer. Or l'offre gratuite met le service en veille après 15 min sans trafic : la première personne qui arrive attend plusieurs minutes, et ses requêtes peuvent expirer au proxy Netlify. Pour une démo en offre gratuite, appeler `/api/actuator/health` une dizaine de minutes avant. La limite appliquée par Render est peut-être moins stricte que `--cpus 0.1` (non vérifié) : la durée réelle s'affiche dans les journaux Render (« Started … in N seconds »).
- Netlify coupe une requête relayée au bout de **26 s** (documentation « Rewrites and proxies ») : pendant le réveil du back, le front reçoit des erreurs, pas une attente.
- Les en-têtes de `_headers` ne s'appliquent pas aux réponses relayées : c'est Spring qui fixe les siens (Spring Security envoie déjà `Cache-Control: no-store` et `X-Content-Type-Options`). Netlify peut mettre en cache une réponse relayée qui porte un `ETag` ou un `Last-Modified` : l'API n'en envoie pas, à garder ainsi.
- La documentation Netlify ne dit pas explicitement que l'en-tête `Authorization` est transmis par le proxy : à vérifier au premier déploiement (une connexion puis une page protégée).
- Une offre payante avec plus de CPU, sans mise en veille, supprime ce problème ; le changement se fait par `plan` dans `render.yaml`, sans autre modification.
- Sur l'offre gratuite, Render peut redémarrer le service à tout moment, et il n'y a pas de disque persistant (aucun impact : rien n'est écrit sur disque, tout est en base).
- Les tentatives de connexion sont limitées par compte, en mémoire : un redémarrage remet les compteurs à zéro.

## Avant le premier déploiement
La base Supabase ne contient aucune donnée : les points ouverts des ADR 0011 et 0012 sur les données existantes (doublons qui feraient échouer V2, comptes illégitimes, mots de passe en clair) ne se posent plus. Il reste :
- si `public` ne contient pas de table `flyway_schema_history`, supprimer les tables existantes (SQL Editor : `drop table … cascade`, après avoir vérifié qu'elles sont vides) pour que Flyway les recrée ;
- Flyway refuse aussi un schéma `public` qui ne contient qu'une fonction. Supabase y installe `rls_auto_enable()`, appelée par l'event trigger `ensure_rls` (RLS activée à chaque `CREATE TABLE` dans `public`) : la déplacer plutôt que la supprimer, `alter function public.rls_auto_enable() set schema extensions;` (le trigger la référence par son identifiant et continue de fonctionner) ;
- prévoir la création du premier compte ADMIN (haché BCrypt généré hors de la base) : sans lui, personne ne peut se connecter ni créer de compte.

## Mise en ligne
1. Fusionner `develop` dans `main` (les deux plateformes déploient `main`).
2. **Render** : New → Blueprint (pas « New Web Service » : un service créé à la main ignore `render.yaml` et cherche un `Dockerfile` à la racine du dépôt) → ce dépôt, branche `main`. Saisir `DB_URL`, `DB_USER`, `DB_PASSWORD` (Supabase → Connect → « Session pooler », URL convertie au format `jdbc:postgresql://…?sslmode=require`) et `BREVO_API_KEY`. Attendre la sonde verte, puis noter l'URL du service.
3. Reporter cette URL dans `frontend/public/_redirects` (PR habituelle) : Render ajoute un suffixe aléatoire au nom du service (`https://emargement-api-z403.onrender.com` au premier déploiement, le 2026-12-17).
4. **Netlify** : importer le dépôt depuis GitHub, branche `main`, champs de build laissés vides (`netlify.toml` fait foi).
5. Vérifier : `https://<site>.netlify.app/api/actuator/health` répond `UP` (le proxy fonctionne), puis connexion et page protégée (l'en-tête `Authorization` passe le proxy).

## Alternatives écartées
- **Railway sans Dockerfile (Railpack)** : des échecs de build sont signalés avec Java 21, à contourner par une configuration propre à Railway ; le Dockerfile reste plus prévisible et identique au local.
- **Google Cloud Run** : quota gratuit large, mais compte Google Cloud avec carte bancaire et configuration plus lourde.
- **Serveur loué (VPS)** : HTTPS, redémarrage et mises à jour à notre charge.
- **Réduire le démarrage (CDS, `TieredStopAtLevel=1`, initialisation paresseuse)** : possible plus tard ; l'initialisation paresseuse repousserait les erreurs de configuration du démarrage (bloqué par la sonde) à la première requête.
