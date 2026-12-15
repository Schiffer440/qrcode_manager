# Schéma de base de données

> **Statut : en cours de modification par l'équipe.** Ce document reprend la proposition issue de la revue du schéma ; il sera remplacé par la première migration du back une fois le schéma arrêté.

## Exigence principale

Pour chaque cours, on doit pouvoir prouver **qui était présent, qui a signé et qui était absent**, et cette feuille ne doit plus changer après coup (même si un étudiant change de promo ensuite). D'où :

- une ligne `emargement` est créée pour **chaque étudiant attendu** à l'ouverture de l'émargement, avec le statut `ABSENT` ;
- le scan du QR renseigne `scanne_le` (preuve de présence) et passe le statut à `PRESENT` ou `RETARD` ;
- la signature renseigne `signe_le` et `signature` ;
- toute correction manuelle est tracée dans `emargement_log`.

« Présent et a signé » : `statut IN ('PRESENT','RETARD') AND signe_le IS NOT NULL`.

## Proposition

```sql
create table compte (
  id        bigint generated always as identity primary key,
  role      text not null check (role in ('ETUDIANT','PROF','ADMIN')),
  nom       text not null,
  prenom    text not null,
  mail      text not null,
  mdp_hash  text not null,                         -- BCrypt, jamais en clair
  actif     boolean not null default true,         -- on désactive, on ne supprime pas
  cree_le   timestamptz not null default now()
);
create unique index compte_mail_uk on compte (lower(mail));

create table promotion (id bigint generated always as identity primary key, nom text not null unique);
create table salle     (id bigint generated always as identity primary key, nom text not null unique);

create table eleve (
  id           bigint generated always as identity primary key,
  compte_id    bigint not null unique references compte on delete restrict,
  promotion_id bigint not null references promotion on delete restrict
);
create index eleve_promotion_idx on eleve (promotion_id);

create table prof (
  id        bigint generated always as identity primary key,
  compte_id bigint not null unique references compte on delete restrict
);

create table cours (
  id                   bigint generated always as identity primary key,
  intitule             text not null,
  debut                timestamptz not null,
  fin                  timestamptz not null check (fin > debut),
  promotion_id         bigint not null references promotion on delete restrict,
  prof_id              bigint not null references prof on delete restrict,
  salle_id             bigint references salle on delete set null,
  emargement_ouvert_le timestamptz,
  emargement_ferme_le  timestamptz
);
create index cours_promo_debut_idx on cours (promotion_id, debut);
create index cours_prof_debut_idx  on cours (prof_id, debut);

create table emargement (
  id         bigint generated always as identity primary key,
  cours_id   bigint not null references cours on delete restrict,
  eleve_id   bigint not null references eleve on delete restrict,
  statut     text not null default 'ABSENT'
             check (statut in ('ABSENT','PRESENT','RETARD','EXCUSE')),
  methode    text check (methode in ('QR','MANUEL')),
  scanne_le  timestamptz,
  signe_le   timestamptz,
  signature  text,                                 -- tracé SVG ou chemin vers le fichier
  unique (cours_id, eleve_id),
  check (signe_le is null or signature is not null)
);
create index emargement_eleve_idx on emargement (eleve_id);

create table emargement_log (
  id             bigint generated always as identity primary key,
  emargement_id  bigint not null references emargement on delete restrict,
  auteur_id      bigint references compte,
  action         text not null,
  ancien_statut  text,
  nouveau_statut text,
  horodatage     timestamptz not null default now(),
  ip             inet,
  user_agent     text
);
```

## Points ouverts

- Garder la table `prof` (la base garantit qu'un cours a bien un prof) ou faire pointer `cours.prof_id` vers `compte` (plus simple, vérification dans le code) ?
- Supabase : activer la RLS sur toutes les tables, sans policy, si l'API Supabase reste exposée (le back se connecte avec le rôle propriétaire et n'est pas concerné).
