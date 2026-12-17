-- Ferme l'accès aux tables par l'API REST de Supabase (ADR 0015).
-- Ne plus modifier ce fichier une fois appliqué : toute évolution passe par une nouvelle migration.
--
-- Supabase expose le schéma public par son API REST (PostgREST), avec une clé publique (« anon ») que
-- n'importe qui peut trouver. Selon l'âge du projet, les tables créées par Flyway peuvent recevoir les
-- droits par défaut des rôles anon et authenticated : la table compte (mails, hachés des mots de passe)
-- serait alors lisible, et toutes les tables modifiables, en contournant les contrôles de Spring.
--
-- L'application n'utilise pas cette API : tout passe par Spring. On active donc la sécurité au niveau
-- des lignes (RLS) SANS AUCUNE POLITIQUE : un rôle qui n'est pas propriétaire de la table ne voit
-- aucune ligne et ne peut rien écrire, quels que soient ses droits sur la table.
--
-- Spring n'est pas concerné : il se connecte avec le rôle qui a créé les tables par Flyway (postgres
-- sur Supabase, l'utilisateur de la base en local). Le propriétaire d'une table n'est pas soumis à sa
-- RLS, tant qu'on n'ajoute pas FORCE ROW LEVEL SECURITY : ne jamais l'ajouter.
--
-- Toute nouvelle table doit activer la RLS dans sa migration (vérifié par SecuriteBaseTest).

alter table public.compte           enable row level security;
alter table public.prof             enable row level security;
alter table public.eleve            enable row level security;
alter table public.promotion        enable row level security;
alter table public.salle            enable row level security;
alter table public.cours            enable row level security;
alter table public.emargement       enable row level security;
alter table public.emargement_eleve enable row level security;

-- En plus, sur Supabase : retrait de tous les droits des rôles de l'API sur les tables existantes.
--   - La RLS ne couvre pas TRUNCATE : seul le retrait du droit l'empêche.
--   - Historique de Flyway : PAS de RLS possible ici. Pendant une migration, Flyway garde un verrou sur
--     sa table d'historique depuis une autre connexion : un ALTER TABLE dessus attendrait ce verrou
--     indéfiniment (constaté le 2026-12-17, le démarrage reste bloqué). Le retrait des droits, lui, passe ;
--     sans lui, l'API pourrait effacer l'historique et faire rejouer ou échouer les migrations.
-- Ces rôles n'existent que sur Supabase : rien à faire en local ni en CI. Les tables créées plus tard
-- peuvent recevoir à nouveau leurs droits par défaut : leur RLS reste la protection principale.
do $$
declare
    role_api text;
begin
    foreach role_api in array array['anon', 'authenticated'] loop
        if exists (select 1 from pg_roles where rolname = role_api) then
            execute format('revoke all on all tables in schema public from %I', role_api);
        end if;
    end loop;
end $$;
