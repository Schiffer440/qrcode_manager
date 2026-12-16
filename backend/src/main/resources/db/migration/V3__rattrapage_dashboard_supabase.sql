-- Rattrapage des colonnes ajoutées depuis le dashboard Supabase après l'import de V1
-- (écart mesuré le 2026-12-16 en comparant le schéma Supabase à V1 + V2).
-- Ne plus modifier ce fichier une fois appliqué : toute évolution passe par une nouvelle migration.
--
-- Supabase a déjà ces colonnes, pas les bases locales : chaque instruction ne fait rien si la colonne
-- existe déjà, pour que cette migration s'applique dans les deux cas.
-- Non repris volontairement : la RLS activée sur toutes les tables et la fonction rls_auto_enable(),
-- réglage de sécurité automatique propre à Supabase (le back se connecte en propriétaire des tables).

-- Nom du cours affiché sur les écrans (contrat : Cours.nomCours, ADR 0012).
alter table public.cours add column if not exists nom_cours text;
-- Cours créés en local avant cette migration : un nom provisoire, à corriger depuis l'application.
update public.cours set nom_cours = 'Cours sans nom' where nom_cours is null;
alter table public.cours alter column nom_cours set not null;

-- Emplacement de la signature d'un élève (entité EmargementEleve.signaturePath).
alter table public.emargement_eleve add column if not exists signature_path text;
