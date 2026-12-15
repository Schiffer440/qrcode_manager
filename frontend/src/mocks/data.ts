import type { Compte, Cours, LigneEmargement, Promotion, Salle } from '../app/core/api/models';

/**
 * « Base de données » en mémoire des mocks. Elle est remise à zéro par resetDb()
 * (entre deux tests, ou au rechargement de la page en dev).
 *
 * Comptes de démo (mot de passe commun : MOT_DE_PASSE_DEMO) :
 *   - prof@ecole.fr     → PROF
 *   - alice@ecole.fr    → ETUDIANT (promo B3 Dev)
 *   - bob@ecole.fr      → ETUDIANT (promo B3 Dev)
 *   - admin@ecole.fr    → ADMIN
 */
export const MOT_DE_PASSE_DEMO = 'demo1234';

/** Durée de validité d'un jeton de QR code. */
export const QR_FENETRE_MS = 15_000;
/** Durée pendant laquelle l'étudiant peut signer après avoir scanné. */
export const INTENTION_DUREE_MS = 5 * 60_000;

export interface MockDb {
  promotions: Promotion[];
  salles: Salle[];
  comptes: Compte[];
  cours: Cours[];
  /** Feuilles d'émargement, indexées par id de cours. */
  emargements: Map<number, LigneEmargement[]>;
  /** Intentions de signature créées au scan, indexées par intentionId. */
  intentions: Map<string, { coursId: number; etudiantId: number; expireLe: number }>;
  sequence: number;
}

/** Date du jour à l'heure donnée (heure locale du navigateur), au format ISO. */
function aujourdhuiA(heures: number, minutes = 0): string {
  const d = new Date();
  d.setHours(heures, minutes, 0, 0);
  return d.toISOString();
}

function creerDb(): MockDb {
  const b3: Promotion = { id: 1, nom: 'B3 Dev' };
  const salle: Salle = { id: 1, nom: 'B204' };

  const prof: Compte = { id: 1, role: 'PROF', nom: 'Martin', prenom: 'Claire', mail: 'prof@ecole.fr', promotion: null };
  const alice: Compte = { id: 2, role: 'ETUDIANT', nom: 'Durand', prenom: 'Alice', mail: 'alice@ecole.fr', promotion: b3 };
  const bob: Compte = { id: 3, role: 'ETUDIANT', nom: 'Petit', prenom: 'Bob', mail: 'bob@ecole.fr', promotion: b3 };
  const admin: Compte = { id: 4, role: 'ADMIN', nom: 'Admin', prenom: 'Super', mail: 'admin@ecole.fr', promotion: null };

  const profRef = { id: prof.id, nom: prof.nom, prenom: prof.prenom };

  const coursMatin: Cours = {
    id: 1,
    intitule: 'Architecture logicielle',
    debut: aujourdhuiA(9),
    fin: aujourdhuiA(12, 30),
    promotion: b3,
    prof: profRef,
    salle,
    emargementOuvertLe: null,
    emargementFermeLe: null,
  };
  const coursAprem: Cours = {
    ...coursMatin,
    id: 2,
    intitule: 'Tests automatisés',
    debut: aujourdhuiA(13, 30),
    fin: aujourdhuiA(17),
  };

  return {
    promotions: [b3],
    salles: [salle],
    comptes: [prof, alice, bob, admin],
    cours: [coursMatin, coursAprem],
    emargements: new Map(),
    intentions: new Map(),
    sequence: 100,
  };
}

export let db: MockDb = creerDb();

export function resetDb(): void {
  db = creerDb();
}

export function prochainId(): number {
  db.sequence += 1;
  return db.sequence;
}
