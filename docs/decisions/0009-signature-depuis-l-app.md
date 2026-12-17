# 0009 — Signature depuis l'app, présence confirmée par le formateur

- **Statut** : Proposée (remplace en partie [0005](0005-qr-tournant-intention-signature.md))
- **Date** : 2026-12-15

## Contexte
L'ADR 0005 imposait de scanner le QR code avant de signer (« on ne peut jamais signer sans scanner »). L'équipe veut aussi permettre de signer directement depuis l'application, sans caméra : c'est plus simple pour des utilisateurs non techniciens, et un téléphone sans appareil photo fonctionnel ne bloque plus personne.

## Décision
- Déroulé d'un cours : le formateur **ouvre la feuille**, **pointe les présents** (présent ou absent), puis **envoie la demande de signature**. Les élèves notés présents voient alors une fenêtre « Signer » dans l'application et y tracent leur signature au doigt. Le formateur suit les signatures en direct (rafraîchissement toutes les 3 s), puis **valide la feuille**.
- Seuls les élèves **notés présents** peuvent signer depuis l'app : un élève pointé absent ne voit pas la fenêtre, et le back refuse sa signature (403). Un élève pointé après l'envoi de la demande peut signer aussi.
- À la validation, les présents **qui n'ont pas signé passent absents**. La feuille est ensuite fermée et figée : c'est elle qui fait foi.
- Le formateur ne peut pas repasser absent un élève qui a déjà signé (409).
- Le pointage n'a que deux valeurs, présent ou absent : le retard déduit de l'heure (ADR 0008) est retiré, car un appel fait 15 min après le début aurait marqué toute la classe en retard.
- Le parcours par QR code reste disponible en plus. *(2026-12-17 : remplacé par le QR de la fenêtre de signature, qui mène à signer sur son téléphone, [ADR 0016](0016-qr-code-signature-sur-telephone.md).)*

## Conséquences
- Contrat d'API : `GET /cours/{id}`, `POST /cours/{id}/demande-signature`, `POST /cours/{id}/validation`, `GET /me/demandes-signature`, `POST /cours/{id}/signature` (voir [`docs/api.md`](../api.md)).
- Schéma : deux colonnes sur `emargement`, `signature_demandee_le` et `validee_le` (voir [`docs/schema.md`](../schema.md)).
- La signature est stockée comme attribut `d` d'un chemin SVG, validé par le back : jamais de SVG complet, qui pourrait contenir du script affiché chez le formateur.
- La preuve de présence dépend de la vigilance du formateur au moment du pointage.

## Points ouverts
- ~~La provenance d'une signature (QR ou application) n'est pas enregistrée.~~ Sans objet depuis l'[ADR 0016](0016-qr-code-signature-sur-telephone.md) : toute signature passe par la même route.
- Le suivi en direct se fait par rafraîchissement régulier ; des événements serveur (SSE) seraient plus économes si le nombre d'élèves grandit.

## Alternatives écartées
- **Code projeté à saisir dans la fenêtre** : prouve la présence sans caméra, mais l'équipe a préféré la confirmation par le formateur.
- **Fenêtre qui lance seulement le scan** : garde l'ADR 0005 telle quelle, mais exige la caméra et HTTPS.
