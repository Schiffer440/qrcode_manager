import type { LigneEmargement } from '../app/core/api/models';
import { db, prochainId } from '../mocks/data';

/** Tracé de signature valide (attribut d d'un chemin SVG). */
export const TRACE_VALIDE = 'M10 150 L60 90 L110 140 L160 70';

/**
 * Met directement la fausse base dans l'état « signatures demandées » pour un cours de Claire Martin
 * (promo B3 Dev : Alice, Bob, Inès), avec les élèves donnés notés présents.
 * Pour tester un écran sans rejouer tout le déroulé par l'API.
 */
export function feuilleEnSignature(presents: string[], coursId = 1): LigneEmargement[] {
  const cours = db.cours.find((c) => c.id === coursId)!;
  const maintenant = new Date().toISOString();
  Object.assign(cours, {
    emargementOuvert: true,
    emargementOuvertLe: maintenant,
    signatureDemandeeLe: maintenant,
  });
  const lignes: LigneEmargement[] = db.comptes
    .filter((c) => c.role === 'ETUDIANT' && c.promotion?.id === cours.promotion.id)
    // Même ordre que la feuille créée par l'API : par nom.
    .sort((a, b) => a.nom.localeCompare(b.nom, 'fr'))
    .map((e) => {
      const present = presents.includes(e.mail);
      return {
        id: prochainId(),
        etudiant: { id: e.id, nom: e.nom, prenom: e.prenom },
        statut: present ? 'PRESENT' : 'ABSENT',
        scanneLe: present ? maintenant : null,
        signeLe: null,
        signature: null,
      };
    });
  db.emargements[coursId] = lignes;
  return lignes;
}
