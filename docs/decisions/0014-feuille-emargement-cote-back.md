# 0014 — Feuille d'émargement côté back : états, stockage de la signature et verrous

- **Statut** : Proposée
- **Date** : 2026-12-17

## Contexte
Le front et les mocks suivaient déjà le déroulé de l'[ADR 0009](0009-signature-depuis-l-app.md) : ouvrir la feuille, pointer les présents, demander les signatures, les suivre, valider. Le back n'avait que des routes hors contrat (`POST /cours/{id}/emargement`, `GET /emargements/{id}/eleves`, `PUT …/eleves/{eleveId}/signer`, `PUT …/cloturer`), qui contournaient les règles :
- `…/signer` laissait signer un élève **sans qu'il ait été noté présent**, sans tracé ;
- `…/cloturer` validait **sans repasser absents** les présents non signés ;
- la réouverture ajoutait les nouveaux élèves de la promo : la liste n'était pas figée.

La base n'avait ni date de demande de signature, ni date de validation, ni heure de signature. Elle avait en revanche deux colonnes de l'équipe : `emargement.valide` (vraie = clôturée) et `emargement_eleve.signature_path` (ajoutée au dashboard Supabase, jamais utilisée).

Décisions prises le 2026-12-17 :
- implémenter le **parcours depuis l'application** seulement ; le parcours QR (jeton HMAC, scan, intention de signature) fera l'objet d'un lot suivant, avec son écran ;
- ranger le tracé dans **`signature_path`** plutôt que d'ajouter une colonne `signature` ;
- **supprimer** les anciennes routes, remplacées par celles du contrat.

## Décision
- **Routes** : celles de [`docs/api.md`](../api.md) : ouverture, fermeture, feuille, pointage, demande de signature, validation, signature depuis l'app, `/me/demandes-signature`, `/me/emargements`. Même comportement et même ordre des refus que les mocks.
- **Migration V4** :
  - `emargement.ouverte` (ouverte / fermée), `signature_demandee_le` et `validee_le` ;
  - `emargement_eleve.signe_le`.
  - `valide` et `signe` (V1) sont gardées **en phase** par des contraintes `check` : `valide = (validee_le is not null)`, `signe = (signe_le is not null)`. Une ligne signée a une heure de présence, et un tracé (contrainte `not valid` : les lignes signées par l'ancienne route, sans tracé, restent telles quelles).
- **Tracé** : uniquement l'attribut `d` d'un chemin SVG, rangé dans `signature_path`. Il est vérifié par `TraceSignature` : 20 000 caractères au plus, puis la grammaire du contrat sur toute la chaîne. L'expression est écrite avec un quantificateur possessif, pour qu'un tracé de 20 000 caractères ne fasse pas déborder la pile.
- **Liste figée** : les lignes sont créées à la **première** ouverture seulement ; rouvrir ne les recalcule pas.
- **Verrous** : toute écriture sur une feuille ou ses lignes verrouille d'abord la feuille (`select … for update`).
  - Une feuille déjà chargée est verrouillée par `EntityManager.refresh(…, PESSIMISTIC_WRITE)`, et la ligne concernée est relue après le verrou. Une simple requête de verrouillage renverrait l'instance déjà en mémoire, et Hibernate réécrit toutes les colonnes d'une ligne modifiée : sans relecture, un pointage « absent » qui croise une signature effacerait cette signature (prouvé par `ConcurrenceFeuilleTest`).
  - La première ouverture verrouille le cours. Sa modification et sa suppression par l'administration le verrouillent aussi : elles ne peuvent plus croiser une ouverture.
- **Heures** enregistrées à la microseconde (précision de `timestamptz`), avec l'horloge injectée.

## Conséquences
- Le front fonctionne contre le vrai back sans modification : il suivait déjà le contrat.
- La feuille validée fait foi : plus aucune route ne la modifie (409), et le cours lui-même est figé (ADR 0013).
- Le nom `signature_path` ne dit pas « tracé SVG » : l'entité l'expose sous le nom `signature`, et ce document en garde la raison.
- Les feuilles clôturées par l'ancienne route sont reprises comme validées, avec leur date d'ouverture comme date de validation (l'heure réelle n'a jamais été enregistrée).
- La provenance d'une signature (app ou QR) n'est toujours pas enregistrée : à traiter avec le parcours QR (ADR 0009, points ouverts).

## Alternatives écartées
- **Nouvelle colonne `signature`** (comme dans `docs/schema.md` jusqu'ici) : deux colonnes pour un même usage, dont une jamais remplie.
- **Réutiliser `valide` pour « ouverte »** : son sens (vraie = clôturée) aurait été inversé pour les données existantes de Supabase.
- **Garder les anciennes routes à côté** : deux façons de signer et de clôturer, dont une qui ignore les règles de l'ADR 0009.
- **Verrou optimiste (`@Version`)** : il faut une colonne de plus et une nouvelle tentative côté front. Sur une feuille, les écritures simultanées sont rares et courtes : les mettre en file d'attente suffit.
