/** Texte comparable pour une recherche : minuscules, sans accents ni espaces superflus. */
export function normaliser(texte: string): string {
  return texte.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/\s+/g, ' ').trim();
}

/**
 * Vrai si chaque mot de la recherche apparaît dans l'une des valeurs (« ines more » trouve « Inès Moreau »).
 * Une recherche vide correspond à tout.
 */
export function correspond(
  recherche: string,
  ...valeurs: readonly (string | number | null | undefined)[]
): boolean {
  const mots = normaliser(recherche).split(' ').filter(Boolean);
  if (mots.length === 0) return true;
  const texte = normaliser(valeurs.filter((v) => v !== null && v !== undefined).join(' '));
  return mots.every((mot) => texte.includes(mot));
}
