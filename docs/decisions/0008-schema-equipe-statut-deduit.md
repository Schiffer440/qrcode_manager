# 0008 — Schéma de l'équipe : statut déduit de l'heure de scan

- **Statut** : Proposée (remplace [0007](0007-feuille-emargement-figee.md)) ; règle du retard retirée par [0009](0009-signature-depuis-l-app.md)
- **Date** : 2026-12-15

## Contexte
L'équipe a arrêté son schéma (tables `compte`, `eleve`, `prof`, `promotion`, `salle`, `cours`, `emargement`, `emargement_eleve`). Il est plus simple que la proposition de l'ADR 0007 : pas de colonne `statut`, pas de journal `emargement_log`, un booléen `validite` sur la session d'émargement, et les heures de cours en `date` + `time`.
> Note du 2026-12-16 : l'intitulé du cours a finalement été ajouté par l'équipe sous le nom `cours.nom_cours` (contrat : `Cours.nomCours`), repris par la migration V3 ; voir [ADR 0012](0012-espace-administration.md).

Il lui manquait trois éléments sans lesquels le contrat d'API ne tient pas : l'intitulé du cours, la signature, et une unicité correcte sur `emargement_eleve` (le diagramme rendait `eleve_id` unique seul).

## Décision
- On garde le schéma de l'équipe et on y ajoute seulement : `cours.intitule`, `emargement_eleve.signe_le` et `signature`, `unique (emargement_id, eleve_id)`, l'unicité du mail et des contraintes `check` (détail dans [`docs/schema.md`](../schema.md)).
- **La liste reste figée** (principe de l'ADR 0007) : à l'ouverture, une ligne `emargement_eleve` avec `heure = null` est créée pour chaque élève de la promo, dans une transaction.
- `emargement` représente la **session** d'émargement d'un cours : `validite = true` tant qu'elle est ouverte, `false` une fois fermée ; `date_creation` est la première ouverture.
- Le **statut n'est pas stocké** : `ABSENT` si `heure` est nul, `RETARD` si le scan a eu lieu plus de 10 min après le début du cours, sinon `PRESENT`.
- Pointage manuel : le prof peut marquer présent (renseigne `heure`) ou absent (vide `heure`). Repasser en absent une ligne **déjà signée** est refusé (409) : sans journal, ce serait effacer une preuve sans trace.
- Les heures de cours sont l'heure légale de Paris ; l'API continue d'exposer `debut` / `fin` en ISO 8601 avec fuseau, calculés par le back.

## Conséquences
- Le contrat perd `EXCUSE`, `methode` et `emargementFermeLe` ; `Cours` gagne `emargementOuvert` ; `Salle` passe de `nom` à `numero` ; la salle d'un cours devient obligatoire.
- Le retard dépend de la règle des 10 min : la changer reclasse aussi les cours passés (le statut est recalculé à chaque lecture).
- Une correction manuelle n'est pas tracée (ni auteur, ni ancien statut).
- Un cours ne peut pas déborder sur le lendemain.

## Alternatives écartées
- **Schéma de l'image sans ajout** : impossible d'afficher le nom d'un cours, de prouver qui a signé, et un élève n'aurait pu émarger qu'une seule fois.
- **Absents calculés à la lecture** (élèves de la promo sans ligne) : le diagramme le permettait, mais l'historique changerait si un élève change de promo. La colonne `heure` facultative permet de garder la liste figée sans rien ajouter.
- **Garder `statut` et `emargement_log` (ADR 0007)** : plus complet (excusés, traçabilité), mais écarté par l'équipe pour rester simple sur 4 après-midis. À réintroduire si la traçabilité des corrections devient une exigence.
