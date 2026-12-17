# 0012 — Espace d'administration : référentiels, comptes et import CSV

- **Statut** : Proposée
- **Date** : 2026-12-16

## Contexte
Le centre doit créer et tenir à jour les promos, les salles, les formateurs et les élèves, puis répartir les élèves dans les promos. Avant cette fiche, le back ne permettait que de créer et lister ces éléments, en deux appels pour un formateur ou un élève (compte, puis fiche) : un échec du second appel laissait un compte sans fiche. Les erreurs ne suivaient pas non plus le format promis par le contrat (`{ status, title, detail }`).

Décisions prises avec l'équipe le 2026-12-16 :
- « classe » désigne la **salle attitrée** d'une promo ;
- un formateur est rattaché à une promo **par ses cours**, sans table de liaison ;
- l'administration choisit un **mot de passe provisoire** à la création d'un compte ;
- la gestion des cours par l'administration est **reportée** : le back des cours ne suit pas encore le contrat et un coéquipier y travaille. L'espace du formateur, d'abord reporté lui aussi, a été fait ensuite (voir « Interface »). La gestion des cours a été faite ensuite : voir [ADR 0013](0013-cours-geres-par-l-administration.md).

## Décision
- **Routes** existantes complétées (création, liste, modification, suppression) : `/promotions`, `/salles`, `/profs`, `/eleves`, plus `POST /eleves/import`. Tout est réservé à l'ADMIN, sauf la lecture des promos et des salles (tout compte connecté), règles déjà présentes dans `SecurityConfig` ; seules les routes de l'espace formateur (`/me/promotions`) y ont été ajoutées.
- **Identifiants** : un formateur et un élève sont désignés par l'**id de leur compte**, comme `Cours.prof.id` et `LigneEmargement.etudiant.id` dans le contrat. La création et la suppression du compte et de sa fiche se font dans une seule transaction.
- **Salle attitrée** : colonne `promotion.salle`, facultative, `on delete set null` (migration V2). Elle est seulement proposée à la création d'un cours, jamais imposée.
- **Suppressions refusées (409)** quand elles feraient perdre une preuve ou un rattachement : une promo qui a des élèves ou des cours, une salle où des cours ont lieu, un formateur qui a des cours, un élève qui figure sur une feuille d'émargement. On change d'abord l'élève de promo ; l'historique, lui, reste.
- **Import CSV, tout ou rien** : colonnes `nom`, `prenom` et `mail` repérées par l'en-tête, point-virgule ou virgule, UTF-8 ou Windows-1252 (export Excel). Toutes les lignes sont vérifiées avant toute création, avec les mêmes règles que le formulaire. La moindre erreur refuse le fichier entier, avec la liste des lignes à corriger. Maximum 100 élèves par fichier et 256 Ko : chaque mot de passe est haché par BCrypt (environ 80 ms).
- **Mots de passe des élèves importés** : 12 caractères générés par `SecureRandom`, renvoyés **une seule fois** dans la réponse de l'import et stockés seulement hachés.
- **Erreurs** : toutes au format problem details (RFC 9457). Les erreurs de validation ajoutent `champs` (un message par champ), un import refusé ajoute `lignes`. Le message de PostgreSQL n'est jamais renvoyé.
- **Recherche** : faite dans le navigateur sur les listes déjà chargées (quelques centaines de lignes au plus). Le back filtre seulement les élèves par promo (`?promotionId=`).
- **Unicité** (migration V2) : nom de promo et mail sans tenir compte de la casse, numéro de salle, une fiche formateur et une fiche élève au plus par compte. Rôles limités à `ETUDIANT`, `PROF` et `ADMIN` en majuscules ; la V2 remet d'abord en majuscules les rôles saisis à la main.

### Interface (lots 5 à 7, 2026-12-16)
- **Page `/admin`** (rôle ADMIN) avec un onglet par rubrique : Promos, Salles, Formateurs, Élèves. Chaque onglet est une route enfant (`/admin/promos`…) : un rechargement ou un lien partagé y ramène. Ce sont des liens de navigation (`aria-current="page"`), pas le motif ARIA « tablist », puisque chacun change d'adresse.
- Le filtre par promo des élèves est dans l'adresse (`/admin/eleves?promo=1`), ce qui permet au lien « 3 élèves » de l'onglet Promos d'y mener directement.
- Suppression **confirmée dans la ligne**, sans fenêtre modale du navigateur ; le refus du serveur (409) est affiché tel quel.
- Mots de passe provisoires **affichés en clair** à la saisie (l'administration doit les transmettre), avec un bouton « Générer » (`crypto.getRandomValues`, sans biais de modulo).
- Identifiants d'un import téléchargeables en CSV pour Excel (BOM, point-virgule), **protégés contre l'injection de formules** : une cellule qui commence par `=`, `+`, `-`, `@`, une tabulation ou un retour chariot est préfixée d'une apostrophe.
- **Espace formateur** (`/mes-promos`, rôle PROF) : routes `GET /me/promotions` et `GET /me/promotions/{id}/eleves`, formateur tiré du jeton, 403 sur une promo sans cours avec lui (y compris inexistante : rien n'est révélé). Les élèves y sont montrés sans leur mail.
- L'en-tête propose les liens du rôle : « Administration » ; « Mes cours » et « Mes promos ».

## Conséquences
- Plus de compte orphelin créé par l'administration.
- La preuve de présence d'un cours passé ne peut pas disparaître avec un élève, un formateur ou une salle.
- L'administration transmet elle-même les mots de passe provisoires. Il n'existe encore ni changement obligatoire à la première connexion, ni réinitialisation par mail (Mailpit est déjà dans la stack pour le faire plus tard).
- `POST /api/comptes` ne crée plus que des comptes ADMIN (400 sinon) : un formateur ou un élève passe par `/profs` ou `/eleves`, qui créent aussi sa fiche.
- **Droits du back des cours** (relecture de sécurité du 2026-12-16). Aucune route des cours et des feuilles ne vérifiait la propriété : un formateur pouvait lire, modifier, supprimer ou clôturer les cours et feuilles des autres (et lire les mails de leurs élèves), créer un cours au nom d'un autre (`profId` dans le corps), un étudiant signer à la place d'un camarade, et tout compte lire tous les cours. Ce qui contournait aussi le 403 de l'espace formateur. Corrigé : l'identité vient du jeton (`CompteConnecte`), `profId` a disparu de `CoursRequest`, et `CoursService`/`EmargementService` vérifient la propriété (404 si la ressource n'existe pas, puis 403). La forme des réponses des cours restait hors contrat : alignée par l'ADR 0013, qui réserve aussi la planification des cours à l'administration (`profId` revient dans la requête, mais pour l'ADMIN seulement).
- **Non traité, à décider** :
  - un changement de mot de passe ne coupe pas les jetons déjà émis (valables 8 h) : ajouter une date `jetons_valides_depuis` au compte et refuser les jetons plus anciens ;
  - le stockage de la signature : la colonne `emargement_eleve.signature_path` (ajoutée par l'équipe, reprise en V3) et le tracé prévu par le contrat (`signature`, ADR 0009) ne doivent pas coexister ; une fiche est à écrire avant le back de la signature ;
  - `db/constraints.sql` a peut-être été joué à la main sur Supabase : à vérifier puis à reprendre dans une migration (ADR 0010).
- **Nom du cours** (décidé le 2026-12-16) : l'équipe avait ajouté `cours.nom_cours` depuis le dashboard Supabase. On garde ce nom de colonne et le contrat s'y aligne : `Cours.intitule` devient `Cours.nomCours`. La migration V3 rattrape cette colonne et `emargement_eleve.signature_path` sans rien changer sur Supabase (`add column if not exists`), et `CoursRequest`/`CoursResponse` portent `nomCours`.
- **Déploiement** : sur Supabase, la V2 échoue (et le back ne démarre pas, sans rien modifier) s'il existe des doublons de nom de promo, de mail ou de numéro de salle. Les rechercher avant le déploiement (requêtes dans `docs/schema.md`).

## Alternatives écartées
- **Une table `classe` qui regroupe des promos** : pas de besoin réel ; la « classe » est la salle de la promo.
- **Une table prof ↔ promo** : les cours relient déjà un formateur à une promo, une seconde source de vérité pourrait les contredire.
- **Suppression en cascade** : elle effacerait des feuilles d'émargement, donc des preuves.
- **Import ligne par ligne qui garde les lignes valides** : l'administration devrait retrouver qui a été créé avant de relancer, avec un risque de doublons.
- **Mot de passe provisoire envoyé par mail** : il faudrait écrire un parcours d'activation ; reporté.
- **Recherche côté serveur** : plus de code et de surface d'attaque (`like` à échapper) pour des listes de quelques centaines de lignes.
