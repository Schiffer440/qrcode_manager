-- Déroulé de la feuille d'émargement et signature depuis l'application (ADR 0009, ADR 0014).
-- Ne plus modifier ce fichier une fois appliqué : toute évolution passe par une nouvelle migration.
--
-- États d'une feuille (table emargement) :
--   ouverte = true,  validee_le null      → pointage, demande de signature et signature possibles ;
--   ouverte = false, validee_le null      → fermée (suspendue), peut être rouverte ;
--   ouverte = false, validee_le non null  → validée, figée : elle fait foi.
-- La colonne valide (V1) est gardée et reste vraie exactement pour une feuille validée.

alter table public.emargement
    add column ouverte boolean not null default true,
    add column signature_demandee_le timestamptz,
    add column validee_le timestamptz;

-- Feuilles clôturées par l'ancienne route PUT /emargements/{id}/cloturer : elles sont considérées
-- comme validées. L'heure exacte n'ayant jamais été enregistrée, on prend celle de l'ouverture.
update public.emargement
set ouverte = false, validee_le = date_creation
where valide;

alter table public.emargement
    add constraint emargement_valide_ck check (valide = (validee_le is not null)),
    add constraint emargement_validee_fermee_ck check (validee_le is null or not ouverte);

-- Signature d'un élève : heure de l'acte. Le tracé est rangé dans signature_path (V3) :
-- l'attribut d d'un chemin SVG, jamais un SVG complet ni une URL (ADR 0014).
alter table public.emargement_eleve
    add column signe_le timestamptz;

-- Lignes signées par l'ancienne route PUT …/signer : elle renseignait heure en même temps que signe.
update public.emargement_eleve ee
set signe_le = coalesce(ee.heure, e.date_creation),
    heure = coalesce(ee.heure, e.date_creation)
from public.emargement e
where e.id = ee.emargement_id and ee.signe;

alter table public.emargement_eleve
    -- signe (V1) reste vrai exactement pour une ligne signée.
    add constraint emargement_eleve_signe_ck check (signe = (signe_le is not null)),
    -- On ne signe que noté présent : une ligne signée garde son heure de présence.
    add constraint emargement_eleve_signe_present_ck check (signe_le is null or heure is not null);

-- Une signature a toujours un tracé. NOT VALID : les lignes signées avant cette migration
-- (ancienne route, sans tracé) restent telles quelles ; toute nouvelle écriture est contrôlée.
alter table public.emargement_eleve
    add constraint emargement_eleve_trace_ck check (signe_le is null or signature_path is not null) not valid;

-- Demandes de signature d'un élève et historique : lignes d'un élève, sur toutes ses feuilles.
-- Même nom que dans db/constraints.sql : pas de doublon là où ce script a déjà été lancé à la main.
create index if not exists idx_emargement_eleve_eleve on public.emargement_eleve (eleve_id);
