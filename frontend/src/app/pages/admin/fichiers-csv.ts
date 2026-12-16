import type { EleveImporte } from '../../core/api/models';

/**
 * Fichiers CSV produits par l'administration, prévus pour être ouverts dans Excel en français :
 * point-virgule, fins de ligne Windows, BOM UTF-8 (sans lui, Excel lit les accents de travers).
 */

const BOM = '\uFEFF';
const FIN_DE_LIGNE = '\r\n';

/**
 * Une cellule CSV sûre. Un tableur exécute une cellule qui commence par =, +, -, @ (ou une tabulation,
 * un retour chariot) comme une formule : un nom d'élève piégé (« =HYPERLINK(...) ») deviendrait un lien
 * malveillant chez l'administration (injection de formule, OWASP « CSV Injection »). On la préfixe d'une
 * apostrophe, qui la force en texte, puis on l'entoure de guillemets en doublant ceux qu'elle contient.
 */
export function celluleCsv(valeur: string): string {
  // Espaces en tête ignorés (certains tableurs les sautent) ; variantes pleine chasse (＝ ＋ － ＠) comprises.
  const texte = /^\s*[=+\-@\uFF1D\uFF0B\uFF0D\uFF20]|^[\t\r]/.test(valeur) ? `'${valeur}` : valeur;
  return `"${texte.replaceAll('"', '""')}"`;
}

function ligneCsv(cellules: readonly string[]): string {
  return cellules.map(celluleCsv).join(';');
}

/** Identifiants des élèves importés, à transmettre à chacun : nom, prénom, mail, promo, mot de passe. */
export function csvIdentifiants(eleves: readonly EleveImporte[]): string {
  const lignes = [
    ligneCsv(['nom', 'prenom', 'mail', 'promo', 'mot de passe provisoire']),
    ...eleves.map((e) =>
      ligneCsv([e.nom, e.prenom, e.mail, e.promotion.nom, e.motDePasseProvisoire]),
    ),
  ];
  return BOM + lignes.join(FIN_DE_LIGNE) + FIN_DE_LIGNE;
}

/** Fichier modèle d'import : l'en-tête attendu et un exemple. */
export function csvModeleImport(): string {
  return (
    BOM +
    ['nom;prenom;mail', 'Durand;Alice;alice.durand@ecole.fr'].join(FIN_DE_LIGNE) +
    FIN_DE_LIGNE
  );
}

/** Fait télécharger un texte comme fichier, sans passer par le serveur. */
export function telecharger(nomFichier: string, contenu: string): void {
  const url = URL.createObjectURL(new Blob([contenu], { type: 'text/csv;charset=utf-8' }));
  const lien = document.createElement('a');
  lien.href = url;
  lien.download = nomFichier;
  lien.click();
  // Libéré au tour suivant : certains navigateurs lisent l'URL après le clic.
  setTimeout(() => URL.revokeObjectURL(url));
}
