import type { Role } from '../api/models';

/** Libellé d'un rôle tel qu'on l'affiche aux utilisateurs (vocabulaire du centre, pas du code). */
export const LIBELLE_ROLE: Readonly<Record<Role, string>> = {
  PROF: 'Formateur',
  ETUDIANT: 'Étudiant',
  ADMIN: 'Administration',
};
