# Schéma de base de données

> **Statut : schéma de l'équipe (2026-12-15), avec les ajouts minimaux nécessaires au contrat d'API.** La structure existante est importée de Supabase en migration Flyway `V1` (`make db-import-supabase`, [ADR 0010](decisions/0010-migrations-flyway-import-supabase.md)) ; la `V2` applique les ajouts dont l'administration a besoin (voir « Migration V2 »), la `V4` ceux de la feuille d'émargement (voir « Migration V4 », [ADR 0014](decisions/0014-feuille-emargement-cote-back.md)). Décision associée : [ADR 0008](decisions/0008-schema-equipe-statut-deduit.md).

## Exigence principale

Pour chaque cours, on doit pouvoir prouver **qui était présent, qui a signé et qui était absent**. Cette feuille ne doit plus changer après coup, même si un étudiant change de promo ensuite. D'où :

- à l'ouverture de l'émargement, une ligne `emargement` (la session) est créée pour le cours, puis une ligne `emargement_eleve` avec `heure = null` pour **chaque élève de la promo** : c'est la liste figée ;
- le formateur pointe les présents : cela renseigne `heure` (preuve de présence ; le QR code de l'[ADR 0016](decisions/0016-qr-code-signature-sur-telephone.md) ne fait qu'ouvrir la signature sur le téléphone) ;
- le formateur envoie la demande de signature (`signature_demandee_le`) : les élèves notés présents signent depuis l'app, ce qui renseigne `signe_le` et `signature` ;
- le formateur valide la feuille (`validee_le`) : les présents qui n'ont pas signé repassent absents, puis plus rien ne change ([ADR 0009](decisions/0009-signature-depuis-l-app.md)).

> Les noms réels des colonnes, après la migration V4, diffèrent du schéma cible ci-dessous : voir « Migration V4 ».

Le statut renvoyé par l'API n'est pas stocké, il est **déduit** : `ABSENT` si `heure is null`, sinon `PRESENT`.

« Présent et a signé » : `heure is not null and signe_le is not null`.

## Schéma

Les noms de tables sont en minuscules : avec `Emargement_Eleve`, PostgreSQL (et Supabase) imposerait des guillemets dans chaque requête.
Les colonnes marquées `-- ajout` ne figurent pas sur le diagramme de l'équipe ; la raison est donnée en dessous.

```sql
create table compte (
  id      bigint generated always as identity primary key,
  role    varchar not null check (role in ('ETUDIANT','PROF','ADMIN')),  -- ajout : check
  nom     varchar not null,
  prenom  varchar not null,
  mail    varchar not null,
  mdp     varchar not null              -- hash BCrypt, jamais le mot de passe en clair
);
create unique index compte_mail_lower_uk on compte (lower(mail));       -- ajout (V2)

create table promotion (
  id     bigint generated always as identity primary key,
  nom    varchar not null unique,                                        -- ajout : not null, unique (casse ignorée)
  salle  bigint references salle on delete set null                      -- ajout : salle attitrée (ADR 0012)
);

create table salle (
  id      bigint generated always as identity primary key,
  numero  integer not null unique                                        -- ajout : unique
);

create table eleve (
  id         bigint generated always as identity primary key,
  compte     bigint not null unique references compte on delete restrict,
  promotion  bigint not null references promotion on delete restrict
);
create index eleve_promotion_idx on eleve (promotion);

create table prof (
  id      bigint generated always as identity primary key,
  compte  bigint not null unique references compte on delete restrict
);

create table cours (
  id           bigint generated always as identity primary key,
  nom_cours    text not null,                                            -- ajout (V3, nom choisi par l'équipe dans Supabase)
  jour         date not null,
  heure_debut  time not null,           -- heure de Paris (voir « Dates »)
  heure_fin    time not null check (heure_fin > heure_debut),            -- ajout : check
  promo        bigint not null references promotion on delete restrict,
  prof         bigint not null references prof on delete restrict,
  salle        bigint not null references salle on delete restrict
);
create index cours_promo_jour_idx on cours (promo, jour);
create index cours_prof_jour_idx  on cours (prof, jour);

-- Session d'émargement d'un cours : une seule par cours.
create table emargement (
  id             bigint generated always as identity primary key,
  validite       boolean not null default true,  -- true = ouverte (pointage, scan, signature), false = fermée
  cours          bigint not null unique references cours on delete restrict,
  date_creation  timestamptz not null default now(),  -- première ouverture
  signature_demandee_le  timestamptz,                                      -- ajout (ADR 0009)
  validee_le             timestamptz,   -- feuille validée : plus aucune modification  -- ajout (ADR 0009)
  check (validee_le is null or validite = false)                          -- ajout
);

-- Une ligne par élève attendu, créée à l'ouverture (liste figée).
create table emargement_eleve (
  id             bigint generated always as identity primary key,
  heure          timestamptz,           -- pointage du formateur ou scan ; null = absent
  emargement_id  bigint not null references emargement on delete restrict,
  eleve_id       bigint not null references eleve on delete restrict,
  signe_le       timestamptz,                                            -- ajout
  signature      text,                  -- attribut d d'un chemin SVG (M/L et nombres)  -- ajout
  unique (emargement_id, eleve_id),                                      -- ajout (remplace l'unicité de eleve_id seul)
  check (signe_le is null or (signature is not null and heure is not null))  -- ajout
);
create index emargement_eleve_eleve_idx on emargement_eleve (eleve_id);
```

### Ajouts par rapport au diagramme, et pourquoi

| Ajout | Raison |
|---|---|
| `cours.nom_cours` | Sans lui, les écrans ne peuvent afficher que « salle 204, 9h-12h » (champ `Cours.nomCours` du contrat). |
| `emargement_eleve.signe_le`, `signature` | Sans eux, on ne peut pas prouver qui a **signé** (distinct de qui a scanné), et `POST /emargements/signature` n'a rien où écrire. |
| `unique (emargement_id, eleve_id)` | Le diagramme marque `eleve_id` unique **seul** : un élève ne pourrait émarger qu'une fois dans toute sa scolarité. L'unicité doit porter sur le couple (une ligne par élève et par session), ce qui bloque aussi les doublons en cas de double clic. |
| index unique sur `lower(mail)` | La connexion se fait par mail : deux comptes avec le même mail rendraient la connexion ambiguë. |
| `check` sur `role` et les heures | Une valeur inattendue (`'prof'` en minuscules, fin avant début) serait refusée par la base plutôt que découverte en production. |
| `promotion.nom not null unique`, `salle.numero unique` | Une promo sans nom ou deux salles « 204 » rendraient les listes déroulantes ambiguës. |

## Migration V2 (espace d'administration, ADR 0012)

`V2__administration.sql` applique la partie de ce schéma dont l'administration a besoin :

| Élément | Contenu |
|---|---|
| `promotion.salle` | Salle attitrée, facultative, `on delete set null` |
| `promotion_nom_uk` | Nom de promo unique, casse ignorée (`lower(nom)`) |
| `salle_numero_uk` | Numéro de salle unique |
| `compte_mail_lower_uk` | Mail unique, casse ignorée (l'ancienne contrainte `unique (mail)` reste) |
| `compte_role_ck` | Rôle `ETUDIANT`, `PROF` ou `ADMIN` (les rôles existants sont d'abord mis en majuscules) |
| `prof_compte_uk`, `eleve_compte_uk` | Une fiche formateur et une fiche élève au plus par compte |
| index | `eleve(promotion)`, `cours(salle)`, `cours(prof)`, `cours(promo)` |

Le reste (colonnes de signature `signe_le`/`signature`, `timestamptz`) viendra dans une migration suivante, avec la reprise des cours.

## Migration V3 (rattrapage du dashboard Supabase)

Deux colonnes avaient été ajoutées depuis le dashboard Supabase après l'import de V1, contrairement à l'ADR 0010 : `cours.nom_cours` (`text not null`) et `emargement_eleve.signature_path` (`text`). `V3__rattrapage_dashboard_supabase.sql` les ajoute avec `add column if not exists` : elle crée les colonnes en local et ne fait rien sur Supabase, qui les a déjà. Les cours locaux qui existaient avant reçoivent le nom provisoire « Cours sans nom ».

Volontairement non repris : la RLS activée sur toutes les tables et la fonction `rls_auto_enable()`, réglage de sécurité automatique propre à Supabase (le back se connecte en propriétaire des tables).

**Mesurer l'écart entre Supabase et le dépôt** (sans toucher à V1 ni à la base locale) : `scripts/importer-schema-supabase.sh <fichier temporaire.sql>`, puis comparer avec V1 + migrations suivantes appliquées sur un PostgreSQL vierge. Tout écart se reprend dans une nouvelle migration, jamais dans V1.

**Avant de déployer sur Supabase** : la V2 échoue en entier, et le back refuse de démarrer, si les données contiennent des doublons. Chacune de ces requêtes doit répondre zéro ligne (SQL Editor de Supabase, en lecture seule) :

```sql
select lower(nom), count(*) from promotion group by 1 having count(*) > 1;
select numero, count(*) from salle group by 1 having count(*) > 1;
select lower(mail), count(*) from compte group by 1 having count(*) > 1;
select compte, count(*) from prof group by 1 having count(*) > 1;
select compte, count(*) from eleve group by 1 having count(*) > 1;
select role from compte where upper(trim(role)) not in ('ETUDIANT', 'PROF', 'ADMIN');
-- Cours sans nom : la V3 les renommerait « Cours sans nom ».
select id from cours where nom_cours is null;
```

## Migration V4 (feuille d'émargement, ADR 0014)

`V4__workflow_signature.sql` ajoute ce dont le déroulé de signature a besoin, en gardant les colonnes de l'équipe :

| Élément | Contenu |
|---|---|
| `emargement.ouverte` | `true` = pointage et signature possibles ; `false` = fermée (suspendue) ou validée |
| `emargement.signature_demandee_le`, `validee_le` | Demande de signature aux présents ; validation (feuille figée) |
| `emargement_valide_ck` | `valide` (V1) reste vraie exactement pour une feuille validée |
| `emargement_validee_fermee_ck` | Une feuille validée n'est plus ouverte |
| `emargement_eleve.signe_le` | Acte de signature |
| `emargement_eleve.signature_path` (V3) | **Tracé** de la signature : attribut `d` d'un chemin SVG (pas une URL) |
| `emargement_eleve_signe_ck` | `signe` (V1) reste vrai exactement pour une ligne signée |
| `emargement_eleve_signe_present_ck` | Une ligne signée a une heure de présence |
| `emargement_eleve_trace_ck` (`not valid`) | Une nouvelle signature a un tracé ; les lignes signées avant V4 (ancienne route, sans tracé) restent telles quelles |
| `idx_emargement_eleve_eleve` | Index de `db/constraints.sql`, créé s'il n'existe pas |

Données reprises : une feuille `valide` devient validée (date de validation = date d'ouverture, l'heure réelle n'ayant jamais été enregistrée) ; une ligne `signe` reçoit `signe_le` (son heure de présence, à défaut l'ouverture de la feuille).

## Dates

- `cours.jour`, `heure_debut` et `heure_fin` sont l'heure **légale de Paris** (pas d'UTC). Le back reconstruit les instants avec `ZonedDateTime.of(jour, heure, ZoneId.of("Europe/Paris"))` et les renvoie en ISO 8601 avec fuseau (`Cours.debut` / `Cours.fin` dans le contrat).
- Un cours commence et finit **le même jour** : le back refuse en 400 une création dont `debut` et `fin` (convertis à l'heure de Paris) tombent sur deux jours différents.
- Les horodatages d'événements (`date_creation`, `heure`, `signe_le`) restent en `timestamptz`.

## Correspondance avec le contrat d'API (`models.ts`)

| Contrat | Base |
|---|---|
| `Cours.nomCours` | `cours.nom_cours` |
| `Cours.debut` / `fin` | `cours.jour` + `heure_debut` / `heure_fin`, à l'heure de Paris |
| `Cours.emargementOuvert` | `emargement.ouverte and validee_le is null` (`false` s'il n'existe pas encore de ligne `emargement`) |
| `Cours.emargementOuvertLe` | `emargement.date_creation` |
| `Cours.signatureDemandeeLe` | `emargement.signature_demandee_le` |
| `Cours.feuilleValideeLe` | `emargement.validee_le` |
| `Salle.numero` | `salle.numero` |
| `LigneEmargement.id` | `emargement_eleve.id` |
| `LigneEmargement.scanneLe` | `emargement_eleve.heure` |
| `LigneEmargement.signeLe`, `signature` | `emargement_eleve.signe_le`, `signature_path` (V4) |
| `LigneEmargement.statut` | déduit : `PRESENT` si `heure` est renseignée |
| `LigneEmargement.etudiant.id`, `Compte.id` | `compte.id` (pas `eleve.id`) |

## Limites assumées (voir ADR 0008)

- Pas de statut `EXCUSE` ni `RETARD`, ni de journal des corrections manuelles : une correction du prof n'est pas tracée.
- Toute signature passe par la même route, sur ordinateur ou sur téléphone (ADR 0016) : pas de provenance à enregistrer.
- Pour protéger la preuve, le back refuse (409) de repasser en absent une ligne déjà signée.
- `salle.numero` est un entier : une salle nommée « B204 » ne peut pas être enregistrée telle quelle.
- Supabase : activer la RLS sur toutes les tables, sans policy, si l'API Supabase reste exposée (le back se connecte avec le rôle propriétaire et n'est pas concerné).
