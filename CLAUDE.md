@AGENTS.md

## Spécifique à Claude Code

- Les réglages partagés sont dans `.claude/settings.json` : commandes autorisées (`make`, tests, `docker compose ps|logs`), interdictions (lecture de `.env`, `git push --force`, `docker compose down -v`) et un hook qui formate avec Prettier les fichiers `.ts`/`.html`/`.scss` du front après chaque modification (`.claude/hooks/prettier-front.mjs`).
- Réglages personnels : `.claude/settings.local.json` (ignoré par git).
- Proposer les agents du conseil (`relecteur-securite`, `gardien-tests`, `architecte-contrat`) avant d'ouvrir une PR.
- Après une décision technique, mettre à jour ou créer la fiche correspondante dans `docs/decisions/`.
