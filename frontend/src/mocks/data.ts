import type { Compte, Cours, LigneEmargement, Promotion, Salle } from '../app/core/api/models';

/**
 * « Base de données » des mocks.
 *
 * - Dans les tests (Vitest), elle vit en mémoire et resetDb() la remet à zéro après chaque test.
 * - Dans le navigateur (mode mock), demarrer.mock.ts active le partage entre onglets : la base
 *   est gardée dans le localStorage, pour qu'un formateur dans un onglet et un élève dans un
 *   autre voient les mêmes données (pointage, demande de signature, signatures en direct).
 *   Elle repart de zéro chaque jour, ou avec le bouton « Réinitialiser les données de démo ».
 *
 * Comptes de démo (mot de passe commun : MOT_DE_PASSE_DEMO) :
 *   - prof@ecole.fr     → PROF (Claire Martin, cours de la promo B3 Dev)
 *   - prof2@ecole.fr    → PROF (Thomas Nguyen, cours de la promo B1 Cyber)
 *   - alice@ecole.fr    → ETUDIANT (promo B3 Dev)
 *   - bob@ecole.fr      → ETUDIANT (promo B3 Dev)
 *   - ines@ecole.fr     → ETUDIANT (promo B3 Dev)
 *   - chloe@ecole.fr    → ETUDIANT (promo B1 Cyber)
 *   - admin@ecole.fr    → ADMIN
 *
 * Ils sont proposés sur la page de connexion en mode mock (voir src/app/demo/).
 */
export const MOT_DE_PASSE_DEMO = 'demo1234';

/** Durée de validité d'un jeton de QR code. */
export const QR_FENETRE_MS = 15_000;
/** Durée pendant laquelle l'étudiant peut signer après avoir scanné. */
export const INTENTION_DUREE_MS = 5 * 60_000;

export interface Intention {
  coursId: number;
  etudiantId: number;
  expireLe: number;
}

/** Objets simples uniquement (pas de Map) : la base doit pouvoir passer par JSON.stringify. */
export interface MockDb {
  /** Jour de création (YYYY-MM-DD local) : la base partagée repart de zéro le lendemain. */
  jour: string;
  promotions: Promotion[];
  salles: Salle[];
  comptes: Compte[];
  cours: Cours[];
  /** Feuilles d'émargement, indexées par id de cours. */
  emargements: Record<number, LigneEmargement[]>;
  /** Intentions de signature créées au scan, indexées par intentionId. */
  intentions: Record<string, Intention>;
  /** Salle attitrée de chaque promo (id de salle), indexée par id de promo ; absente = aucune. */
  sallesAttitrees: Record<number, number>;
  /**
   * Mot de passe des comptes créés par l'administration, indexé par id de compte. Les comptes de
   * démo n'en ont pas : ils utilisent MOT_DE_PASSE_DEMO. Le vrai back ne stocke qu'un haché BCrypt.
   */
  motsDePasse: Record<number, string>;
  sequence: number;
}

const CLE_STOCKAGE = 'emargement.mock-db';

/** Jour local au format YYYY-MM-DD. */
function jourLocal(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Date du jour (décalée de `jours`) à l'heure donnée, heure locale du navigateur, au format ISO. */
function aujourdhuiA(heures: number, minutes = 0, jours = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + jours);
  d.setHours(heures, minutes, 0, 0);
  return d.toISOString();
}

/** Champs d'un cours dont la feuille n'a jamais été ouverte. */
export const FEUILLE_VIERGE = {
  emargementOuvert: false,
  emargementOuvertLe: null,
  signatureDemandeeLe: null,
  feuilleValideeLe: null,
} as const satisfies Partial<Cours>;

function creerDb(): MockDb {
  const b3: Promotion = { id: 1, nom: 'B3 Dev' };
  const b1: Promotion = { id: 2, nom: 'B1 Cyber' };
  const salle: Salle = { id: 1, numero: 204 };
  const salle101: Salle = { id: 2, numero: 101 };

  const prof: Compte = {
    id: 1,
    role: 'PROF',
    nom: 'Martin',
    prenom: 'Claire',
    mail: 'prof@ecole.fr',
    promotion: null,
  };
  const alice: Compte = {
    id: 2,
    role: 'ETUDIANT',
    nom: 'Durand',
    prenom: 'Alice',
    mail: 'alice@ecole.fr',
    promotion: b3,
  };
  const bob: Compte = {
    id: 3,
    role: 'ETUDIANT',
    nom: 'Petit',
    prenom: 'Bob',
    mail: 'bob@ecole.fr',
    promotion: b3,
  };
  const admin: Compte = {
    id: 4,
    role: 'ADMIN',
    nom: 'Admin',
    prenom: 'Super',
    mail: 'admin@ecole.fr',
    promotion: null,
  };
  const prof2: Compte = {
    id: 5,
    role: 'PROF',
    nom: 'Nguyen',
    prenom: 'Thomas',
    mail: 'prof2@ecole.fr',
    promotion: null,
  };
  const chloe: Compte = {
    id: 6,
    role: 'ETUDIANT',
    nom: 'Leroy',
    prenom: 'Chloé',
    mail: 'chloe@ecole.fr',
    promotion: b1,
  };
  const ines: Compte = {
    id: 7,
    role: 'ETUDIANT',
    nom: 'Moreau',
    prenom: 'Inès',
    mail: 'ines@ecole.fr',
    promotion: b3,
  };

  const profRef = { id: prof.id, nom: prof.nom, prenom: prof.prenom };

  const coursMatin: Cours = {
    id: 1,
    nomCours: 'Architecture logicielle',
    debut: aujourdhuiA(9),
    fin: aujourdhuiA(12, 30),
    promotion: b3,
    prof: profRef,
    salle,
    ...FEUILLE_VIERGE,
  };
  const coursAprem: Cours = {
    ...coursMatin,
    id: 2,
    nomCours: 'Tests automatisés',
    debut: aujourdhuiA(13, 30),
    fin: aujourdhuiA(17),
  };
  /** Demain : ne doit pas apparaître dans les cours du jour. */
  const coursDemain: Cours = {
    ...coursMatin,
    id: 3,
    nomCours: 'Revue de code',
    debut: aujourdhuiA(9, 0, 1),
    fin: aujourdhuiA(12, 0, 1),
  };
  /** Cours d'un autre prof et d'une autre promo : pour tester les droits. */
  const coursCyber: Cours = {
    id: 4,
    nomCours: 'Sécurité des réseaux',
    debut: aujourdhuiA(10),
    fin: aujourdhuiA(12),
    promotion: b1,
    prof: { id: prof2.id, nom: prof2.nom, prenom: prof2.prenom },
    salle: salle101,
    ...FEUILLE_VIERGE,
  };

  return {
    jour: jourLocal(),
    promotions: [b3, b1],
    salles: [salle, salle101],
    comptes: [prof, alice, bob, admin, prof2, chloe, ines],
    cours: [coursMatin, coursAprem, coursDemain, coursCyber],
    emargements: {},
    intentions: {},
    sallesAttitrees: { [b3.id]: salle.id, [b1.id]: salle101.id },
    motsDePasse: {},
    sequence: 100,
  };
}

export let db: MockDb = creerDb();

let partageEntreOnglets = false;

/** Mode mock dans le navigateur : la base est gardée dans le localStorage, commune à tous les onglets. */
export function activerPartageEntreOnglets(): void {
  partageEntreOnglets = true;
  chargerDb();
}

/** Relit la base partagée (écrite par un autre onglet). Sans effet dans les tests. */
export function chargerDb(): void {
  if (!partageEntreOnglets) return;
  try {
    const brut = localStorage.getItem(CLE_STOCKAGE);
    const lue = brut ? (JSON.parse(brut) as MockDb) : null;
    // Une base enregistrée par une version précédente des mocks (sans les champs ajoutés depuis) repart de zéro.
    if (
      lue?.jour === jourLocal() &&
      lue.sallesAttitrees &&
      lue.motsDePasse &&
      lue.cours.every((c) => typeof c.nomCours === 'string')
    ) {
      db = lue;
      return;
    }
  } catch {
    // Base illisible (format d'une ancienne version) : on repart de zéro.
  }
  db = creerDb();
  sauvegarderDb();
}

/** Enregistre la base partagée après une modification. Sans effet dans les tests. */
export function sauvegarderDb(): void {
  if (partageEntreOnglets) {
    localStorage.setItem(CLE_STOCKAGE, JSON.stringify(db));
  }
}

/** Remet les données de démo à zéro (et dans tous les onglets en mode partagé). */
export function resetDb(): void {
  db = creerDb();
  sauvegarderDb();
}

export function prochainId(): number {
  db.sequence += 1;
  return db.sequence;
}
