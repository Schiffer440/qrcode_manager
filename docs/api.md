# Contrat d'API

> **Statut : proposition**, à valider par l'équipe back. Les types exacts sont dans [`frontend/src/app/core/api/models.ts`](../frontend/src/app/core/api/models.ts) ; les mocks qui l'implémentent dans [`frontend/src/mocks/handlers.ts`](../frontend/src/mocks/handlers.ts).

Toutes les routes sont sous `/api`. Sauf mention contraire, elles exigent l'en-tête `Authorization: Bearer <jeton>`.
Les dates sont en ISO 8601 avec fuseau. Les erreurs suivent le format problem details (RFC 9457) : `{ status, title, detail }`.

## Authentification

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| POST | `/auth/login` | public | `LoginRequest` → `LoginResponse` | 401 identifiants invalides |
| GET | `/auth/me` | connecté | → `Compte` | 401 |

## Cours

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/cours?date=YYYY-MM-DD` | PROF, ETUDIANT | → `Cours[]` (ceux du prof, ou de la promo de l'étudiant), triés par début | 401, 403 |
| POST | `/cours` | PROF | `CreerCoursRequest` → `Cours` (201) | 400 (intitulé vide, fin ≤ début, promo inconnue), 403 |

## Émargement — côté prof

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| POST | `/cours/{id}/ouverture` | PROF du cours | → `Cours`. Crée une ligne `ABSENT` par étudiant attendu (liste figée) | 403, 404 |
| POST | `/cours/{id}/fermeture` | PROF du cours | → `Cours` | 403, 404 |
| GET | `/cours/{id}/qr-token` | PROF du cours | → `QrToken` (valable 15 s) | 403, 404, 409 émargement fermé |
| GET | `/cours/{id}/emargements` | PROF du cours | → `LigneEmargement[]` (feuille complète, absents inclus) | 403, 404 |
| PATCH | `/emargements/{id}` | PROF du cours | `{ statut }` → `LigneEmargement` (pointage manuel) | 400 statut inconnu, 403, 404 |

## Émargement — côté étudiant

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| POST | `/emargements/scan` | ETUDIANT | `{ token }` → `ScanResponse` : intention de signature valable 5 min. Enregistre la présence (`PRESENT` ou `RETARD` au-delà de 10 min) | 403 pas inscrit, 409 fermé ou déjà signé, 410 jeton expiré |
| POST | `/emargements/signature` | ETUDIANT | `SignatureRequest` → `LigneEmargement` | 400 signature vide, 410 intention expirée |
| GET | `/me/emargements` | ETUDIANT | → `EmargementEtudiant[]` (historique) | 401, 403 |

## Règles portées par le back (pas par les mocks)

- Le jeton de QR est signé par HMAC côté serveur ; le jeton de la fenêtre précédente reste accepté pour absorber la latence.
- Une seule ligne d'émargement par étudiant et par cours (contrainte d'unicité en base).
- « Aujourd'hui » est calculé en `Europe/Paris`.
