-- A executer dans Supabase SQL Editor.
-- Ce script suppose que les tables sont dans le schema public.
-- Si elles sont dans app, remplace public par app dans les commandes ci-dessous.

-- Une seule feuille d'emargement par cours.
CREATE UNIQUE INDEX IF NOT EXISTS uq_emargement_cours
    ON public.emargement (cours);

-- Un eleve ne peut apparaitre qu'une seule fois sur une feuille.
CREATE UNIQUE INDEX IF NOT EXISTS uq_emargement_eleve
    ON public.emargement_eleve (emargement_id, eleve_id);

-- Valeurs par defaut utiles lors de la creation des lignes.
ALTER TABLE public.emargement
    ALTER COLUMN valide SET DEFAULT FALSE;

ALTER TABLE public.emargement
    ALTER COLUMN date_creation SET DEFAULT NOW();

ALTER TABLE public.emargement_eleve
    ALTER COLUMN signe SET DEFAULT FALSE;

-- Index pour les lectures frequentes des feuilles et cours.
CREATE INDEX IF NOT EXISTS idx_emargement_eleve_eleve
    ON public.emargement_eleve (eleve_id);
