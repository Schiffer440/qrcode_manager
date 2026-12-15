# Schéma de base de données

> **Statut : schéma de l'équipe (2026-12-15), avec les ajouts minimaux nécessaires au contrat d'API.** La structure existante est importée de Supabase en migration Flyway `V1` (`make db-import-supabase`, [ADR 0010](decisions/0010-migrations-flyway-import-supabase.md)) ; les ajouts marqués `-- ajout` ci-dessous iront dans la `V2`. Décision associée : [ADR 0008](decisions/0008-schema-equipe-statut-deduit.md).

## Exigence principale

Pour chaque cours, on doit pouvoir prouver **qui était présent, qui a signé et qui était absent**. Cette feuille ne doit plus changer après coup, même si un étudiant change de promo ensuite. D'où :

- à l'ouverture de l'émargement, une ligne `emargement` (la session) est créée pour le cours, puis une ligne `emargement_eleve` avec `heure = null` pour **chaque élève de la promo** : c'est la liste figée ;
- le formateur pointe les présents, ou l'élève scanne le QR : cela renseigne `heure` (preuve de présence) ;
- le formateur envoie la demande de signature (`signature_demandee_le`) : les élèves notés présents signent depuis l'app, ce qui renseigne `signe_le` et `signature` ;
- le formateur valide la feuille (`validee_le`) : les présents qui n'ont pas signé repassent absents, puis plus rien ne change ([ADR 0009](decisions/0009-signature-depuis-l-app.md)).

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
create unique index compte_mail_uk on compte (lower(mail));             -- ajout

create table promotion (
  id   bigint generated always as identity primary key,
  nom  varchar not null unique                                           -- ajout : not null, unique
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
  intitule     varchar not null,                                         -- ajout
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
| `cours.intitule` | Sans lui, les écrans ne peuvent afficher que « salle 204, 9h-12h » (champ `Cours.intitule` du contrat). |
| `emargement_eleve.signe_le`, `signature` | Sans eux, on ne peut pas prouver qui a **signé** (distinct de qui a scanné), et `POST /emargements/signature` n'a rien où écrire. |
| `unique (emargement_id, eleve_id)` | Le diagramme marque `eleve_id` unique **seul** : un élève ne pourrait émarger qu'une fois dans toute sa scolarité. L'unicité doit porter sur le couple (une ligne par élève et par session), ce qui bloque aussi les doublons en cas de double clic. |
| index unique sur `lower(mail)` | La connexion se fait par mail : deux comptes avec le même mail rendraient la connexion ambiguë. |
| `check` sur `role` et les heures | Une valeur inattendue (`'prof'` en minuscules, fin avant début) serait refusée par la base plutôt que découverte en production. |
| `promotion.nom not null unique`, `salle.numero unique` | Une promo sans nom ou deux salles « 204 » rendraient les listes déroulantes ambiguës. |

## Dates

- `cours.jour`, `heure_debut` et `heure_fin` sont l'heure **légale de Paris** (pas d'UTC). Le back reconstruit les instants avec `ZonedDateTime.of(jour, heure, ZoneId.of("Europe/Paris"))` et les renvoie en ISO 8601 avec fuseau (`Cours.debut` / `Cours.fin` dans le contrat).
- Un cours commence et finit **le même jour** : le back refuse en 400 une création dont `debut` et `fin` (convertis à l'heure de Paris) tombent sur deux jours différents.
- Les horodatages d'événements (`date_creation`, `heure`, `signe_le`) restent en `timestamptz`.

## Correspondance avec le contrat d'API (`models.ts`)

| Contrat | Base |
|---|---|
| `Cours.debut` / `fin` | `cours.jour` + `heure_debut` / `heure_fin`, à l'heure de Paris |
| `Cours.emargementOuvert` | `emargement.validite` (`false` s'il n'existe pas encore de ligne `emargement`) |
| `Cours.emargementOuvertLe` | `emargement.date_creation` |
| `Cours.signatureDemandeeLe` | `emargement.signature_demandee_le` |
| `Cours.feuilleValideeLe` | `emargement.validee_le` |
| `Salle.numero` | `salle.numero` |
| `LigneEmargement.id` | `emargement_eleve.id` |
| `LigneEmargement.scanneLe` | `emargement_eleve.heure` |
| `LigneEmargement.signeLe`, `signature` | `emargement_eleve.signe_le`, `signature` |
| `LigneEmargement.statut` | déduit : `PRESENT` si `heure` est renseignée |
| `LigneEmargement.etudiant.id`, `Compte.id` | `compte.id` (pas `eleve.id`) |

## Limites assumées (voir ADR 0008)

- Pas de statut `EXCUSE` ni `RETARD`, ni de journal des corrections manuelles : une correction du prof n'est pas tracée.
- La provenance d'une signature (QR ou application) n'est pas enregistrée (ADR 0009).
- Pour protéger la preuve, le back refuse (409) de repasser en absent une ligne déjà signée.
- `salle.numero` est un entier : une salle nommée « B204 » ne peut pas être enregistrée telle quelle.
- Supabase : activer la RLS sur toutes les tables, sans policy, si l'API Supabase reste exposée (le back se connecte avec le rôle propriétaire et n'est pas concerné).
