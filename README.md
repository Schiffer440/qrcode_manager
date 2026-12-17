# Émargement — application d'émargement par QR code

L'administration planifie les cours. Le formateur ouvre l'émargement, pointe les présents et leur demande de signer. Sur ordinateur, l'étudiant voit un QR code qui change toutes les 10 secondes : il le scanne pour signer au doigt sur son téléphone, après connexion, ou signe directement sur l'ordinateur. Le formateur suit les signatures en direct.

## Structure

```
backend/    API Spring Boot 4 (Java 21), servie sous /api
frontend/   Application Angular 22 (Vitest + mocks MSW)
docker-compose.yml   PostgreSQL 17, Mailpit, back, front
Makefile    Commandes rapides (`make` pour la liste)
```

## Démarrage rapide (nouveau PC)

Prérequis : Docker avec Docker Compose v2. Node 22.22+ et Java 21 ne sont nécessaires que pour travailler hors Docker.

```bash
make setup   # vérifie Docker, crée .env, construit les images
make dev     # lance tout, avec rechargement automatique des sources
```

| Service | URL |
|---|---|
| Front | http://localhost:4200 |
| API | http://localhost:8080/api (santé : `/api/actuator/health`) |
| Mailpit (emails interceptés) | http://localhost:8025 |

`make help` liste toutes les commandes : logs, tests, shell psql, lancement front/back hors Docker...

## Travailler sur le front sans le back : les mocks

Les appels à `/api` peuvent être interceptés par [MSW](https://mswjs.io) avec un faux back-end en mémoire qui applique les mêmes règles (rôles, 401/403, jeton QR, signature...) :

```bash
make front-mock   # hors Docker
make mock         # dans Docker
```

Comptes de démo (mot de passe `demo1234`), proposés en un clic sur la page de connexion en mode mock :

| Mail | Rôle | Pour tester |
|---|---|---|
| `prof@ecole.fr` | Formateur (Claire Martin) | ses 2 cours du jour, promo B3 Dev |
| `prof2@ecole.fr` | Formateur (Thomas Nguyen) | un cours d'une autre promo (droits : pas d'accès aux cours de Claire) |
| `alice@ecole.fr`, `bob@ecole.fr`, `ines@ecole.fr` | Étudiants B3 Dev | cours de leur promo, fenêtre de signature |
| `chloe@ecole.fr` | Étudiante B1 Cyber | ne voit que le cours de sa promo |
| `admin@ecole.fr` | Administration | pas encore d'écran |

Ces comptes n'existent que dans les mocks (`frontend/src/mocks/data.ts`) et sont absents du build de production.

### Tester une feuille d'émargement de bout en bout (mode mock)

En mode mock, la base de démo est **partagée entre les onglets** du navigateur, et chaque onglet a **sa propre session**. On peut donc jouer le formateur et les élèves côte à côte, dans **une même fenêtre** :

> Pas de navigation privée pour un seul des rôles : une fenêtre privée a son propre stockage, donc sa propre base de démo, et l'élève n'y verrait jamais le cours du formateur. Les deux onglets doivent aussi avoir exactement la même adresse (`localhost:4200` et `127.0.0.1:4200` ne partagent pas leurs données).


1. Onglet 1 : connexion `prof@ecole.fr`, puis **Créer un cours de test** (il commence maintenant, promo B3 Dev).
2. **Ouvrir la feuille d'émargement**, cocher par exemple Alice et Bob présents, puis **Demander la signature aux présents**.
3. Onglet 2 : connexion `alice@ecole.fr`. Une fenêtre de signature s'ouvre d'elle-même (sous 5 s) : tracer la signature, **Signer**.
4. Onglet 1 : la signature d'Alice apparaît en direct (sous 3 s). **Valider la feuille** : Bob, présent sans signature, passe absent, et la feuille est figée.

Un élève non coché (`ines@ecole.fr`) ne voit jamais la fenêtre. Pour tout remettre à zéro : **Réinitialiser les données de démo**, en bas de la page de connexion (les données repartent aussi de zéro chaque jour).

## Tests e2e (Playwright)

Les parcours complets (connexion, accueil, déconnexion, droits, accessibilité WCAG AA) tournent dans un vrai navigateur, contre le front en mode mock : aucun back nécessaire.

```bash
cd frontend && npx playwright install chromium   # une seule fois
make front-e2e                                   # ordinateur + téléphone (Pixel 7)
cd frontend && npm run e2e:ui                    # mode interactif, pour écrire ou déboguer un test
```

Le serveur de test démarre tout seul sur le port 4300. En cas d'échec, traces et captures sont dans `frontend/test-results/`.

- **Contrat d'API** : `frontend/src/app/core/api/models.ts`. Toute évolution de l'API passe d'abord par ce fichier, puis par les mocks (`frontend/src/mocks/handlers.ts`).
- **Tests** : les mêmes handlers servent aux tests Vitest (`src/test-setup.ts`). Une requête non mockée fait échouer le test. Pour simuler un cas particulier dans un seul test : `server.use(http.get('/api/...', () => ...))`.
- **Production** : MSW n'est jamais inclus dans le build. `src/mocks/demarrer.ts` n'est remplacé par sa version mock qu'en configuration `mock`.

## Base de données : migrations et import depuis Supabase

Le schéma est créé par les migrations Flyway du back (`backend/src/main/resources/db/migration`), appliquées au démarrage : `make dev` prépare la base locale tout seul. Voir l'[ADR 0010](docs/decisions/0010-migrations-flyway-import-supabase.md).

La structure construite dans Supabase s'importe **une seule fois** en migration `V1` :

1. Dashboard Supabase → bouton **Connect** → **Session pooler** : copier la chaîne de connexion et remplacer `[YOUR-PASSWORD]` (caractères spéciaux encodés : `@` → `%40`, `!` → `%21`…).
2. L'ajouter dans `.env` (jamais commité) : `SUPABASE_DB_URL=postgresql://postgres.<ref>:<mot-de-passe>@<hôte>:5432/postgres`
3. `make db-import-supabase` : exporte la structure (sans les données), la nettoie, la vérifie sur une base vierge et l'écrit dans `V1__schema_supabase.sql`.

**Tant que le schéma est encore en conception** (V1 pas encore sur `develop` ni `main`), une modification faite dans le dashboard se récupère avec :

```bash
make db-reimport-supabase   # réimporte V1, affiche ce qui a changé, puis remet à zéro la base LOCALE (après confirmation)
```

La remise à zéro est nécessaire : Flyway refuse de démarrer si une migration déjà appliquée a changé. Seule la base locale est touchée, jamais Supabase.

**Une fois V1 partagée** (sur `develop` ou `main`), la commande refuse : toute évolution devient une nouvelle migration (V2, V3…) relue en PR, et plus aucune modification de structure ne se fait dans le dashboard.

## Documentation

- [`AGENTS.md`](AGENTS.md) : conventions de l'équipe (Git, contrat d'API, tests, sécurité), lisibles aussi par les agents IA.
- [`docs/api.md`](docs/api.md) : routes de l'API · [`docs/schema.md`](docs/schema.md) : schéma de base.
- [`docs/decisions/`](docs/decisions/README.md) : décisions d'architecture (ADR), à utiliser comme argumentaire en soutenance.
- CI : [`.github/workflows/ci.yml`](.github/workflows/ci.yml) lance à chaque PR les tests du front, du back et la stack Docker.
