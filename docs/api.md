# Contrat d'API

> **Statut : proposition**, à valider par l'équipe back. Les types exacts sont dans [`frontend/src/app/core/api/models.ts`](../frontend/src/app/core/api/models.ts) ; les mocks qui l'implémentent dans [`frontend/src/mocks/handlers.ts`](../frontend/src/mocks/handlers.ts).

Toutes les routes sont sous `/api`. Sauf mention contraire, elles exigent l'en-tête `Authorization: Bearer <jeton>`.
Les dates sont en ISO 8601 avec fuseau. Les erreurs suivent le format problem details (RFC 9457) : `{ status, title, detail }`.

## Authentification

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| POST | `/auth/login` | public | `LoginRequest` → `LoginResponse` | 401 identifiants invalides (même réponse pour un mail inconnu), 429 trop de tentatives |
| GET | `/auth/me` | connecté | → `Compte` | 401 |

## Cours

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/cours?date=YYYY-MM-DD` | PROF, ETUDIANT | → `Cours[]` (ceux du prof, ou de la promo de l'étudiant), triés par début | 401, 403 |
| GET | `/cours/{id}` | PROF du cours | → `Cours` | 403, 404 |
| POST | `/cours` | PROF | `CreerCoursRequest` → `Cours` (201) | 400 (intitulé vide ou de plus de 200 caractères, dates absentes ou illisibles, fin ≤ début, début et fin sur deux jours à l'heure de Paris, promo ou salle inconnue), 403 |

## Feuille d'émargement — côté formateur

Déroulé : ouvrir la feuille → pointer les présents → envoyer la demande de signature → suivre les signatures → valider.

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| POST | `/cours/{id}/ouverture` | PROF du cours | → `Cours`. À la première ouverture, crée une ligne `ABSENT` par étudiant attendu (liste figée) ; ensuite, rouvre simplement | 403, 404, 409 feuille validée |
| POST | `/cours/{id}/fermeture` | PROF du cours | → `Cours` (suspend scan et signature, sans valider ; invalide les intentions de signature en cours) | 403, 404, 409 jamais ouverte ou validée |
| GET | `/cours/{id}/emargements` | PROF du cours | → `LigneEmargement[]` (feuille complète, absents inclus, triée par nom). Interrogée toutes les 3 s pendant la signature | 403, 404 |
| PATCH | `/emargements/{id}` | PROF du cours | `PointageRequest` (`PRESENT` ou `ABSENT`) → `LigneEmargement` | 400 statut inconnu, 403, 404, 409 feuille fermée ou validée, 409 présence déjà signée (ne peut plus repasser absent) |
| POST | `/cours/{id}/demande-signature` | PROF du cours | → `Cours`. Les élèves **notés présents** (y compris ceux pointés ensuite) peuvent signer depuis l'app | 403, 404, 409 feuille fermée ou validée, 409 aucun élève présent |
| POST | `/cours/{id}/validation` | PROF du cours | → `Cours`. Les présents **qui n'ont pas signé passent absents**, puis la feuille est fermée et figée ; les intentions de signature en cours sont invalidées | 403, 404, 409 jamais ouverte ou déjà validée, 409 signatures non demandées alors que des élèves sont notés présents (sans aucun présent, la validation est possible) |
| GET | `/cours/{id}/qr-token` | PROF du cours | → `QrToken` (valable 15 s) | 403, 404, 409 feuille fermée |

## Feuille d'émargement — côté étudiant

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/me/demandes-signature` | ETUDIANT | → `DemandeSignature[]` : cours où l'élève est noté présent, demande envoyée, pas encore signé, feuille **ouverte et non validée**. Interrogée toutes les 5 s par l'accueil | 401, 403 |
| POST | `/cours/{id}/signature` | ETUDIANT | `SignerRequest` → `LigneEmargement` (signature depuis l'app ; invalide les intentions de signature de l'élève pour ce cours) | Contrôles dans cet ordre : 400 tracé vide, invalide ou trop long ; 403 pas de ligne sur la feuille (pas de la promo, ou feuille jamais ouverte) ; 409 pas de demande, feuille fermée ou validée ; 403 pas noté présent ; 409 déjà signé |
| POST | `/emargements/scan` | ETUDIANT | `{ token }` → `ScanResponse` : intention de signature valable 5 min. Enregistre l'heure du premier scan | 400 jeton absent ou qui n'est pas une chaîne, 403 pas inscrit, 409 fermé ou déjà signé, 410 jeton expiré |
| POST | `/emargements/signature` | ETUDIANT | `SignatureRequest` → `LigneEmargement` (invalide toutes les intentions de l'élève pour ce cours) | 400 tracé vide ou invalide, 404 émargement introuvable, 409 feuille fermée ou validée, 409 déjà signé (y compris depuis l'app), 409 présence annulée par le prof entre-temps, 410 intention inconnue, expirée ou invalidée |
| GET | `/me/emargements` | ETUDIANT | → `EmargementEtudiant[]` (historique) | 401, 403 |

## Règles portées par le back (pas par les mocks)

- Le jeton de QR est signé par HMAC côté serveur ; le jeton de la fenêtre précédente reste accepté pour absorber la latence.
- Une seule ligne d'émargement par étudiant et par cours (contrainte `unique (emargement_id, eleve_id)` en base).
- Le statut n'est pas stocké : `PRESENT` si une heure de présence est enregistrée, sinon `ABSENT` (voir [`schema.md`](schema.md)).
- Le tracé de signature n'est **que** l'attribut `d` d'un chemin SVG : 20 000 caractères au plus (vérifié en premier), puis la grammaire `^M\d+(\.\d)? \d+(\.\d)?( [ML]\d+(\.\d)? \d+(\.\d)?)*$` sur **toute** la chaîne (`matches()` en Java, pas `find()`). Jamais de SVG complet, qui pourrait contenir du script affiché ensuite chez le formateur.
- Une intention de signature (parcours QR) meurt avec la possibilité de signer : à la fermeture, à la validation et à toute signature de l'élève pour ce cours. Et même encore valable, elle ne permet jamais de signer une feuille fermée ou validée, ni d'écraser une signature.
- La validation est faite en une transaction : passage des présents non signés à absent, puis `validee_le`.
- « Aujourd'hui » est calculé en `Europe/Paris`.
