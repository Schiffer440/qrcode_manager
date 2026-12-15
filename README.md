# Émargement — application d'émargement par QR code

Le formateur crée ses cours, ouvre l'émargement et affiche un QR code qui change toutes les 15 secondes. L'étudiant le scanne avec son téléphone puis signe. Le formateur suit les présences en direct.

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

Comptes de démo (mot de passe `demo1234`) : `prof@ecole.fr`, `alice@ecole.fr`, `bob@ecole.fr`, `admin@ecole.fr`.

- **Contrat d'API** : `frontend/src/app/core/api/models.ts`. Toute évolution de l'API passe d'abord par ce fichier, puis par les mocks (`frontend/src/mocks/handlers.ts`).
- **Tests** : les mêmes handlers servent aux tests Vitest (`src/test-setup.ts`). Une requête non mockée fait échouer le test. Pour simuler un cas particulier dans un seul test : `server.use(http.get('/api/...', () => ...))`.
- **Production** : MSW n'est jamais inclus dans le build. `src/mocks/demarrer.ts` n'est remplacé par sa version mock qu'en configuration `mock`.

## Documentation

- [`AGENTS.md`](AGENTS.md) : conventions de l'équipe (Git, contrat d'API, tests, sécurité), lisibles aussi par les agents IA.
- [`docs/api.md`](docs/api.md) : routes de l'API · [`docs/schema.md`](docs/schema.md) : schéma de base.
- [`docs/decisions/`](docs/decisions/README.md) : décisions d'architecture (ADR), à utiliser comme argumentaire en soutenance.
- CI : [`.github/workflows/ci.yml`](.github/workflows/ci.yml) lance à chaque PR les tests du front, du back et la stack Docker.
