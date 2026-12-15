# 0003 — PostgreSQL local en dev, Supabase en déploiement

- **Statut** : Proposée (appliquée par défaut dans `docker-compose.yml`, à confirmer par l'équipe)
- **Date** : 2026-12-15

## Contexte
L'équipe a choisi Supabase. Or le sujet exige que le projet se lance **en local avec Docker**. Avec une base Supabase dans le cloud partagée par tous : dépendance à internet et à un compte, tests des uns qui effacent les données des autres, migrations concurrentes.

## Décision
- En dev : un conteneur **PostgreSQL 17** (même version majeure que Supabase), données jetables.
- En déploiement : la base **Supabase**, alimentée par les **mêmes migrations**.
- Spring gère seul l'authentification et les droits ; Supabase sert de base PostgreSQL hébergée.
- La connexion est configurée par `DB_URL`, `DB_USER`, `DB_PASSWORD`.

## Conséquences
- `make setup && make dev` fonctionne sur n'importe quel PC, hors ligne.
- Chaque développeur a sa propre base.
- Depuis Docker vers Supabase : utiliser la chaîne « Session pooler », la connexion directe n'étant joignable qu'en IPv6.
- Si l'API Supabase reste exposée, activer la RLS sur toutes les tables (sinon la clé publique permet de les lire).

## Alternatives écartées
- **Supabase cloud partout** : ne respecte pas « lancement local », données partagées.
- **Supabase complet en local (CLI)** : une dizaine de conteneurs pour n'utiliser que PostgreSQL.
- **Supabase Auth + RLS** : les droits seraient définis à deux endroits (Spring et Supabase).
