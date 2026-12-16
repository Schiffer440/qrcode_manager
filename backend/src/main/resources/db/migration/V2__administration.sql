-- Espace d'administration (ADR 0012) : salle attitrée des promos et règles d'unicité
-- dont dépendent les listes et formulaires de l'administration.
-- Ne plus modifier ce fichier une fois appliqué : toute évolution passe par une nouvelle migration.

-- Salle attitrée d'une promo : proposée par défaut à la création d'un cours, jamais imposée.
-- Supprimer la salle retire simplement l'attribution (les cours, eux, bloquent la suppression).
alter table public.promotion
    add column salle bigint references public.salle (id) on delete set null;
create index promotion_salle_idx on public.promotion (salle);

-- Deux promos « B3 Dev » et « b3 dev » rendraient les listes déroulantes ambiguës.
create unique index promotion_nom_uk on public.promotion (lower(nom));

-- Deux salles 204 aussi.
alter table public.salle add constraint salle_numero_uk unique (numero);

-- La connexion se fait par mail sans tenir compte de la casse (findByMailIgnoreCase) :
-- l'unicité doit donc l'ignorer aussi. L'ancienne contrainte unique (mail) reste en place.
create unique index compte_mail_lower_uk on public.compte (lower(mail));

-- Un rôle inattendu serait refusé par la base plutôt que découvert en production.
-- Les rôles saisis à la main en minuscules ou avec des espaces (dashboard Supabase, avant l'ADR 0010)
-- sont d'abord remis au format attendu, sinon la contrainte ne pourrait pas être posée.
update public.compte set role = upper(trim(role)) where role <> upper(trim(role));
alter table public.compte
    add constraint compte_role_ck check (role in ('ETUDIANT', 'PROF', 'ADMIN'));

-- Un compte correspond à au plus une fiche formateur et une fiche élève :
-- l'administration identifie formateurs et élèves par l'id de leur compte.
alter table public.prof add constraint prof_compte_uk unique (compte);
alter table public.eleve add constraint eleve_compte_uk unique (compte);
create index eleve_promotion_idx on public.eleve (promotion);

-- Vérifications de suppression (« des cours ont lieu dans cette salle », « sont attribués à ce formateur »…).
create index cours_salle_idx on public.cours (salle);
create index cours_prof_idx on public.cours (prof);
create index cours_promo_idx on public.cours (promo);
