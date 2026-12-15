# 0007 — Feuille d'émargement figée à l'ouverture

- **Statut** : Remplacée par [0008](0008-schema-equipe-statut-deduit.md) (proposée : cette fiche reste la référence si la 0008 est rejetée)
- **Date** : 2026-12-15

## Contexte
Il faut pouvoir prouver, pour chaque cours, qui était présent, qui a signé et qui était absent. Calculer les absents à la lecture (étudiants de la promo sans émargement) donne un résultat qui change si un étudiant change de promo ou est désactivé plus tard.

## Décision
- À l'ouverture de l'émargement, une ligne `ABSENT` est créée pour chaque étudiant attendu : c'est la liste figée de ce jour-là.
- Le scan renseigne `scanne_le` et passe la ligne à `PRESENT` ou `RETARD` ; la signature renseigne `signe_le`.
- Contrainte `UNIQUE (cours_id, eleve_id)` : pas de doublon, même en cas de double clic.
- Toute correction manuelle est tracée dans `emargement_log` (auteur, ancien et nouveau statut, horodatage).

## Conséquences
- La feuille d'un cours est une simple lecture, absents compris, et ne change plus après coup.
- On distingue « présent mais n'a pas signé » de « présent et a signé ».
- Il faut créer les lignes à l'ouverture (une écriture par étudiant attendu), dans une transaction.

## Alternatives écartées
- **Absents calculés à la lecture** : historique non fiable.
- **Un booléen `validite`** : ne distingue pas absent, présent non signé, retard, excusé.
