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
- **JWT signé HMAC (HS256)** avec un secret `JWT_SECRET` (au moins 32 octets aléatoires), lu dans l'environnement : jamais dans le code, propre à chaque poste et différent en déploiement. Aucune valeur par défaut nulle part : `make setup` en génère une dans `.env`, et le back refuse de démarrer avec un secret absent, trop court ou déjà paru dans le dépôt.
- Contenu : `sub` = id du compte, `role` (pour information), `iat`, `exp`. Rien d'autre : un JWT est lisible par quiconque le détient.
- Durée de vie : **8 heures** (une journée de cours). À 8 h pile, le jeton est déjà refusé (RFC 7519, § 4.1.4 : « on or after which the JWT MUST NOT be accepted ») ; le validateur fourni par Spring l'accepte encore pendant cette dernière seconde, d'où un validateur à nous. Pas de jeton de rafraîchissement : à l'expiration, on se reconnecte.
- **Le compte est relu en base à chaque requête** (une lecture par clé primaire) : les droits viennent du rôle stocké, pas du claim `role`. Un compte supprimé est refusé (401) et un rôle retiré prend effet immédiatement, sans attendre l'expiration du jeton.
- Émis avec `NimbusJwtEncoder.withSecretKey(...)`, vérifié par le *resource server* de Spring Security avec `NimbusJwtDecoder.withSecretKey(...)` (signature, expiration, algorithme imposé).
- API sans état : pas de session serveur (`SessionCreationPolicy.STATELESS`). La protection CSRF est désactivée, ce qui est sans risque ici puisque le jeton passe par un en-tête et jamais par un cookie.

### Routes
- `POST /api/auth/login` (public) :
  - recherche du compte par mail, sans tenir compte de la casse ;
  - **même réponse 401** pour un mail inconnu et un mauvais mot de passe. Chaque refus fait exactement un calcul BCrypt : pour un mail inconnu, un mot de passe trop long ou un haché stocké qui n'est pas au format BCrypt, la comparaison se fait avec un haché factice. Sinon, le temps de réponse trahirait l'existence du compte ;
  - **429** au-delà de 5 tentatives en 15 minutes pour un même compte. Ce sont les tentatives qui sont comptées, en une seule opération atomique avant la vérification du mot de passe : sinon, des requêtes simultanées passeraient toutes pendant que BCrypt calcule. La clé est l'id du compte trouvé en base (sinon le mail saisi) : PostgreSQL retrouve le même compte pour des variantes du mail (casse, « ı » pour « i »), qui ne doivent pas donner chacune 5 essais. Le compteur est en mémoire et repart de zéro après une connexion réussie ;
  - succès : `LoginResponse { token, compte }`, comme dans le contrat.
- `GET /api/auth/me` (connecté) : renvoie le compte du `sub` (`Compte`, avec la promotion pour un étudiant).
- Erreurs 401 et 403 au format problem details (RFC 9457), comme le reste de l'API. Il faut pour cela un `AuthenticationEntryPoint` et un `AccessDeniedHandler` dédiés, car Spring Security renvoie par défaut un corps vide.

### Droits, toujours vérifiés côté back
1. **Rôle, par route**, dans la `SecurityFilterChain` (le rôle relu en base devient l'autorité `ROLE_<role>`) :

   | Routes | Accès |
   |---|---|
   | `POST /api/auth/login`, `GET /api/actuator/health` | public |
   | `GET /api/auth/me`, lecture des cours, des promotions et des salles | connecté |
   | `/api/comptes`, `/api/profs`, `/api/eleves`, écriture sur `/api/promotions` et `/api/salles` | `ADMIN` |
   | gestion des cours et des feuilles | `PROF` |
   | signature, historique (`/api/me/...`) | `ETUDIANT` |
   | toute autre route | **refusée** : une nouvelle route doit être ajoutée volontairement, avec son rôle |

2. **Propriété, dans les services** : un prof n'agit que sur **ses** cours, un étudiant que sur les cours de **sa** promo et sur **sa** ligne d'émargement. L'identité vient toujours du jeton, jamais d'un id passé dans l'URL ou le corps. Exemple : la signature d'un élève ne prend plus d'`eleveId` dans l'URL.
3. Le rôle d'un compte est contrôlé à la création : seulement `ETUDIANT`, `PROF` ou `ADMIN`, au lieu d'une chaîne libre comme aujourd'hui.

### Dépendances (Spring Boot 4.2)
- `spring-boot-starter-security`, `spring-boot-starter-security-oauth2-resource-server`.
- Pas de `spring-boot-starter-security-test` : les tests utilisent de vrais jetons, obtenus par la connexion ou signés avec la clé du serveur.

Noms vérifiés le 2026-12-15 :
- [liste des starters Spring Boot 4.2.0](https://docs.spring.io/spring-boot/reference/using/build-systems.html). L'ancien `spring-boot-starter-oauth2-resource-server` est déprécié au profit du nouveau nom ;
- [guide de migration Spring Boot 4.0](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide), section « Deprecated Starters » ;
- [Javadoc `NimbusJwtEncoder`, Spring Security 7.2.0](https://docs.spring.io/spring-security/reference/api/java/org/springframework/security/oauth2/jwt/NimbusJwtEncoder.html) : `withSecretKey` existe depuis la 7.0.

## Conséquences
- **Front** : aucun changement, il suit déjà ce contrat. Seul le jeton des mocks (`mock-token-<id>`) diffère, et il ne doit pas être repris (voir `AGENTS.md`).
- **Comptes existants** : les mots de passe en clair ne fonctionneront plus. En local, on recrée les comptes (données de démo avec mots de passe hachés). Sur Supabase, il faudra soit les recréer, soit les hacher par une migration (voir « Points ouverts »).
- **Configuration** : `JWT_SECRET` vide dans `.env.example`, généré par `make setup` dans `.env`, exigé par `docker-compose.yml` (`${JWT_SECRET:?…}`), généré à chaque exécution dans la CI. **Aucune valeur par défaut** : une valeur écrite dans un fichier commité serait publique, donc utilisable pour fabriquer des jetons ADMIN.
- **Pas de déconnexion côté serveur** : un jeton volé reste valable jusqu'à son expiration (8 h au plus). Changer `JWT_SECRET` invalide tous les jetons d'un coup.
- **Jeton en `localStorage`** : il serait lisible par un script injecté (XSS). Deux protections limitent ce risque : la Content-Security-Policy de `frontend/public/_headers` (aucun script en ligne ni tiers, appels réseau limités au même domaine), et l'absence de `innerHTML` dans l'application. Cette règle de relecture figure déjà chez `relecteur-securite`.
- **Limite de tentatives en mémoire** : elle est perdue au redémarrage et ne couvre qu'une seule instance du back, ce qui suffit pour ce projet.
- **Une lecture en base par requête authentifiée** : c'est le prix d'une révocation immédiate (compte supprimé ou rétrogradé), négligeable pour ce projet.

## Mise en œuvre (branche `feat/authentification`)
**Fait**
- **Configuration** : `SecurityConfig` (règles par rôle, refus par défaut, jetons, expiration stricte, BCrypt, erreurs 401/403 au format problem details), `ConvertisseurJetonCompte` (compte relu à chaque requête) et `HorlogeConfig` (horloge injectée).
- **Code** : `AuthController` (`/api/auth/login`, `/api/auth/me`), `AuthService`, `JetonService`, `LimiteurTentativesConnexion`.
- **Comptes** : `CompteService` hache avec BCrypt, et le rôle est limité aux trois valeurs prévues.
- **Données de démo** (`db/demo/R__comptes_demo.sql`, en local uniquement) : les mêmes comptes que les mocks, mot de passe `demo1234`.
- **Tests** : `AuthControllerTest` (dont la matrice des rôles, ligne par ligne), `ExpirationJetonTest` (horloge réglable : 8 h, contenu du jeton), `AuthServiceTest` (calculs BCrypt comptés), `LimiteurTentativesConnexionTest` (dont les tentatives simultanées) et `SecurityConfigTest`. Chaque règle a été cassée volontairement pour vérifier qu'un test échoue.

**Reste à faire avant tout déploiement**
- **Contrôle de propriété dans les services** (point 2 des droits). Aujourd'hui, **n'importe quel PROF** peut lire, modifier, supprimer ou clôturer les cours et feuilles des autres formateurs (`/api/cours/**`, `/api/emargements/**`), tout ETUDIANT lit tous les cours, et `PUT /api/emargements/{id}/eleves/{eleveId}/signer` ne vérifie pas que `eleveId` est celui du jeton.
- **Format des erreurs** : le `GlobalExceptionHandler` existant renvoie un format `ApiError` différent du contrat (problem details) pour les autres erreurs.

## Points ouverts
- **Premier compte admin en déploiement** : il faut une ligne SQL avec un haché BCrypt généré hors de la base, ou une commande dédiée. Seul un admin pouvant créer des comptes, il faut ce premier compte pour démarrer.
- **Mots de passe en clair déjà sur Supabase** :
  - **d'abord vérifier la liste des comptes et leurs rôles**, et supprimer ceux qui ne sont pas légitimes : tant que `POST /api/comptes` était public, n'importe qui a pu créer un compte ADMIN. Aujourd'hui ces comptes ne peuvent pas se connecter (leur mot de passe en clair ne passe pas BCrypt) ; les hacher en masse les rendrait utilisables ;
  - ensuite, `crypt(mdp, gen_salt('bf', 10))` de l'extension `pgcrypto` produit des hachés BCrypt `$2a$`, que `BCryptPasswordEncoder` sait lire. Le coût **10** est indispensable : la valeur par défaut de `gen_salt('bf')` est 6, et ces comptes répondraient environ 16 fois plus vite que les autres, ce qui révélerait leur existence. À vérifier avant d'en faire une migration : sur Supabase, l'extension est installée dans le schéma `extensions`.
- **Comptes de démo dans le jar de production** : `db/demo` est dans `src/main/resources`, seule `FLYWAY_LOCATIONS` l'empêche d'être appliqué. Si cette variable était recopiée de Compose vers le déploiement, `admin@ecole.fr` / `demo1234` existerait sur Supabase. À sécuriser (profil Spring `demo`, ou refus au démarrage hors base locale).
- **Mails en double selon la casse** : la contrainte `unique (mail)` tient compte de la casse ; deux comptes `Alice@…` et `alice@…` provoqueraient une erreur 500 à la connexion. Une migration devra ajouter un index unique sur `lower(mail)`, après nettoyage.
- **Pas de limite par adresse IP** : la connexion reste exposée à la saturation (chaque essai coûte un calcul BCrypt) et à l'essai d'un même mot de passe sur tous les comptes. À traiter au reverse proxy du déploiement.
- **Double authentification et mot de passe oublié** (envoi de mail par Brevo) : hors périmètre de cette fiche.

## Alternatives écartées
- **Hacher le mot de passe dans le front** : le haché devient le mot de passe. Quiconque lit la colonne `mdp` se connecte en le renvoyant tel quel. Le serveur ne contrôle plus ni le sel ni le coût du hachage. Le transport est déjà protégé par HTTPS.
- **Vérifier le mot de passe dans le front** : il faudrait envoyer les mots de passe au navigateur, et la vérification se contourne depuis la console ou avec un simple `curl`.
- **Session serveur et cookie `HttpOnly`** : le cookie est illisible par un script et permet une vraie déconnexion. Mais il faut gérer le CSRF, et le front (Netlify) et l'API sont sur deux domaines différents. Le cookie serait donc tiers (`SameSite=None`), bloqué par certains navigateurs. Enfin, le front est déjà écrit pour un jeton `Bearer`.
- **Supabase Auth** : les droits seraient définis à deux endroits, et le développement dépendrait du cloud. Déjà écarté par l'ADR 0003.
- **Jeton opaque stocké en base** : révocable à tout moment, mais il demande une table et une lecture en base à chaque requête. À envisager si la déconnexion côté serveur devient nécessaire.
- **Signature RSA (RS256)** : utile quand un autre service doit vérifier les jetons sans pouvoir en créer. Ici, le même back signe et vérifie : HS256 suffit.
- **Serveur d'identité dédié (Keycloak…)** : disproportionné pour le projet et ses 4 après-midis.
