# 0001 — Monorepo `backend/` + `frontend/`

- **Statut** : Acceptée
- **Date** : 2026-12-15

## Contexte
Le front et le back évoluent ensemble (contrat d'API partagé) et doivent se lancer ensemble avec Docker. L'équipe travaille sur un seul dépôt GitHub, dont l'historique est évalué.

## Décision
Un seul dépôt : `backend/` (Spring), `frontend/` (Angular), et à la racine `docker-compose.yml`, `Makefile`, la CI et la documentation.

## Conséquences
- Un changement d'API (contrat, mocks, back) tient dans une seule PR, relue d'un bloc.
- Une seule CI teste le front, le back et la stack Docker.
- Les historiques de chacun restent visibles dans un seul dépôt.

## Alternatives écartées
- **Deux dépôts** : synchronisation du contrat plus difficile, deux CI, et `docker compose up` exige de cloner les deux.
