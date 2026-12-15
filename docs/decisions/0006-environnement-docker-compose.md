# 0006 — Environnement de développement Docker Compose

- **Statut** : Acceptée
- **Date** : 2026-12-15

## Contexte
Le projet doit se lancer en local avec Docker, et l'environnement de développement est évalué. Chaque membre doit pouvoir démarrer sur un nouveau PC sans installer Java ni Node.

## Décision
`docker-compose.yml` lance quatre services :
- **db** : PostgreSQL 17, avec healthcheck ;
- **mailpit** : capture les emails en local (remplace Brevo, aucune clé d'API nécessaire) ;
- **backend** : image multi-étapes (build Maven avec cache, exécution sur JRE, utilisateur non root), healthcheck sur `/api/actuator/health` ;
- **frontend** : serveur de dev Angular, `/api` relayé vers le back par proxy (pas de CORS en dev).

Les dépendances attendent la santé des services (`depends_on: condition: service_healthy`). `docker compose up --watch` (`make dev`) synchronise le front à chaud et reconstruit le back à chaque modification. Le `Makefile` regroupe les commandes.

## Conséquences
- `make setup && make dev` suffit sur un nouveau PC.
- La CI démarre la même stack et vérifie que le front joint le back.
- Reconstruire le back à chaque modification prend environ une minute : pour itérer vite sur Java, lancer le back hors Docker (`make db` puis `make back-run`).

## Alternatives écartées
- **Installer Java, Node et PostgreSQL sur chaque poste** : versions divergentes, démarrage long.
- **Monter les sources du back dans le conteneur avec Spring DevTools** : plus rapide mais plus fragile ; à reconsidérer si la reconstruction devient gênante.
