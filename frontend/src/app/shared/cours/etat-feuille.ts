import type { Cours } from '../../core/api/models';

/**
 * Où en est la feuille d'un cours, en mots ; null si elle n'a jamais été ouverte.
 * `actif` : la feuille accepte encore pointage et signatures. Utilisé par l'accueil du formateur
 * et par l'onglet Cours de l'administration.
 */
export function etatFeuille(cours: Cours): { libelle: string; actif: boolean } | null {
  if (cours.feuilleValideeLe) return { libelle: 'Feuille validée', actif: false };
  if (cours.emargementOuvert && cours.signatureDemandeeLe)
    return { libelle: 'Signatures en cours', actif: true };
  if (cours.emargementOuvert) return { libelle: 'Feuille ouverte', actif: true };
  if (cours.emargementOuvertLe) return { libelle: 'Feuille fermée', actif: false };
  return null;
}
