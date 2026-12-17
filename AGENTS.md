# AGENTS.md — guide du projet pour les agents IA et les nouveaux arrivants

Application web d'émargement pour un centre de formation. L'**administration** planifie les cours (formateur, promo, salle, horaires). Le **prof** ouvre l'émargement, pointe les présents et leur demande de signer. L'**étudiant** signe dans l'application : sur ordinateur, un QR code qui change toutes les 10 s l'invite à signer au doigt sur son téléphone (ADR 0016). Le prof suit les signatures en direct. On doit pouvoir prouver, pour chaque cours, qui était présent, qui a signé et qui était absent.

Contraintes du projet d'école : lancement local avec Docker, tests JavaScript obligatoires, travail en équipe visible dans l'historique GitHub, 4 après-midis. Les utilisateurs ne sont pas techniciens : la simplicité prime.

## Structure

| Chemin | Contenu |
|---|---|
| `backend/` | API Spring Boot 4 (Java 21), servie sous `/api` |
| `frontend/` | Angular 22, tests Vitest, mocks MSW (`src/mocks/`) |
| `docs/` | Contrat d'API, schéma de base, décisions d'architecture (ADR) |
| `.claude/` | Réglages partagés de Claude Code, hooks, agents du conseil |
| `docker-compose.yml` | PostgreSQL 17, Mailpit, back, front |
| `render.yaml` | Déploiement du back sur Render depuis `backend/Dockerfile` (ADR 0015) |
| `netlify.toml` | Déploiement du front sur Netlify ; proxy `/api/*` vers Render dans `frontend/public/_redirects` |
| `Makefile` | Toutes les commandes utiles (`make` pour la liste) |

## Commandes

```bash
make setup        # premier lancement : vérifie Docker, crée .env, construit les images
make dev          # toute la stack, rechargement automatique
make front-mock   # front seul sur les mocks, sans back
make test         # tests front (Vitest) puis back (JUnit, base requise : make db)
make front-e2e    # parcours e2e Playwright (front en mode mock, ordinateur + téléphone)
make db-import-supabase    # une seule fois : structure Supabase → migration Flyway V1 (SUPABASE_DB_URL dans .env)
make db-reimport-supabase  # conception seulement : réimporte V1 et remet à zéro la base locale
```

Front : http://localhost:4200 · API : http://localhost:8080/api · Mailpit : http://localhost:8025

## Règles de travail

### Git
- Branches courtes depuis `develop`, en minuscules : `feat/...`, `fix/...`, `chore/...`, `docs/...`, `test/...`.
- Commits au format Conventional Commits (`feat(front): page de signature`).
- Tout passe par une PR vers `develop`, relue par un autre membre, avec la CI au vert (`.github/workflows/ci.yml`).
- Jamais de `git push --force` sur `main` ou `develop`.

### Contrat d'API
1. Le contrat est dans `frontend/src/app/core/api/models.ts` (types) et `docs/api.md` (routes).
2. Toute évolution commence par une modification du contrat, relue en PR par le front **et** le back.
3. Les mocks (`frontend/src/mocks/handlers.ts`) sont ensuite mis à jour, puis le back implémente.
4. Les erreurs suivent le format problem details (RFC 9457) : `{ status, title, detail }`.

### Tests
- **Front** : Vitest avec les mocks MSW partagés. Une requête non mockée fait échouer le test. Pour un cas particulier : `server.use(http.get('/api/...', ...))`.
- **Back** : JUnit avec une vraie base PostgreSQL, jamais H2. Les règles qui dépendent de l'heure reçoivent une `Clock` injectée.
- **Parcours complet** : Playwright (`frontend/e2e/*.e2e.ts`), contre le front en mode mock (port 4300), sur un profil ordinateur et un profil téléphone, avec contrôle d'accessibilité WCAG AA (axe). Sélecteurs par rôle et libellé accessibles (`getByRole`, `getByLabel`), pas par classe CSS. Premier lancement : `npx playwright install chromium`.
- Un test doit échouer si le comportement qu'il décrit est cassé. Testez les cas limites du domaine : jeton expiré, double signature, autre promo, non connecté, fuseau horaire (`Europe/Paris` vs UTC).

### Sécurité (non négociable)
- Les droits sont vérifiés **côté back**. Un guard Angular n'est qu'un confort d'interface.
- Un étudiant n'accède qu'à ses propres données ; un prof qu'à ses cours.
- QR code de signature (ADR 0016) : jeton et laissez-passer signés par HMAC côté serveur (`JetonsQrSignature`, clé dérivée de `JWT_SECRET`), sans écriture en base. Ce n'est pas une preuve de présence : la signature passe toujours par `POST /cours/{id}/signature`. Seule route publique en plus de la connexion : `POST /api/qr-signature/scan`. Le format des mocks est volontairement prévisible : ne pas le reprendre.
- Mots de passe hachés (BCrypt) **par le back** ; le front les envoie en clair dans HTTPS. Aucun secret dans le code : tout passe par `.env` (ignoré par git).
- Connexion (ADR 0011) : jeton JWT signé HMAC avec `JWT_SECRET`, valable 8 h. Le secret est généré dans `.env` par `make setup`, n'a de valeur par défaut nulle part, et le back refuse de démarrer sans. Les rôles par route sont dans `config/SecurityConfig.java` : **toute route non déclarée est refusée**, une nouvelle route doit y être ajoutée avec son rôle. Le compte est relu en base à chaque requête ; l'identité vient toujours du jeton (`CompteConnecte.de(authentification)` dans les contrôleurs), jamais d'un id passé dans la requête. La propriété (ses cours, ses feuilles, sa signature) se vérifie dans les services : le rôle seul ne suffit pas. Les cours sont créés, modifiés et supprimés par l'ADMIN seulement (ADR 0013) : créneau déjà pris (salle, formateur, promo) refusé en 409, cours figé dès l'ouverture de sa feuille. Comptes de démo en local : ceux des mocks, mot de passe `demo1234`.
- Feuille d'émargement (ADR 0014) : toute écriture sur une feuille ou ses lignes verrouille d'abord la feuille, puis relit ce qu'elle modifie (`EmargementService.verrouillerEtRelire`) ; sinon une signature peut être effacée sans trace. Une feuille validée ne change plus (409), et un élève ne signe que s'il a été noté présent.

### Base de données
Migrations Flyway dans `backend/src/main/resources/db/migration` : le dépôt est la référence du schéma, plus de modification dans le dashboard Supabase (ADR 0010). Une migration appliquée ne se modifie jamais : on en écrit une nouvelle. Données de démo dans `db/demo`, chargées en local uniquement.
Toute nouvelle table active la RLS dans sa migration (`enable row level security`, sans politique) : sur Supabase, elle ferme l'API REST publique, sans gêner Spring qui est propriétaire des tables (V5, ADR 0015 ; vérifié par `SecuriteBaseTest`). Ne jamais toucher à `flyway_schema_history` dans une migration : Flyway la verrouille, le démarrage reste bloqué.
Avec `make dev` lancé, chaque fichier écrit dans `backend/src` relance le back, qui applique aussitôt une nouvelle migration à la base locale : écrire une migration la stack arrêtée, ou la valider d'abord sur une base jetable.

### Dates
Stockage en `timestamptz` (UTC). « Aujourd'hui » se calcule côté back avec `ZoneId.of("Europe/Paris")`, jamais avec `current_date` en SQL.

## Conseil agentique (relecture, jamais d'écriture de code)

Trois agents Claude Code sont définis dans `.claude/agents/`. Ils relisent ; c'est l'équipe qui code et qui décide.

| Agent | Quand l'appeler |
|---|---|
| `relecteur-securite` | Avant une PR qui touche l'authentification, les droits, les requêtes en base ou la signature |
| `gardien-tests` | Avant toute PR : tests manquants, tests qui ne prouvent rien, cas limites oubliés |
| `architecte-contrat` | Quand un changement touche l'API, le schéma ou plusieurs couches à la fois |

## Décisions d'architecture

Chaque choix technique important est consigné dans `docs/decisions/` (une fiche par décision : contexte, décision, conséquences, alternatives écartées). Avant de contredire une décision, écrivez-en une nouvelle plutôt que de dévier en silence. Ces fiches servent aussi d'argumentaire pour la soutenance.
