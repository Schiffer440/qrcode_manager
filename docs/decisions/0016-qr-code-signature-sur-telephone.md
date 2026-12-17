# 0016 — QR code de la fenêtre de signature : signer sur son téléphone

- **Statut** : Proposée (remplace le QR projeté de [0005](0005-qr-tournant-intention-signature.md))
- **Date** : 2026-12-17

## Contexte
Depuis l'[ADR 0009](0009-signature-depuis-l-app.md), la présence est prouvée par le **pointage du formateur**, et l'élève noté présent signe dans une fenêtre de l'application. Sur ordinateur, signer à la souris donne un tracé peu lisible ; au doigt, sur téléphone, c'est naturel.

Le parcours QR de l'ADR 0005 n'avait jamais été implémenté côté back : QR tournant projeté par le formateur, scan qui notait la présence, intention de signature de 5 min. Il faisait double emploi avec le pointage, et ses trois routes (`GET /cours/{id}/qr-token`, `POST /emargements/scan`, `POST /emargements/signature`) restaient dans le contrat sans exister.

Demande de l'équipe (2026-12-17) :
- le QR code sert à **ouvrir le site sur le téléphone**, avec une **connexion obligatoire** de l'élève ;
- il est placé dans la fenêtre de signature, **à côté** de la signature : sur ordinateur, la fenêtre montre d'abord le QR, et un bouton permet de signer quand même sur l'ordinateur ;
- **pas de QR en format téléphone** ;
- le QR code **se renouvelle toutes les 10 secondes**.

## Décision
- **Fenêtre de signature** : sur ordinateur, le QR code d'abord, avec les boutons « Signer sur cet ordinateur » puis « Signer avec mon téléphone » pour revenir. Sur téléphone ou tablette (`(max-width: 40rem), (pointer: coarse)`), la zone de signature directement. Quand la signature est faite sur le téléphone, la demande disparaît : l'accueil ferme la fenêtre et confirme la signature à partir de l'historique (`GET /me/emargements`).
- **Le QR n'est pas une preuve de présence** et n'ouvre aucun droit : la signature passe toujours par `POST /cours/{id}/signature`, avec tous ses contrôles (noté présent, demande envoyée, feuille ouverte, pas déjà signé).
- **Jeton du QR** : `idCours.idCompte.fenêtre.mac`, HMAC-SHA256, fenêtre de **10 s**. Le jeton de la fenêtre précédente reste accepté (temps de visée, latence) : un jeton vit entre 10 et 20 s. Il n'est délivré (`GET /cours/{id}/qr-signature`) qu'à un élève dont la signature est attendue pour ce cours.
- **Deux étapes sur le téléphone**, parce que la saisie du mot de passe prend plus de 20 s :
  1. `/scan?jeton=…` (page publique) échange aussitôt le jeton contre un **laissez-passer de 5 min** (`POST /qr-signature/scan`, route publique) ;
  2. `/signer/{cours}?passe=…` exige la connexion (la connexion garde ce chemin en retour), puis le back vérifie que le laissez-passer est **celui de l'élève connecté** et de ce cours (`POST /cours/{id}/qr-signature/verification`).
- **Sans état** : rien n'est écrit en base. Les MAC sont calculés avec une clé dérivée de `JWT_SECRET` (`HMAC(JWT_SECRET, libellé)`), jamais la clé des JWT elle-même. Le type (jeton ou laissez-passer) entre dans le MAC : l'un ne peut pas servir pour l'autre. Les MAC sont comparés en temps constant.
- La route publique du scan **ignore l'en-tête `Authorization`** : un téléphone qui garde un jeton de connexion expiré n'y reçoit pas de 401.
- Génération du QR dans le front avec **`uqr`** (MIT, aucune dépendance) : matrice dessinée en SVG dans le template, jamais injectée par `innerHTML`. Toujours noir sur blanc, marge de 4 modules, correction M.

## Conséquences
- Une photo du QR envoyée à quelqu'un ne sert plus au bout de 20 s, et ne sert de toute façon qu'à l'élève à qui il a été délivré : le laissez-passer est refusé (410) à tout autre compte.
- Les identifiants du cours et du compte sont lisibles dans le QR : ce ne sont pas des secrets, et ils ne donnent aucun droit.
- Changer `JWT_SECRET` invalide aussi les QR et laissez-passer en cours (sans gravité : 5 min au plus).
- L'ordinateur interroge l'API toutes les 10 s tant que le QR est affiché, en plus de l'interrogation des demandes toutes les 5 s.
- En local, un téléphone ne joint pas `localhost` : pour essayer avec un vrai téléphone, ouvrir le front par l'adresse IP du poste sur le réseau local (le QR reprend l'adresse du site affiché).
- Le point ouvert de l'ADR 0009 sur la provenance (QR ou application) disparaît : il n'y a plus qu'un chemin de signature.
- L'ancien parcours (routes, types `QrToken`, `ScanResponse`, `SignatureRequest`, intentions des mocks) est retiré du contrat.

## Alternatives écartées
- **Rotation dans le front seul** : un QR qui change sans vérification par le back n'est qu'un effet visuel.
- **Jeton exigé pour signer** : une route de signature réservée au QR serait contournable tant que la signature directe sur téléphone existe (ADR 0009).
- **Vérifier le jeton du QR après la connexion, sans laissez-passer** : il expirerait presque toujours pendant la saisie du mot de passe.
- **Connexion automatique par le QR (lien magique)** : écartée par l'équipe (connexion obligatoire), et un QR photographié donnerait accès au compte.
- **Laissez-passer en base** (intention de l'ADR 0005) : une table et un nettoyage pour une information que le HMAC porte déjà.
- **`qrcode` (npm)** : trois dépendances (`pngjs`, `yargs`, `dijkstrajs`) pour un besoin couvert par `uqr`.
