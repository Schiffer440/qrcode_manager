# 0010 — Migrations Flyway, schéma initial importé de Supabase

- **Statut** : Proposée
- **Date** : 2026-12-15

## Contexte
L'équipe a construit la structure de la base dans le dashboard Supabase. L'ADR 0003 impose de développer sur un PostgreSQL local (Docker) et de réserver Supabase au déploiement, avec **les mêmes migrations** des deux côtés. Il fallait donc récupérer cette structure sans la recopier à la main, puis éviter que la base Supabase et le dépôt divergent.

## Décision
- Le back utilise **Flyway** (`spring-boot-starter-flyway` + `flyway-database-postgresql`). Les migrations sont dans `backend/src/main/resources/db/migration` et s'appliquent au démarrage du back.
- La structure actuelle de Supabase est importée **une seule fois** en `V1__schema_supabase.sql` par `make db-import-supabase` (`scripts/importer-schema-supabase.sh`) :
  - `pg_dump --schema-only --schema=public --no-owner --no-privileges`, dans un conteneur `postgres:17-alpine` (aucun outil à installer) ;
  - l'URL de connexion (avec mot de passe) est lue dans `.env` (`SUPABASE_DB_URL`, « Session pooler » du dashboard) et passée par variable d'environnement : jamais affichée, jamais commitée ;
  - le fichier est nettoyé de ce que Flyway ne sait pas exécuter (`\restrict` de `pg_dump` 17.6+, `set_config('search_path', '')`, `CREATE SCHEMA public`), puis **appliqué sur une base vierge** pour vérification.
- **Phase de conception** : tant que V1 n'est ni sur `develop` ni sur `main`, `make db-reimport-supabase` (`scripts/reimporter-schema-supabase.sh`) réimporte la structure dans V1, affiche les changements, puis remet à zéro **la base locale** après confirmation (Flyway refuse de démarrer si une migration déjà appliquée a changé). La commande refuse dès que V1 est partagée (`FORCE=1` pour passer outre : chaque coéquipier doit alors la relancer).
- **Le dépôt devient la référence dès que V1 est partagée** : plus aucune modification de structure dans le dashboard, toute évolution est une nouvelle migration (V2, V3…) relue en PR, qui part ensuite vers Supabase.
- Les données de démo (mêmes comptes que les mocks) vont dans `db/demo`, chargé **uniquement en local** (`FLYWAY_LOCATIONS` dans `docker-compose.yml`).
- Premier déploiement sur Supabase : `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`. Flyway marque V1 comme appliquée (les tables existent déjà) et n'exécute que V2 et suivantes. Vérifié sur une base déjà remplie. *Remplacé le 2026-12-17 par l'[ADR 0015](0015-deploiement-back-render.md) : la base Supabase n'ayant aucune donnée, ses tables créées à la main sont supprimées et Flyway applique V1 et les suivantes, sans baseline.*

## Conséquences
- `make dev` crée la structure locale tout seul ; `make reset` repart d'une base vide recréée à l'identique.
- La CI back (`./mvnw verify` avec PostgreSQL) applique les migrations à chaque PR : une migration cassée fait échouer la CI.
- Une migration appliquée ne se modifie plus (Flyway contrôle son empreinte) : `make db-import-supabase` refuse d'écraser `V1` sans `FORCE=1`.
- La V2 devra ajouter ce que le contrat d'API attend et que le schéma de l'équipe n'a pas (`docs/schema.md`), et peut renommer les tables en minuscules.

## Alternatives écartées
- **Back local branché directement sur Supabase** : base partagée, tests qui effacent les données des autres, dépendance à internet (ADR 0003).
- **`supabase db pull`** : crée ses propres fichiers dans `supabase/migrations` et une table d'historique propre à la CLI, en double avec Flyway ; nécessite aussi Docker.
- **Recopier la structure à la main** : risque d'écart avec ce qui existe vraiment sur Supabase.
- **Laisser Hibernate générer le schéma** (`ddl-auto`) : pas d'historique, pas de contrôle en revue, inutilisable sur une base de production.
