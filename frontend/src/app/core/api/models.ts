/**
 * Contrat d'API entre le front Angular et le back Spring.
 *
 * Ces types sont la référence partagée : les mocks MSW (src/mocks) les respectent,
 * et le back doit renvoyer exactement ces formes. Toute évolution de l'API passe
 * d'abord par ce fichier (et sa revue en PR), puis par les handlers de mock.
 *
 * Les dates sont des chaînes ISO 8601 avec fuseau (ex. "2026-12-15T09:00:00+01:00").
 */

export type Role = 'ETUDIANT' | 'PROF' | 'ADMIN';

export type StatutEmargement = 'ABSENT' | 'PRESENT' | 'RETARD' | 'EXCUSE';

export type MethodeEmargement = 'QR' | 'MANUEL';

export interface Compte {
  id: number;
  role: Role;
  nom: string;
  prenom: string;
  mail: string;
  /** Renseigné uniquement pour un étudiant. */
  promotion: Promotion | null;
}

export interface Promotion {
  id: number;
  nom: string;
}

export interface Salle {
  id: number;
  nom: string;
}

export interface Cours {
  id: number;
  intitule: string;
  debut: string;
  fin: string;
  promotion: Promotion;
  prof: Pick<Compte, 'id' | 'nom' | 'prenom'>;
  salle: Salle | null;
  emargementOuvertLe: string | null;
  emargementFermeLe: string | null;
}

/** Une ligne de la feuille d'émargement d'un cours (vue prof). */
export interface LigneEmargement {
  id: number;
  etudiant: Pick<Compte, 'id' | 'nom' | 'prenom'>;
  statut: StatutEmargement;
  methode: MethodeEmargement | null;
  /** Preuve de présence : moment du scan du QR code. */
  scanneLe: string | null;
  /** Acte de signature. */
  signeLe: string | null;
}

/** Historique d'un étudiant : ses émargements, avec le cours associé. */
export interface EmargementEtudiant {
  id: number;
  cours: Pick<Cours, 'id' | 'intitule' | 'debut' | 'fin'>;
  statut: StatutEmargement;
  signeLe: string | null;
}

// ---- Requêtes / réponses ----

export interface LoginRequest {
  mail: string;
  motDePasse: string;
}

export interface LoginResponse {
  token: string;
  compte: Compte;
}

export interface CreerCoursRequest {
  intitule: string;
  debut: string;
  fin: string;
  promotionId: number;
  salleId: number | null;
}

/** Jeton tournant affiché dans le QR code (vue prof). */
export interface QrToken {
  token: string;
  expireLe: string;
}

/** Réponse au scan : une intention de signature valable quelques minutes. */
export interface ScanResponse {
  intentionId: string;
  cours: Pick<Cours, 'id' | 'intitule' | 'debut' | 'fin'>;
  expireLe: string;
}

export interface SignatureRequest {
  intentionId: string;
  /** Tracé de la signature (SVG). */
  signature: string;
}

/** Corps d'erreur renvoyé par l'API (format RFC 9457 « problem details », natif dans Spring). */
export interface ProblemDetail {
  status: number;
  title: string;
  detail?: string;
}
