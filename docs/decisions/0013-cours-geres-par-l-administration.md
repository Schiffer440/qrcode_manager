# 0013 — Cours créés et planifiés par l'administration

- **Statut** : Proposée
- **Date** : 2026-12-17

## Contexte
L'ADR 0012 avait reporté la gestion des cours par l'administration (« lot 4 »). Jusqu'ici, un formateur créait lui-même ses cours (`POST /cours`, formateur tiré du jeton), et la réponse du back (`jour`, `heureDebut`, `profId` à plat) ne suivait pas le contrat `Cours` du front (`debut`/`fin` en ISO, objets `promotion`, `prof`, `salle`, état de la feuille). Rien n'empêchait deux cours dans la même salle à la même heure.

Décisions prises le 2026-12-16 :
- c'est le centre qui planifie : **seule l'administration crée, modifie et supprime les cours**, en choisissant le formateur, la promo, la salle, le jour et les horaires ;
- un onglet « Cours » dans `/admin`, avec liste filtrable, création, modification et suppression ;
- un créneau déjà pris est **refusé** ;
- la réponse du back est alignée sur le contrat dans la même branche.

## Décision
- **Droits** : `POST /cours`, `PUT /cours/{id}` et `DELETE /cours/{id}` sont réservés à l'ADMIN (`SecurityConfig`). Le formateur garde la lecture de ses cours et la gestion de leur feuille ; l'étudiant, la lecture des cours de sa promo.
- **Formateur désigné par l'id de son compte** (`profId`), comme partout dans l'administration (ADR 0012). Un compte qui n'a pas le rôle PROF ou pas de fiche formateur donne 400 « Formateur inconnu. », comme une promo ou une salle inconnues.
- **Horaires** : le contrat envoie `debut` et `fin` en ISO 8601 avec fuseau ; le back les ramène à l'heure de Paris et les stocke dans les colonnes existantes `jour`, `heure_debut`, `heure_fin` (pas de migration). Début et fin doivent tomber le même jour à Paris, la fin après le début ; les secondes sont ignorées.
- **Conflits de créneau (409)** : la salle, le formateur ou la promo ont déjà un autre cours le même jour sur des horaires qui se chevauchent (`debut < autre.fin` et `fin > autre.debut` : un cours qui finit à 12 h et un autre qui commence à 12 h ne se chevauchent pas). Le message nomme le premier conflit trouvé, dans cet ordre : salle, formateur, promo. En modification, le cours lui-même est exclu.
- **Concurrence** : avant de vérifier les conflits, le back verrouille (`select … for update`) la promo, la salle et la fiche du formateur, toujours dans cet ordre. Deux créations simultanées sur la même salle, le même formateur ou la même promo passent donc l'une après l'autre, et la seconde voit la première. C'est le même résultat qu'une contrainte d'exclusion PostgreSQL (`btree_gist`), sans extension à activer sur Supabase.
- **Feuille ouverte = cours figé (409)** : dès qu'une feuille d'émargement existe pour le cours, il n'est plus ni modifiable ni supprimable. La feuille prouve qui était présent à ce cours, à cette heure, dans cette salle ; la changer après coup fausserait la preuve. (La suppression serait de toute façon refusée par la clé étrangère.)
- **Réponse alignée sur le contrat** : `CoursResponse` porte `debut`/`fin` (heure de Paris avec son décalage), `promotion { id, nom }`, `prof { id du compte, nom, prenom }`, `salle { id, numero }` et l'état de la feuille.
- **Interface** : onglet « Cours » (`/admin/cours`), sur la même base que les autres onglets (`onglet-liste.ts`). Saisie d'un jour et de deux heures (pas d'une date-heure complète : un cours tient dans une journée). La salle attitrée de la promo est proposée quand on choisit la promo, sans écraser une salle déjà choisie. Filtres par jour, promo et formateur, recherche par texte. Le refus 409 est affiché tel quel.
- **Mode démo** : le bouton « Créer un cours de test » du formateur écrit directement dans la base de démo (comme « Réinitialiser »), sans passer par l'API qui le lui refuserait. Il n'existe qu'en configuration `mock`.

## Conséquences
- Le formateur ne peut plus créer de cours : un cours imprévu passe par l'administration.
- L'onglet Cours marche contre le vrai back, pas seulement en mode mock.
- **État de la feuille, partiel** : le back ne connaît pas encore la demande de signature ni la date de validation (colonnes `signature_demandee_le` et `validee_le` prévues dans `docs/schema.md`, pas encore en base). `signatureDemandeeLe` et `feuilleValideeLe` valent donc toujours `null` ; `emargementOuvert` vaut « feuille créée et pas clôturée » (`emargement.valide` = clôturée dans le back actuel) et `emargementOuvertLe` la date de création de la feuille. Une feuille clôturée s'affiche « Feuille fermée » au lieu de « Feuille validée » jusqu'à l'ajout de ces colonnes.
- Pas de cours récurrents (chaque lundi…) ni de duplication : un cours à la fois.
- Un cours peut être créé dans le passé (rattrapage d'un oubli) : aucune règle ne l'interdit.

## Alternatives écartées
- **Garder la création par le formateur en plus de l'administration** : deux sources de planification, et `profId` à accepter pour l'un et refuser pour l'autre sur la même route.
- **Route séparée `/admin/cours`** : les autres rubriques de l'administration n'ont pas de préfixe ; les droits sont dans `SecurityConfig`.
- **Simple avertissement en cas de conflit** : un double usage de salle passerait sans que personne le lise.
- **Contrainte d'exclusion en base** : il faudrait l'extension `btree_gist` et des colonnes `tsrange`, alors que le schéma stocke jour et heures séparément ; le verrou des lignes donne la même garantie.
- **Modification limitée (nom ou salle seulement) après ouverture de la feuille** : plus de règles à expliquer pour un cas rare. Une erreur repérée après l'ouverture se corrige en créant un autre cours.
