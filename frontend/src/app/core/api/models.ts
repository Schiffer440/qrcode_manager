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
 * est enregistrée (pointage du formateur), sinon ABSENT.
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
  /** Nom affiché du cours (colonne cours.nom_cours, migration V3), LIMITES_SAISIE.tailleMaxNomCours au plus. */
  nomCours: string;
  /** Début et fin, toujours le même jour (stockés en jour + heures de Paris). */
  debut: string;
  fin: string;
  promotion: Promotion;
  prof: Pick<Compte, 'id' | 'nom' | 'prenom'>;
  salle: Salle;
  /** true tant que la feuille est ouverte (pointage, signature) : emargement.validite. */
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
  /** Heure de présence, notée par le pointage du formateur. */
  scanneLe: string | null;
  /** Acte de signature. */
  signeLe: string | null;
  /** Tracé de la signature (voir TraceSignature) ; null tant que l'élève n'a pas signé. */
  signature: TraceSignature | null;
}

/** Historique d'un étudiant : ses émargements, avec le cours associé. */
export interface EmargementEtudiant {
  id: number;
  cours: Pick<Cours, 'id' | 'nomCours' | 'debut' | 'fin'>;
  statut: StatutEmargement;
  signeLe: string | null;
}

/** Signature attendue d'un élève : il a été noté présent et le formateur a envoyé la demande. */
export interface DemandeSignature {
  cours: Pick<Cours, 'id' | 'nomCours' | 'debut' | 'fin'>;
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

/**
 * Création ou modification d'un cours, par l'administration seulement (ADR 0013).
 * Refusée (409) si la salle, le formateur ou la promo ont déjà un cours qui chevauche ce créneau ;
 * la modification et la suppression sont refusées (409) dès que la feuille a été ouverte.
 */
export interface CreerCoursRequest {
  nomCours: string;
  /** Début et fin doivent tomber le même jour à l'heure de Paris ; secondes ignorées. */
  debut: string;
  fin: string;
  promotionId: number;
  salleId: number;
  /** Id du compte du formateur (comme `Prof.id` et `Cours.prof.id`). */
  profId: number;
}

export type ModifierCoursRequest = CreerCoursRequest;

/** Pointage par le formateur. */
export interface PointageRequest {
  statut: StatutEmargement;
}

/** Signature depuis l'application, après la demande du formateur. */
export interface SignerRequest {
  signature: TraceSignature;
}

// ---- QR code de la fenêtre de signature (ADR 0016) ----
// Invitation à signer sur son téléphone plutôt qu'à la souris : ce n'est pas une preuve de présence
// (notée par le formateur, ADR 0009). La signature passe toujours par POST /cours/{id}/signature.

/** Jeton à afficher dans le QR code ; il change toutes les 10 s (GET /cours/{id}/qr-signature). */
export interface QrSignature {
  jeton: string;
  /** Fin de la fenêtre d'affichage ; le jeton reste accepté pendant la fenêtre suivante. */
  expireLe: string;
}

/** Scan du QR code par le téléphone, connecté ou non (POST /qr-signature/scan). */
export interface ScanQrRequest {
  jeton: string;
}

/** Laissez-passer de 5 min remis au téléphone, le temps de se connecter. */
export interface ScanQrResponse {
  coursId: number;
  passe: string;
  expireLe: string;
}

/** Vérification du laissez-passer, une fois l'élève connecté (POST /cours/{id}/qr-signature/verification). */
export interface VerificationPasseRequest {
  passe: string;
}

// ---- Administration (ADR 0012) : réservée au rôle ADMIN, sauf la lecture des promos et des salles ----

/**
 * Limites des champs saisis dans l'administration, vérifiées par le back (400 au-delà).
 * Mêmes valeurs que backend/.../dto/LimitesSaisie.java : les modifier des deux côtés à la fois.
 */
export const LIMITES_SAISIE = {
  /** Nom ou prénom d'une personne. */
  tailleMaxNom: 100,
  tailleMaxMail: 254,
  tailleMinMotDePasse: 8,
  tailleMaxMotDePasse: 100,
  /**
   * BCrypt n'utilise que 72 octets : au-delà, le back refuse (400 « Le mot de passe est trop long. »,
   * sans `champs`). En UTF-8, une lettre accentuée compte deux octets.
   */
  tailleMaxMotDePasseOctets: 72,
  tailleMaxNomPromotion: 100,
  numeroSalleMax: 99_999,
  /** Nom d'un cours (colonne cours.nom_cours). */
  tailleMaxNomCours: 200,
  /** Fichier d'import CSV ; au-delà, le back répond 413. */
  tailleMaxFichierImportOctets: 256 * 1024,
} as const;

/** Élèves par fichier d'import CSV ; au-delà, le fichier entier est refusé. */
export const IMPORT_MAX_ELEVES = 100;

/** Promo telle que l'affichent les listes : avec sa salle attitrée et son effectif. */
export interface PromotionDetaillee extends Promotion {
  /** Salle proposée par défaut à la création d'un cours de la promo ; null si aucune. */
  salle: Salle | null;
  /** Élèves actuellement inscrits dans la promo. */
  nombreEleves: number;
}

/** Formateur. Son id est celui de son compte, comme `Cours.prof.id`. */
export type Prof = Pick<Compte, 'id' | 'nom' | 'prenom' | 'mail'>;

/** Élève, toujours inscrit dans une promo. Son id est celui de son compte, comme `LigneEmargement.etudiant.id`. */
export interface Eleve extends Pick<Compte, 'id' | 'nom' | 'prenom' | 'mail'> {
  promotion: Promotion;
}

/** Élève d'une promo vu par un formateur (espace formateur) : sans son mail. */
export type ElevePromo = Pick<Compte, 'id' | 'nom' | 'prenom'>;

/** Création ou modification d'une promo. */
export interface PromotionRequest {
  nom: string;
  /** Salle attitrée, ou null pour aucune. */
  salleId: number | null;
}

/** Création ou modification d'une salle. */
export interface SalleRequest {
  numero: number;
}

/**
 * Création d'un formateur : son compte et sa fiche, en une fois. Le mot de passe provisoire est
 * choisi par l'administration, qui le lui transmet ; le back le hache (BCrypt) et ne le renvoie jamais.
 */
export interface CreerProfRequest {
  nom: string;
  prenom: string;
  /** Unique sans tenir compte de la casse ; enregistré en minuscules. */
  mail: string;
  motDePasse: string;
}

export interface ModifierProfRequest {
  nom: string;
  prenom: string;
  mail: string;
  /** Nouveau mot de passe provisoire, ou null pour garder l'actuel. */
  motDePasse: string | null;
}

export interface CreerEleveRequest extends CreerProfRequest {
  promotionId: number;
}

/** Changer de promo ne modifie pas les feuilles d'émargement déjà ouvertes (liste figée, ADR 0007). */
export interface ModifierEleveRequest extends ModifierProfRequest {
  promotionId: number;
}

/**
 * Élève créé par import CSV. Le mot de passe provisoire, généré par le serveur, n'est renvoyé
 * qu'ici, une seule fois (il n'est stocké que haché) : l'administration le transmet à l'élève.
 */
export interface EleveImporte extends Eleve {
  motDePasseProvisoire: string;
}

/** Ligne à corriger dans un fichier d'import refusé ; `ligne` est le numéro dans le fichier (en-tête = 1). */
export interface ErreurLigneImport {
  ligne: number;
  message: string;
}

/** Corps d'erreur renvoyé par l'API (format RFC 9457 « problem details », natif dans Spring). */
export interface ProblemDetail {
  status: number;
  title: string;
  detail?: string;
  /** 400 de validation d'un formulaire : un message par champ invalide (clé = nom du champ de la requête). */
  champs?: Record<string, string>;
  /** 400 d'un import CSV refusé : toutes les lignes à corriger. Aucun élève n'a été créé. */
  lignes?: ErreurLigneImport[];
}
