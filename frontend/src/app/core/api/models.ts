/**
 * Contrat d'API entre le front Angular et le back Spring.
 *
 * Ces types sont la référence partagée : les mocks MSW (src/mocks) les respectent,
 * et le back doit renvoyer exactement ces formes. Toute évolution de l'API passe
 * d'abord par ce fichier (et sa revue en PR), puis par les handlers de mock.
 *
 * Les dates sont des chaînes ISO 8601 avec fuseau (ex. "2026-12-15T09:00:00+01:00").
 * Correspondance avec les tables : docs/schema.md. Routes : docs/api.md.
 */

export type Role = 'ETUDIANT' | 'PROF' | 'ADMIN';

/**
 * Présence d'un élève à un cours. Non stockée : PRESENT si une heure de présence
 * est enregistrée (pointage du formateur ou scan du QR code), sinon ABSENT.
 */
export type StatutEmargement = 'ABSENT' | 'PRESENT';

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
  numero: number;
}

/**
 * Un cours et l'état de sa feuille d'émargement, qui avance dans cet ordre :
 * ouverte (le formateur pointe) → demande de signature envoyée → validée (figée).
 */
export interface Cours {
  id: number;
  intitule: string;
  /** Début et fin, toujours le même jour (stockés en jour + heures de Paris). */
  debut: string;
  fin: string;
  promotion: Promotion;
  prof: Pick<Compte, 'id' | 'nom' | 'prenom'>;
  salle: Salle;
  /** true tant que la feuille est ouverte (pointage, scan, signature) : emargement.validite. */
  emargementOuvert: boolean;
  /** Première ouverture de la feuille ; null si elle n'a jamais été ouverte. */
  emargementOuvertLe: string | null;
  /** Envoi de la demande de signature aux élèves notés présents ; null si pas encore envoyée. */
  signatureDemandeeLe: string | null;
  /** Validation de la feuille par le formateur : elle ne change plus ensuite. */
  feuilleValideeLe: string | null;
}

/** Une ligne de la feuille d'émargement d'un cours (vue formateur). */
export interface LigneEmargement {
  id: number;
  etudiant: Pick<Compte, 'id' | 'nom' | 'prenom'>;
  statut: StatutEmargement;
  /** Heure de présence : pointage du formateur ou scan du QR code. */
  scanneLe: string | null;
  /** Acte de signature. */
  signeLe: string | null;
  /** Tracé de la signature (voir TraceSignature) ; null tant que l'élève n'a pas signé. */
  signature: TraceSignature | null;
}

/** Historique d'un étudiant : ses émargements, avec le cours associé. */
export interface EmargementEtudiant {
  id: number;
  cours: Pick<Cours, 'id' | 'intitule' | 'debut' | 'fin'>;
  statut: StatutEmargement;
  signeLe: string | null;
}

/** Signature attendue d'un élève : il a été noté présent et le formateur a envoyé la demande. */
export interface DemandeSignature {
  cours: Pick<Cours, 'id' | 'intitule' | 'debut' | 'fin'>;
  demandeeLe: string;
}

/**
 * Tracé d'une signature : uniquement l'attribut `d` d'un chemin SVG, dans un repère de 600 × 200.
 * Il commence par un point « M x y », suivi de points « M x y » (nouveau trait) ou « L x y »
 * (trait continu), séparés par une espace ; x et y sont des nombres positifs, au dixième près.
 * Exemple : "M10 20 L15 22.5 L30 25 M40 20 L45 30".
 *
 * Jamais de balisage SVG complet : il pourrait contenir du script. Le back refuse en 400
 * tout tracé qui ne suit pas cette grammaire (FORMAT_TRACE_SIGNATURE, à vérifier sur toute
 * la chaîne : matches() en Java, pas find()) ou de plus de TAILLE_MAX_SIGNATURE caractères
 * (longueur vérifiée avant l'expression régulière).
 */
export type TraceSignature = string;

export const FORMAT_TRACE_SIGNATURE = /^M\d+(\.\d)? \d+(\.\d)?( [ML]\d+(\.\d)? \d+(\.\d)?)*$/;
export const TAILLE_MAX_SIGNATURE = 20_000;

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
  /** Début et fin doivent tomber le même jour à l'heure de Paris. */
  debut: string;
  fin: string;
  promotionId: number;
  salleId: number;
}

/** Pointage par le formateur. */
export interface PointageRequest {
  statut: StatutEmargement;
}

/** Signature depuis l'application, après la demande du formateur. */
export interface SignerRequest {
  signature: TraceSignature;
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

/** Signature après un scan de QR code. */
export interface SignatureRequest {
  intentionId: string;
  signature: TraceSignature;
}

/** Corps d'erreur renvoyé par l'API (format RFC 9457 « problem details », natif dans Spring). */
export interface ProblemDetail {
  status: number;
  title: string;
  detail?: string;
}
