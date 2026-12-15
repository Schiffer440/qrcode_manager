# Décisions d'architecture (ADR)

Une fiche par décision technique importante. Elles servent à garder la trace du *pourquoi*, et d'argumentaire pour la soutenance.

| N° | Décision | Statut |
|---|---|---|
| [0001](0001-monorepo.md) | Monorepo `backend/` + `frontend/` | Acceptée |
| [0002](0002-angular-spring.md) | Angular pour le front, Spring Boot pour le back | Acceptée |
| [0003](0003-postgres-local-supabase-deploiement.md) | PostgreSQL local en dev, Supabase en déploiement | Proposée |
| [0004](0004-mocks-msw-contrat-partage.md) | Mocks MSW et contrat d'API partagé | Acceptée |
| [0005](0005-qr-tournant-intention-signature.md) | QR code tournant et intention de signature | Proposée |
| [0006](0006-environnement-docker-compose.md) | Environnement de dev Docker Compose | Acceptée |
| [0007](0007-feuille-emargement-figee.md) | Feuille d'émargement figée à l'ouverture | Proposée |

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
