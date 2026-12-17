# Contrat d'API

> **Statut : proposition**, à valider par l'équipe back. Les types exacts sont dans [`frontend/src/app/core/api/models.ts`](../frontend/src/app/core/api/models.ts) ; les mocks qui l'implémentent dans [`frontend/src/mocks/`](../frontend/src/mocks/) (`handlers.ts`, `handlers-administration.ts`, `handlers-planification.ts`, `handlers-formateur.ts`).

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
| GET | `/cours?date=YYYY-MM-DD` | connecté | → `Cours[]` : ceux du prof, ceux de la promo de l'étudiant, ou tous pour l'ADMIN ; triés par début | 401 |
| GET | `/cours/{id}` | PROF du cours, ADMIN | → `Cours` | 403, 404 |
| POST | `/cours` | ADMIN | `CreerCoursRequest` → `Cours` (201) | 400 (nom du cours vide ou de plus de 200 caractères, dates absentes ou illisibles, fin ≤ début, début et fin sur deux jours à l'heure de Paris, promo, salle ou formateur inconnus), 409 créneau déjà pris |
| PUT | `/cours/{id}` | ADMIN | `ModifierCoursRequest` → `Cours` | 400 comme la création, 404, 409 créneau déjà pris, 409 feuille déjà ouverte |
| DELETE | `/cours/{id}` | ADMIN | → 204 | 404, 409 feuille déjà ouverte |

Les cours sont créés, modifiés et supprimés par l'administration seulement ([ADR 0013](decisions/0013-cours-geres-par-l-administration.md)) ; le formateur consulte les siens et gère leur feuille.
- `profId` est l'**id du compte** du formateur, comme dans le reste de l'administration ; un compte qui n'est pas celui d'un formateur donne 400 « Formateur inconnu. ».
- **Créneau déjà pris (409)** : la salle, le formateur ou la promo ont déjà un autre cours le même jour sur des horaires qui se chevauchent (un cours qui finit à 12 h 00 et un autre qui commence à 12 h 00 ne se chevauchent pas). Le `detail` dit lequel : « La salle 204 est déjà occupée de 9 h 00 à 12 h 00 (Architecture logicielle). ».
- **Feuille déjà ouverte (409)** : une fois la feuille ouverte, le cours est une preuve de présence ; ni ses horaires, ni sa promo, ni son formateur ne changent, et il ne peut plus être supprimé.

## Feuille d'émargement — côté formateur

Déroulé : ouvrir la feuille → pointer les présents → envoyer la demande de signature → suivre les signatures → valider. Implémenté par le back ([ADR 0014](decisions/0014-feuille-emargement-cote-back.md)).

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| POST | `/cours/{id}/ouverture` | PROF du cours | → `Cours`. À la première ouverture, crée une ligne `ABSENT` par étudiant attendu (liste figée) ; ensuite, rouvre simplement | 403, 404, 409 feuille validée |
| POST | `/cours/{id}/fermeture` | PROF du cours | → `Cours` (suspend pointage et signature, sans valider) | 403, 404, 409 jamais ouverte ou validée |
| GET | `/cours/{id}/emargements` | PROF du cours | → `LigneEmargement[]` (feuille complète, absents inclus, triée par nom). Interrogée toutes les 3 s pendant la signature | 403, 404 |
| PATCH | `/emargements/{id}` | PROF du cours | `PointageRequest` (`PRESENT` ou `ABSENT`) → `LigneEmargement` | 400 statut inconnu, 403, 404, 409 feuille fermée ou validée, 409 présence déjà signée (ne peut plus repasser absent) |
| POST | `/cours/{id}/demande-signature` | PROF du cours | → `Cours`. Les élèves **notés présents** (y compris ceux pointés ensuite) peuvent signer depuis l'app | 403, 404, 409 feuille fermée ou validée, 409 aucun élève présent |
| POST | `/cours/{id}/validation` | PROF du cours | → `Cours`. Les présents **qui n'ont pas signé passent absents**, puis la feuille est fermée et figée | 403, 404, 409 jamais ouverte ou déjà validée, 409 signatures non demandées alors que des élèves sont notés présents (sans aucun présent, la validation est possible) |

## Feuille d'émargement — côté étudiant

Implémenté par le back.

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/me/demandes-signature` | ETUDIANT | → `DemandeSignature[]` : cours où l'élève est noté présent, demande envoyée, pas encore signé, feuille **ouverte et non validée**. Interrogée toutes les 5 s par l'accueil | 401, 403 |
| POST | `/cours/{id}/signature` | ETUDIANT | `SignerRequest` → `LigneEmargement` (signature depuis l'app, sur ordinateur ou sur téléphone) | Contrôles dans cet ordre : 400 tracé vide, invalide ou trop long ; 403 pas de ligne sur la feuille (pas de la promo, ou feuille jamais ouverte) ; 409 pas de demande, feuille fermée ou validée ; 403 pas noté présent ; 409 déjà signé |
| GET | `/me/emargements` | ETUDIANT | → `EmargementEtudiant[]` (historique) | 401, 403 |

## QR code de la fenêtre de signature

Sur ordinateur, la fenêtre de signature montre d'abord un QR code qui ouvre le site sur le téléphone de l'élève, pour signer au doigt ([ADR 0016](decisions/0016-qr-code-signature-sur-telephone.md)). Ce n'est pas une preuve de présence : la signature passe ensuite par `POST /cours/{id}/signature`, avec tous ses contrôles.

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/cours/{id}/qr-signature` | ETUDIANT | → `QrSignature` : jeton de la fenêtre de 10 s en cours. Le front en redemande un toutes les 10 s et affiche `/scan?jeton=…` | 409 aucune signature attendue de lui pour ce cours (même réponse si le cours n'existe pas ou n'est pas le sien) |
| POST | `/qr-signature/scan` | **public** (en-tête `Authorization` ignoré) | `ScanQrRequest` → `ScanQrResponse` : laissez-passer de 5 min, le temps de se connecter | 400 jeton absent ou qui n'est pas une chaîne ; 410 jeton expiré (plus vieux que la fenêtre précédente), falsifié ou mal formé |
| POST | `/cours/{id}/qr-signature/verification` | ETUDIANT | `VerificationPasseRequest` → `DemandeSignature` | 400 laissez-passer absent ou qui n'est pas une chaîne ; 410 expiré, falsifié, ou délivré pour un autre cours ou un autre élève ; 409 signature plus attendue (déjà signée, feuille fermée ou validée) |

Pages du front : `/scan?jeton=…` (publique, échange le jeton puis redirige) et `/signer/{coursId}?passe=…` (élève connecté ; sinon connexion, avec retour sur cette page).

## Administration

Réservée au rôle ADMIN, sauf la lecture des promos et des salles. Décisions : [ADR 0012](decisions/0012-espace-administration.md).
Un formateur et un élève sont désignés par l'**id de leur compte**. Limites des champs : `LIMITES_SAISIE` dans `models.ts` ; un mot de passe de plus de 72 octets (limite de BCrypt, les accents comptent double) est refusé en 400 « Le mot de passe est trop long. », sans `champs`.
Une erreur de validation (400) liste les champs invalides dans `champs` ; le message par champ peut varier, seule la clé est stable.

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/promotions` | connecté | → `PromotionDetaillee[]` par ordre alphabétique | 401 |
| POST | `/promotions` | ADMIN | `PromotionRequest` → `PromotionDetaillee` (201) | 400 nom vide ou trop long, 409 nom déjà pris (casse ignorée), 400 salle inconnue |
| PUT | `/promotions/{id}` | ADMIN | `PromotionRequest` → `PromotionDetaillee` | 400, 404, 409 |
| DELETE | `/promotions/{id}` | ADMIN | → 204 | 404, 409 des élèves y sont inscrits, 409 des cours sont prévus pour elle |
| GET | `/salles` | connecté | → `Salle[]` par numéro croissant | 401 |
| POST | `/salles` | ADMIN | `SalleRequest` → `Salle` (201) | 400 numéro absent, ≤ 0, décimal ou > 99 999 ; 409 numéro déjà pris |
| PUT | `/salles/{id}` | ADMIN | `SalleRequest` → `Salle` | 400, 404, 409 |
| DELETE | `/salles/{id}` | ADMIN | → 204. Les promos dont c'était la salle attitrée n'en ont plus | 404, 409 des cours y ont lieu |
| GET | `/profs` | ADMIN | → `Prof[]` par nom puis prénom | 401, 403 |
| POST | `/profs` | ADMIN | `CreerProfRequest` → `Prof` (201). Compte et fiche créés ensemble | 400 (dont mot de passe de moins de 8 caractères), 409 mail déjà pris (casse ignorée) |
| PUT | `/profs/{id}` | ADMIN | `ModifierProfRequest` → `Prof` (`motDePasse` null : inchangé) | 400, 404 (aussi si le compte n'est pas celui d'un formateur), 409 mail pris par un autre compte |
| DELETE | `/profs/{id}` | ADMIN | → 204. Compte supprimé : son jeton est refusé dès la requête suivante | 404, 409 des cours lui sont attribués |
| GET | `/eleves?promotionId=` | ADMIN | → `Eleve[]` par nom puis prénom (filtre facultatif) | 401, 403 |
| POST | `/eleves` | ADMIN | `CreerEleveRequest` → `Eleve` (201) | 400 (dont promo inconnue), 409 mail déjà pris |
| PUT | `/eleves/{id}` | ADMIN | `ModifierEleveRequest` → `Eleve`. Changer de promo ne modifie pas les feuilles déjà ouvertes | 400, 404 (aussi si le compte n'est pas celui d'un élève), 409 |
| DELETE | `/eleves/{id}` | ADMIN | → 204 | 404, 409 l'élève figure sur une feuille d'émargement |
| GET | `/comptes` | ADMIN | → comptes (sans mot de passe) | 401, 403 |
| POST | `/comptes` | ADMIN | `{ role: 'ADMIN', nom, prenom, mail, motDePasse }` → compte (201). **Comptes ADMIN seulement** : formateurs et élèves passent par `/profs` et `/eleves` | 400 autre rôle, 409 mail déjà pris |
| POST | `/eleves/import` | ADMIN | multipart : `fichier` (CSV) et `promotionId` → `EleveImporte[]` (201), **tout ou rien** | 400 promo inconnue, fichier ou promo absents, fichier vide ; 400 avec `lignes` (toutes les lignes à corriger, aucun élève créé) ; 413 fichier de plus de 256 Ko |

**Fichier d'import** : une ligne d'en-tête avec les colonnes `nom`, `prenom` et `mail`, dans n'importe quel ordre (casse et accents ignorés ; `email`, `e-mail` et `courriel` acceptés ; autres colonnes ignorées). Séparateur point-virgule ou virgule. UTF-8, avec ou sans BOM, ou Windows-1252. Champs entre guillemets acceptés, lignes vides ignorées. 100 élèves au plus (`IMPORT_MAX_ELEVES`). Numéros de ligne du fichier, en-tête = 1. Exemple :

```csv
nom;prenom;mail
Durand;Alice;alice.durand@ecole.fr
Petit;Bob;bob.petit@ecole.fr
```

## Espace formateur (lecture)

Le formateur est toujours celui du jeton.

| Méthode | Route | Rôle | Corps → Réponse | Erreurs |
|---|---|---|---|---|
| GET | `/me/promotions` | PROF | → `PromotionDetaillee[]` : promos dont il a au moins un cours (passé ou à venir), par ordre alphabétique | 401, 403 |
| GET | `/me/promotions/{id}/eleves` | PROF | → `ElevePromo[]` par nom puis prénom (sans mail) | 401 ; 403 s'il n'a aucun cours avec cette promo, y compris si elle n'existe pas (rien n'est révélé) |

## Règles portées par le back (pas par les mocks)

- **Propriété** : l'identité vient toujours du jeton. Un formateur ne lit, ne modifie et ne supprime que ses cours et leurs feuilles ; un étudiant ne signe que pour lui-même. La ressource inexistante donne 404, puis la ressource d'un autre 403.
- Le jeton du QR code et le laissez-passer sont signés par HMAC côté serveur, avec une clé dérivée de `JWT_SECRET` ; le jeton de la fenêtre précédente reste accepté pour absorber la latence. Le format des mocks est volontairement prévisible : ne pas le reprendre.
- Une seule ligne d'émargement par étudiant et par cours (contrainte `unique (emargement_id, eleve_id)` en base).
- Le statut n'est pas stocké : `PRESENT` si une heure de présence est enregistrée, sinon `ABSENT` (voir [`schema.md`](schema.md)).
- Le tracé de signature n'est **que** l'attribut `d` d'un chemin SVG : 20 000 caractères au plus (vérifié en premier), puis la grammaire `^M\d+(\.\d)? \d+(\.\d)?( [ML]\d+(\.\d)? \d+(\.\d)?)*$` sur **toute** la chaîne (`matches()` en Java, pas `find()`). Jamais de SVG complet, qui pourrait contenir du script affiché ensuite chez le formateur.
- La validation est faite en une transaction : passage des présents non signés à absent, puis `validee_le`.
- Toute écriture sur une feuille (pointage, demande, signature, validation…) verrouille d'abord la feuille : deux écritures simultanées passent l'une après l'autre, et une signature ne peut être ni effacée par un pointage simultané, ni écrasée par la validation ([ADR 0014](decisions/0014-feuille-emargement-cote-back.md)).
- Les heures (`emargementOuvertLe`, `scanneLe`, `signeLe`, `expireLe`…) sont renvoyées en UTC (`…Z`), à la microseconde.
- « Aujourd'hui » est calculé en `Europe/Paris`.
