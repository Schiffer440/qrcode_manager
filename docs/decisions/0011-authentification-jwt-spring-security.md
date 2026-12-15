# 0011 — Authentification : Spring Security, BCrypt et jeton JWT

- **Statut** : Proposée
- **Date** : 2026-12-15

## Contexte
Le front envoie déjà `POST /api/auth/login` (`{ mail, motDePasse }`), garde le jeton reçu et l'ajoute à chaque appel (`Authorization: Bearer …`, `authInterceptor`), puis restaure la session par `GET /api/auth/me`. Le back n'a aucune de ces routes : avec `make dev`, la connexion échoue en 404.

Constat sur le back actuel (`develop`) :
- aucune authentification ni vérification de rôle : toutes les routes sont publiques. N'importe qui peut créer un compte `ADMIN` (`POST /api/comptes`) ou signer pour un autre élève (`PUT /api/emargements/{id}/eleves/{id}/signer`) ;
- le mot de passe est stocké tel quel dans `compte.mdp`. Le commentaire de `CompteService` (« le front envoie déjà sa valeur hachée ») est faux : le front envoie le mot de passe en clair, ce qui est normal dans HTTPS.

L'ADR 0003 a déjà tranché que **Spring gère seul l'authentification et les droits** (Supabase ne sert que de base PostgreSQL).

## Décision

### Mots de passe
- Hachés **côté back** avec BCrypt (`PasswordEncoder` de Spring Security), à la création du compte. Le front envoie le mot de passe en clair dans HTTPS, et ne hache rien.
- Vérifiés à la connexion par `passwordEncoder.matches(saisi, compte.mdp)`.
- Le mot de passe n'est jamais journalisé ni renvoyé par l'API (déjà le cas pour `CompteResponse`).

### Jeton
- **JWT signé HMAC (HS256)** avec un secret `JWT_SECRET` (au moins 32 octets aléatoires), lu dans l'environnement : jamais dans le code, différent en local et en déploiement.
- Contenu : `sub` = id du compte, `role`, `iat`, `exp`. Rien d'autre : un JWT est lisible par quiconque le détient.
- Durée de vie : **8 heures** (une journée de cours). Pas de jeton de rafraîchissement : à l'expiration, on se reconnecte.
- Émis avec `NimbusJwtEncoder.withSecretKey(...)`, vérifié par le *resource server* de Spring Security avec `NimbusJwtDecoder.withSecretKey(...)` (signature, expiration, algorithme imposé).
- API sans état : pas de session serveur (`SessionCreationPolicy.STATELESS`). La protection CSRF est désactivée, ce qui est sans risque ici puisque le jeton passe par un en-tête et jamais par un cookie.

### Routes
- `POST /api/auth/login` (public) :
  - recherche du compte par mail, sans tenir compte de la casse ;
  - **même réponse 401** pour un mail inconnu et un mauvais mot de passe. Pour un mail inconnu, on fait quand même une comparaison BCrypt sur un haché factice, pour que le temps de réponse ne trahisse pas l'existence du compte ;
  - **429** après 5 échecs en 15 minutes pour un même mail. Le compteur est en mémoire et repart de zéro après une connexion réussie ;
  - succès : `LoginResponse { token, compte }`, comme dans le contrat.
- `GET /api/auth/me` (connecté) : relit le compte en base à partir du `sub`. Un compte supprimé ne peut donc plus rien faire, même avec un jeton encore valable. Renvoie `Compte`, avec la promotion pour un étudiant.
- Erreurs 401 et 403 au format problem details (RFC 9457), comme le reste de l'API. Il faut pour cela un `AuthenticationEntryPoint` et un `AccessDeniedHandler` dédiés, car Spring Security renvoie par défaut un corps vide.

### Droits, toujours vérifiés côté back
1. **Rôle, par route**, dans la `SecurityFilterChain` (le claim `role` devient l'autorité `ROLE_<role>`) :

   | Routes | Accès |
   |---|---|
   | `POST /api/auth/login`, `GET /api/actuator/health` | public |
   | `/api/comptes`, `/api/profs`, `/api/eleves`, écriture sur `/api/promotions` et `/api/salles` | `ADMIN` |
   | gestion des cours et des feuilles | `PROF` |
   | signature, historique (`/api/me/...`) | `ETUDIANT` |
   | tout le reste | connecté |

2. **Propriété, dans les services** : un prof n'agit que sur **ses** cours, un étudiant que sur les cours de **sa** promo et sur **sa** ligne d'émargement. L'identité vient toujours du jeton, jamais d'un id passé dans l'URL ou le corps. Exemple : la signature d'un élève ne prend plus d'`eleveId` dans l'URL.
3. Le rôle d'un compte est contrôlé à la création : seulement `ETUDIANT`, `PROF` ou `ADMIN`, au lieu d'une chaîne libre comme aujourd'hui.

### Dépendances (Spring Boot 4.2)
- `spring-boot-starter-security`, `spring-boot-starter-security-oauth2-resource-server` ;
- en test : `spring-boot-starter-security-test`.

Noms vérifiés le 2026-12-15 :
- [liste des starters Spring Boot 4.2.0](https://docs.spring.io/spring-boot/reference/using/build-systems.html). L'ancien `spring-boot-starter-oauth2-resource-server` est déprécié au profit du nouveau nom ;
- [guide de migration Spring Boot 4.0](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide), section « Deprecated Starters » ;
- [Javadoc `NimbusJwtEncoder`, Spring Security 7.2.0](https://docs.spring.io/spring-security/reference/api/java/org/springframework/security/oauth2/jwt/NimbusJwtEncoder.html) : `withSecretKey` existe depuis la 7.0.

## Conséquences
- **Front** : aucun changement, il suit déjà ce contrat. Seul le jeton des mocks (`mock-token-<id>`) diffère, et il ne doit pas être repris (voir `AGENTS.md`).
- **Comptes existants** : les mots de passe en clair ne fonctionneront plus. En local, on recrée les comptes (données de démo avec mots de passe hachés). Sur Supabase, il faudra soit les recréer, soit les hacher par une migration (voir « Points ouverts »).
- **Configuration** : `JWT_SECRET` à ajouter dans `.env.example` (valeur de dev), dans `docker-compose.yml` et dans la CI. **Pas de valeur par défaut dans `application.properties`** : le back refuse de démarrer sans secret, plutôt que de tourner en déploiement avec un secret connu de tous.
- **Pas de déconnexion côté serveur** : un jeton volé reste valable jusqu'à son expiration (8 h au plus). Changer `JWT_SECRET` invalide tous les jetons d'un coup.
- **Jeton en `localStorage`** : il serait lisible par un script injecté (XSS). Deux protections limitent ce risque : la Content-Security-Policy de `frontend/public/_headers` (aucun script en ligne ni tiers, appels réseau limités au même domaine), et l'absence de `innerHTML` dans l'application. Cette règle de relecture figure déjà chez `relecteur-securite`.
- **Limite de tentatives en mémoire** : elle est perdue au redémarrage et ne couvre qu'une seule instance du back, ce qui suffit pour ce projet.
- **Commentaires à corriger** : ceux de `CompteService` et de `Compte` sur le « mot de passe haché par le front ».
- **Tests back à écrire** (JUnit, vraie base, `Clock` injectée pour l'expiration) :
  - connexion réussie ;
  - mauvais mot de passe et mail inconnu, avec un corps de réponse identique ;
  - 429 ;
  - jeton expiré, jeton signé avec une autre clé et jeton `alg: none`, tous refusés ;
  - mauvais rôle (403) ;
  - cours d'un autre prof et ligne d'un autre élève (403) ;
  - mot de passe jamais présent dans une réponse.

## Mise en œuvre (branche `feat/authentification`)
**Fait**
- **Configuration** : `SecurityConfig` (règles par rôle, jetons, BCrypt, erreurs 401/403 au format problem details) et `HorlogeConfig` (horloge injectée).
- **Code** : `AuthController` (`/api/auth/login`, `/api/auth/me`), `AuthService`, `JetonService`, `LimiteurTentativesConnexion`.
- **Comptes** : `CompteService` hache avec BCrypt, et le rôle est limité aux trois valeurs prévues.
- **Données de démo** (`db/demo/R__comptes_demo.sql`, en local uniquement) : les mêmes comptes que les mocks, mot de passe `demo1234`.
- **Tests** : `AuthControllerTest` et `LimiteurTentativesConnexionTest`.

**Reste à faire**
- **Contrôle de propriété dans les services** (point 2 des droits). Par exemple, `PUT /api/emargements/{id}/eleves/{eleveId}/signer` est réservé aux étudiants, mais ne vérifie pas encore que `eleveId` est celui du jeton.
- **Format des erreurs** : le `GlobalExceptionHandler` existant renvoie un format `ApiError` différent du contrat (problem details) pour les autres erreurs.

## Points ouverts
- **Premier compte admin en déploiement** : il faut une ligne SQL avec un haché BCrypt généré hors de la base, ou une commande dédiée. Seul un admin pouvant créer des comptes, il faut ce premier compte pour démarrer.
- **Mots de passe en clair déjà sur Supabase** : `crypt(mdp, gen_salt('bf'))` de l'extension `pgcrypto` produit des hachés BCrypt `$2a$`, que `BCryptPasswordEncoder` sait lire. À vérifier avant d'en faire une migration : sur Supabase, l'extension est installée dans le schéma `extensions`.
- **Double authentification et mot de passe oublié** (envoi de mail par Brevo) : hors périmètre de cette fiche.

## Alternatives écartées
- **Hacher le mot de passe dans le front** : le haché devient le mot de passe. Quiconque lit la colonne `mdp` se connecte en le renvoyant tel quel. Le serveur ne contrôle plus ni le sel ni le coût du hachage. Le transport est déjà protégé par HTTPS.
- **Vérifier le mot de passe dans le front** : il faudrait envoyer les mots de passe au navigateur, et la vérification se contourne depuis la console ou avec un simple `curl`.
- **Session serveur et cookie `HttpOnly`** : le cookie est illisible par un script et permet une vraie déconnexion. Mais il faut gérer le CSRF, et le front (Netlify) et l'API sont sur deux domaines différents. Le cookie serait donc tiers (`SameSite=None`), bloqué par certains navigateurs. Enfin, le front est déjà écrit pour un jeton `Bearer`.
- **Supabase Auth** : les droits seraient définis à deux endroits, et le développement dépendrait du cloud. Déjà écarté par l'ADR 0003.
- **Jeton opaque stocké en base** : révocable à tout moment, mais il demande une table et une lecture en base à chaque requête. À envisager si la déconnexion côté serveur devient nécessaire.
- **Signature RSA (RS256)** : utile quand un autre service doit vérifier les jetons sans pouvoir en créer. Ici, le même back signe et vérifie : HS256 suffit.
- **Serveur d'identité dédié (Keycloak…)** : disproportionné pour le projet et ses 4 après-midis.
