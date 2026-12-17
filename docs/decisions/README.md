# Décisions d'architecture (ADR)

Une fiche par décision technique importante. Elles servent à garder la trace du *pourquoi*, et d'argumentaire pour la soutenance.

| N° | Décision | Statut |
|---|---|---|
| [0001](0001-monorepo.md) | Monorepo `backend/` + `frontend/` | Acceptée |
| [0002](0002-angular-spring.md) | Angular pour le front, Spring Boot pour le back | Acceptée |
| [0003](0003-postgres-local-supabase-deploiement.md) | PostgreSQL local en dev, Supabase en déploiement | Proposée |
| [0004](0004-mocks-msw-contrat-partage.md) | Mocks MSW et contrat d'API partagé | Acceptée |
| [0005](0005-qr-tournant-intention-signature.md) | QR code tournant et intention de signature | Remplacée par 0009 et 0016 |
| [0006](0006-environnement-docker-compose.md) | Environnement de dev Docker Compose | Acceptée |
| [0007](0007-feuille-emargement-figee.md) | Feuille d'émargement figée à l'ouverture | Remplacée par 0008 |
| [0008](0008-schema-equipe-statut-deduit.md) | Schéma de l'équipe : statut déduit de l'heure de scan | Proposée |
| [0009](0009-signature-depuis-l-app.md) | Signature depuis l'app, présence confirmée par le formateur | Proposée |
| [0010](0010-migrations-flyway-import-supabase.md) | Migrations Flyway, schéma initial importé de Supabase | Proposée |
| [0011](0011-authentification-jwt-spring-security.md) | Authentification : Spring Security, BCrypt et jeton JWT | Proposée |
| [0012](0012-espace-administration.md) | Espace d'administration : référentiels, comptes et import CSV | Proposée |
| [0013](0013-cours-geres-par-l-administration.md) | Cours créés et planifiés par l'administration | Proposée |
| [0014](0014-feuille-emargement-cote-back.md) | Feuille d'émargement côté back : états, stockage de la signature et verrous | Proposée |
| [0015](0015-deploiement-back-render.md) | Déploiement du back sur Render, à partir du Dockerfile | Proposée |
| [0016](0016-qr-code-signature-sur-telephone.md) | QR code de la fenêtre de signature : signer sur son téléphone | Proposée |

**Statuts** : Proposée (en discussion) → Acceptée → éventuellement Remplacée (par une nouvelle fiche, qu'on référence).

## Modèle

Copier ce bloc dans `NNNN-titre-court.md` :

```markdown
# NNNN — Titre

- **Statut** : Proposée | Acceptée | Remplacée par NNNN
- **Date** : AAAA-MM-JJ

## Contexte
Le problème, les contraintes.

## Décision
Ce qu'on fait.

## Conséquences
Ce que ça implique, en bien et en moins bien.

## Alternatives écartées
Et pourquoi.
```
