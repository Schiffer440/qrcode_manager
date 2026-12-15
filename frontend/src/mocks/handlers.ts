import { delay, http, HttpResponse, type PathParams } from 'msw';
import {
  FORMAT_TRACE_SIGNATURE,
  TAILLE_MAX_SIGNATURE,
  type Compte,
  type Cours,
  type CreerCoursRequest,
  type DemandeSignature,
  type EmargementEtudiant,
  type LigneEmargement,
  type LoginRequest,
  type LoginResponse,
  type PointageRequest,
  type ProblemDetail,
  type QrToken,
  type Role,
  type ScanResponse,
  type SignatureRequest,
  type SignerRequest,
  type StatutEmargement,
} from '../app/core/api/models';
import {
  chargerDb,
  db,
  FEUILLE_VIERGE,
  INTENTION_DUREE_MS,
  type Intention,
  MOT_DE_PASSE_DEMO,
  prochainId,
  QR_FENETRE_MS,
  sauvegarderDb,
} from './data';

/**
 * Faux back-end : reproduit le comportement attendu de l'API Spring
 * (authentification, rôles, règles métier) pour développer et tester le front
 * sans le back. Le contrat est défini dans src/app/core/api/models.ts, les routes dans docs/api.md.
 */

const API = '/api';

const STATUTS: readonly StatutEmargement[] = ['ABSENT', 'PRESENT'];

// ---------------------------------------------------------------------------
// Utilitaires
// ---------------------------------------------------------------------------

interface Requete {
  request: Request;
  params: PathParams;
}

/**
 * Enveloppe commune à toutes les routes : délai réseau réaliste, relecture de la base
 * (un autre onglet a pu la modifier) et, pour les écritures, sauvegarde.
 * Les lectures ne sauvegardent jamais : le formateur interroge la feuille toutes les 3 s,
 * et ne doit pas écraser une signature enregistrée entre-temps par l'onglet de l'élève.
 */
function route(resolveur: (requete: Requete) => Promise<Response> | Response) {
  return async (requete: Requete): Promise<Response> => {
    await delay();
    chargerDb();
    const reponse = await resolveur(requete);
    if (requete.request.method !== 'GET') {
      sauvegarderDb();
    }
    return reponse;
  };
}

function probleme(status: number, title: string, detail?: string) {
  const corps: ProblemDetail = { status, title, detail };
  return HttpResponse.json(corps, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

/** Jeton de mock : « mock-token-<idCompte> ». Le vrai back renverra un JWT. */
export function tokenPour(compte: Compte): string {
  return `mock-token-${compte.id}`;
}

function compteCourant(request: Request): Compte | undefined {
  const match = request.headers.get('Authorization')?.match(/^Bearer mock-token-(\d+)$/);
  return match ? db.comptes.find((c) => c.id === Number(match[1])) : undefined;
}

/** Renvoie le compte connecté, ou une réponse 401/403 à retourner telle quelle. */
function exiger(request: Request, ...roles: Role[]): Compte | Response {
  const compte = compteCourant(request);
  if (!compte) {
    return probleme(401, 'Non authentifié');
  }
  if (roles.length > 0 && !roles.includes(compte.role)) {
    return probleme(403, 'Accès refusé', `Rôle requis : ${roles.join(' ou ')}`);
  }
  return compte;
}

/** Date (YYYY-MM-DD) d'une date ISO à l'heure de Paris, comme la colonne cours.jour. */
function jourParis(iso: string): string {
  return new Date(iso).toLocaleDateString('fr-CA', { timeZone: 'Europe/Paris' });
}

function fenetreQr(maintenant = Date.now()): number {
  return Math.floor(maintenant / QR_FENETRE_MS);
}

function resumeCours(cours: Cours): DemandeSignature['cours'] {
  return { id: cours.id, intitule: cours.intitule, debut: cours.debut, fin: cours.fin };
}

/** Cours appartenant au prof connecté, ou réponse 404/403. */
function coursDuProf(prof: Compte, id: unknown): Cours | Response {
  const cours = db.cours.find((c) => c.id === Number(id));
  if (!cours) {
    return probleme(404, 'Cours introuvable');
  }
  if (cours.prof.id !== prof.id) {
    return probleme(403, 'Accès refusé', "Ce cours n'est pas le vôtre");
  }
  return cours;
}

function etudiantsDeLaPromo(promotionId: number): Compte[] {
  return db.comptes
    .filter((c) => c.role === 'ETUDIANT' && c.promotion?.id === promotionId)
    .sort((a, b) => a.nom.localeCompare(b.nom, 'fr') || a.prenom.localeCompare(b.prenom, 'fr'));
}

function lignesDe(cours: Cours): LigneEmargement[] {
  return db.emargements[cours.id] ?? [];
}

/** Une feuille accepte pointage, scan et signature : ouverte et pas encore validée. */
function feuilleModifiable(cours: Cours): boolean {
  return cours.emargementOuvert && !cours.feuilleValideeLe;
}

/** Message d'erreur si le tracé n'est pas un attribut `d` acceptable, sinon null. */
function erreurTrace(trace: unknown): string | null {
  if (typeof trace !== 'string' || !trace.trim()) return 'La signature est vide';
  if (trace.length > TAILLE_MAX_SIGNATURE) return 'La signature est trop longue';
  if (!FORMAT_TRACE_SIGNATURE.test(trace)) return 'Format de signature invalide';
  return null;
}

/** Longueur maximale d'un intitulé de cours. */
const TAILLE_MAX_INTITULE = 200;

/**
 * Supprime les intentions de signature (parcours QR) qui correspondent au filtre.
 * Une intention doit mourir avec la possibilité de signer : sinon, encore valable 5 min,
 * elle permettrait de signer sur une feuille fermée ou validée, ou d'écraser une signature.
 */
function supprimerIntentions(filtre: (intention: Intention) => boolean): void {
  for (const [id, intention] of Object.entries(db.intentions)) {
    if (filtre(intention)) delete db.intentions[id];
  }
}

/** Enregistre la signature, puis invalide toutes les intentions de cet élève pour ce cours. */
function signer(coursId: number, ligne: LigneEmargement, trace: string): void {
  ligne.signeLe = new Date().toISOString();
  ligne.signature = trace;
  supprimerIntentions((i) => i.coursId === coursId && i.etudiantId === ligne.etudiant.id);
}

/** Vrai si la valeur est une date ISO lisible. */
function dateValide(valeur: unknown): valeur is string {
  return typeof valeur === 'string' && !Number.isNaN(Date.parse(valeur));
}

// ---------------------------------------------------------------------------
// Handlers
// ---------------------------------------------------------------------------

export const handlers = [
  // ---- Authentification ----
  http.post(
    `${API}/auth/login`,
    route(async ({ request }) => {
      const { mail, motDePasse } = (await request.json()) as LoginRequest;
      const compte = db.comptes.find((c) => c.mail.toLowerCase() === mail?.toLowerCase());
      if (!compte || motDePasse !== MOT_DE_PASSE_DEMO) {
        return probleme(401, 'Identifiants invalides');
      }
      return HttpResponse.json<LoginResponse>({ token: tokenPour(compte), compte });
    }),
  ),

  http.get(
    `${API}/auth/me`,
    route(({ request }) => {
      const compte = exiger(request);
      return compte instanceof Response ? compte : HttpResponse.json<Compte>(compte);
    }),
  ),

  // ---- Cours ----
  /** Cours du prof connecté, ou de la promo de l'étudiant connecté. Filtre optionnel ?date=YYYY-MM-DD (jour à Paris, comme cours.jour). */
  http.get(
    `${API}/cours`,
    route(({ request }) => {
      const compte = exiger(request, 'PROF', 'ETUDIANT');
      if (compte instanceof Response) return compte;

      const date = new URL(request.url).searchParams.get('date');
      const cours = db.cours
        .filter((c) =>
          compte.role === 'PROF'
            ? c.prof.id === compte.id
            : c.promotion.id === compte.promotion?.id,
        )
        .filter((c) => !date || jourParis(c.debut) === date)
        .sort((a, b) => a.debut.localeCompare(b.debut));
      return HttpResponse.json<Cours[]>(cours);
    }),
  ),

  http.get(
    `${API}/cours/:id`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      return cours instanceof Response ? cours : HttpResponse.json<Cours>(cours);
    }),
  ),

  http.post(
    `${API}/cours`,
    route(async ({ request }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;

      const corps = (await request.json()) as Partial<CreerCoursRequest>;
      if (typeof corps.intitule !== 'string' || !corps.intitule.trim()) {
        return probleme(400, 'Requête invalide', "L'intitulé est obligatoire");
      }
      if (corps.intitule.trim().length > TAILLE_MAX_INTITULE) {
        return probleme(
          400,
          'Requête invalide',
          `L'intitulé dépasse ${TAILLE_MAX_INTITULE} caractères`,
        );
      }
      // Sans ce contrôle, des dates illisibles passaient les comparaisons (NaN) et le cours,
      // créé quand même, faisait planter l'affichage des heures sur les pages de la promo.
      if (!dateValide(corps.debut) || !dateValide(corps.fin)) {
        return probleme(
          400,
          'Requête invalide',
          'Dates de début et de fin attendues au format ISO 8601',
        );
      }
      if (new Date(corps.fin) <= new Date(corps.debut)) {
        return probleme(400, 'Requête invalide', 'La fin doit être après le début');
      }
      if (jourParis(corps.debut) !== jourParis(corps.fin)) {
        return probleme(400, 'Requête invalide', 'Le cours doit commencer et finir le même jour');
      }
      const promotion = db.promotions.find((p) => p.id === corps.promotionId);
      if (!promotion) {
        return probleme(400, 'Requête invalide', 'Promotion inconnue');
      }
      const salle = db.salles.find((s) => s.id === corps.salleId);
      if (!salle) {
        return probleme(400, 'Requête invalide', 'Salle inconnue');
      }
      const cours: Cours = {
        id: prochainId(),
        intitule: corps.intitule.trim(),
        debut: corps.debut,
        fin: corps.fin,
        promotion,
        prof: { id: prof.id, nom: prof.nom, prenom: prof.prenom },
        salle,
        ...FEUILLE_VIERGE,
      };
      db.cours.push(cours);
      return HttpResponse.json<Cours>(cours, { status: 201 });
    }),
  ),

  // ---- Feuille d'émargement : côté formateur ----
  /** Ouvre (ou rouvre) la feuille : à la première ouverture, une ligne ABSENT par étudiant attendu (liste figée). */
  http.post(
    `${API}/cours/:id/ouverture`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      if (cours instanceof Response) return cours;
      if (cours.feuilleValideeLe) {
        return probleme(409, 'Feuille validée', 'Une feuille validée ne peut plus être rouverte');
      }

      db.emargements[cours.id] ??= etudiantsDeLaPromo(cours.promotion.id).map((e) => ({
        id: prochainId(),
        etudiant: { id: e.id, nom: e.nom, prenom: e.prenom },
        statut: 'ABSENT',
        scanneLe: null,
        signeLe: null,
        signature: null,
      }));
      cours.emargementOuvertLe ??= new Date().toISOString();
      cours.emargementOuvert = true;
      return HttpResponse.json<Cours>(cours);
    }),
  ),

  http.post(
    `${API}/cours/:id/fermeture`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      if (cours instanceof Response) return cours;
      if (!cours.emargementOuvertLe || cours.feuilleValideeLe) {
        return probleme(409, cours.feuilleValideeLe ? 'Feuille validée' : 'Feuille jamais ouverte');
      }
      cours.emargementOuvert = false;
      supprimerIntentions((i) => i.coursId === cours.id);
      return HttpResponse.json<Cours>(cours);
    }),
  ),

  /** Les élèves notés présents peuvent signer depuis l'application (ADR 0009). */
  http.post(
    `${API}/cours/:id/demande-signature`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      if (cours instanceof Response) return cours;
      if (!feuilleModifiable(cours)) {
        return probleme(
          409,
          'Feuille fermée',
          "Ouvrez la feuille d'émargement avant de demander les signatures",
        );
      }
      if (!lignesDe(cours).some((l) => l.statut === 'PRESENT')) {
        return probleme(409, 'Aucun élève présent', 'Notez au moins un élève présent');
      }
      cours.signatureDemandeeLe ??= new Date().toISOString();
      return HttpResponse.json<Cours>(cours);
    }),
  ),

  /** Valide la feuille : les présents qui n'ont pas signé passent absents, puis plus rien ne change. */
  http.post(
    `${API}/cours/:id/validation`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      if (cours instanceof Response) return cours;
      if (!cours.emargementOuvertLe || cours.feuilleValideeLe) {
        return probleme(
          409,
          cours.feuilleValideeLe ? 'Feuille déjà validée' : 'Feuille jamais ouverte',
        );
      }
      // Valider sans avoir demandé les signatures ferait passer absents tous les présents, sans retour.
      // Sans aucun présent (personne n'est venu), il n'y a rien à perdre : la validation reste possible.
      if (!cours.signatureDemandeeLe && lignesDe(cours).some((l) => l.statut === 'PRESENT')) {
        return probleme(
          409,
          'Signatures non demandées',
          'Demandez la signature aux présents avant de valider la feuille',
        );
      }

      for (const ligne of lignesDe(cours)) {
        if (ligne.statut === 'PRESENT' && !ligne.signeLe) {
          ligne.statut = 'ABSENT';
          ligne.scanneLe = null;
        }
      }
      cours.feuilleValideeLe = new Date().toISOString();
      cours.emargementOuvert = false;
      supprimerIntentions((i) => i.coursId === cours.id);
      return HttpResponse.json<Cours>(cours);
    }),
  ),

  /**
   * Jeton tournant à afficher dans le QR code, valable une fenêtre de QR_FENETRE_MS.
   *
   * ⚠ MOCK UNIQUEMENT : le format « qr-<idCours>-<fenêtre> » est prévisible, donc
   * falsifiable par n'importe qui. Le vrai back doit signer le jeton côté serveur
   * (HMAC-SHA256 avec un secret jamais exposé au front, sur idCours + fenêtre) et
   * vérifier la signature au scan. Ne pas reprendre ce format dans Spring.
   */
  http.get(
    `${API}/cours/:id/qr-token`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      if (cours instanceof Response) return cours;
      if (!feuilleModifiable(cours)) {
        return probleme(409, 'Feuille fermée');
      }

      const fenetre = fenetreQr();
      return HttpResponse.json<QrToken>({
        token: `qr-${cours.id}-${fenetre}`,
        expireLe: new Date((fenetre + 1) * QR_FENETRE_MS).toISOString(),
      });
    }),
  ),

  http.get(
    `${API}/cours/:id/emargements`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const cours = coursDuProf(prof, params['id']);
      if (cours instanceof Response) return cours;

      return HttpResponse.json<LigneEmargement[]>(lignesDe(cours));
    }),
  ),

  /**
   * Pointage par le formateur : PRESENT renseigne l'heure de présence (si absente), ABSENT l'efface.
   * Une ligne signée ne peut pas repasser absente : sans journal, la preuve serait perdue.
   */
  http.patch(
    `${API}/emargements/:id`,
    route(async ({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;

      const { statut } = (await request.json()) as PointageRequest;
      if (!STATUTS.includes(statut)) {
        return probleme(400, 'Requête invalide', `Statut attendu : ${STATUTS.join(', ')}`);
      }
      for (const [coursId, lignes] of Object.entries(db.emargements)) {
        const ligne = lignes.find((l) => l.id === Number(params['id']));
        if (!ligne) continue;

        const cours = coursDuProf(prof, coursId);
        if (cours instanceof Response) return cours;
        if (!feuilleModifiable(cours)) {
          return probleme(409, cours.feuilleValideeLe ? 'Feuille validée' : 'Feuille fermée');
        }
        if (statut === 'ABSENT') {
          if (ligne.signeLe) {
            return probleme(409, 'Présence signée', 'Une présence signée ne peut pas être annulée');
          }
          ligne.scanneLe = null;
        } else {
          ligne.scanneLe ??= new Date().toISOString();
        }
        ligne.statut = statut;
        return HttpResponse.json<LigneEmargement>(ligne);
      }
      return probleme(404, 'Émargement introuvable');
    }),
  ),

  // ---- Feuille d'émargement : côté étudiant ----
  /** Signatures attendues : noté présent, demande envoyée, pas encore signé, feuille non validée. */
  http.get(
    `${API}/me/demandes-signature`,
    route(({ request }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;

      const demandes: DemandeSignature[] = db.cours
        .filter((c) => c.signatureDemandeeLe && feuilleModifiable(c))
        .filter((c) =>
          lignesDe(c).some(
            (l) => l.etudiant.id === etudiant.id && l.statut === 'PRESENT' && !l.signeLe,
          ),
        )
        .map((c) => ({ cours: resumeCours(c), demandeeLe: c.signatureDemandeeLe! }));
      return HttpResponse.json<DemandeSignature[]>(demandes);
    }),
  ),

  /** Signature depuis l'application, possible seulement si le formateur a noté l'élève présent. */
  http.post(
    `${API}/cours/:id/signature`,
    route(async ({ request, params }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;

      const { signature } = (await request.json()) as SignerRequest;
      const erreur = erreurTrace(signature);
      if (erreur) {
        return probleme(400, 'Requête invalide', erreur);
      }
      const cours = db.cours.find((c) => c.id === Number(params['id']));
      const ligne = cours && lignesDe(cours).find((l) => l.etudiant.id === etudiant.id);
      if (!cours || !ligne) {
        return probleme(403, 'Accès refusé', "Vous n'êtes pas inscrit à ce cours");
      }
      if (!cours.signatureDemandeeLe || !feuilleModifiable(cours)) {
        return probleme(
          409,
          'Signature impossible',
          "Le formateur n'attend pas de signature pour ce cours",
        );
      }
      if (ligne.statut !== 'PRESENT') {
        return probleme(403, 'Accès refusé', 'Le formateur ne vous a pas noté présent à ce cours');
      }
      if (ligne.signeLe) {
        return probleme(409, 'Déjà signé', 'Votre signature est déjà enregistrée');
      }
      signer(cours.id, ligne, signature);
      return HttpResponse.json<LigneEmargement>(ligne);
    }),
  ),

  /**
   * Scan du QR code : valide le jeton (fenêtre courante ou précédente) et ouvre
   * une intention de signature de INTENTION_DUREE_MS, pour laisser le temps
   * de se connecter puis de signer.
   */
  http.post(
    `${API}/emargements/scan`,
    route(async ({ request }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;

      const { token } = (await request.json()) as { token?: unknown };
      if (typeof token !== 'string') {
        return probleme(400, 'Requête invalide', 'Jeton de QR code attendu');
      }
      const match = token.match(/^qr-(\d+)-(\d+)$/);
      const fenetre = fenetreQr();
      if (!match || ![fenetre, fenetre - 1].includes(Number(match[2]))) {
        return probleme(410, 'QR code expiré', 'Scannez à nouveau le QR code affiché en salle');
      }

      const cours = db.cours.find((c) => c.id === Number(match[1]));
      if (!cours || !feuilleModifiable(cours)) {
        return probleme(409, 'Feuille fermée');
      }
      const ligne = lignesDe(cours).find((l) => l.etudiant.id === etudiant.id);
      if (!ligne) {
        return probleme(403, 'Accès refusé', "Vous n'êtes pas inscrit à ce cours");
      }
      if (ligne.signeLe) {
        return probleme(409, 'Déjà signé', 'Votre présence est déjà enregistrée');
      }

      const maintenant = Date.now();
      // Seul le premier scan compte comme heure de présence.
      ligne.scanneLe ??= new Date(maintenant).toISOString();
      ligne.statut = 'PRESENT';

      const intentionId = crypto.randomUUID();
      const expireLe = maintenant + INTENTION_DUREE_MS;
      db.intentions[intentionId] = { coursId: cours.id, etudiantId: etudiant.id, expireLe };

      return HttpResponse.json<ScanResponse>({
        intentionId,
        cours: resumeCours(cours),
        expireLe: new Date(expireLe).toISOString(),
      });
    }),
  ),

  http.post(
    `${API}/emargements/signature`,
    route(async ({ request }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;

      const { intentionId, signature } = (await request.json()) as SignatureRequest;
      const intention = db.intentions[intentionId];
      if (!intention || intention.etudiantId !== etudiant.id || intention.expireLe < Date.now()) {
        return probleme(410, 'Délai de signature dépassé', 'Scannez à nouveau le QR code');
      }
      const erreur = erreurTrace(signature);
      if (erreur) {
        return probleme(400, 'Requête invalide', erreur);
      }

      const cours = db.cours.find((c) => c.id === intention.coursId);
      const ligne = cours && lignesDe(cours).find((l) => l.etudiant.id === etudiant.id);
      if (!cours || !ligne) {
        return probleme(404, 'Émargement introuvable');
      }
      // Défense en profondeur : les intentions sont déjà supprimées à la fermeture, à la validation
      // et à la signature, mais une feuille figée ou une signature existante ne doit jamais être modifiée.
      if (!feuilleModifiable(cours)) {
        return probleme(409, cours.feuilleValideeLe ? 'Feuille validée' : 'Feuille fermée');
      }
      if (ligne.signeLe) {
        return probleme(409, 'Déjà signé', 'Votre signature est déjà enregistrée');
      }
      if (!ligne.scanneLe) {
        // Le prof a repassé l'élève en absent entre le scan et la signature.
        return probleme(409, 'Présence annulée', 'Scannez à nouveau le QR code');
      }
      signer(cours.id, ligne, signature);
      return HttpResponse.json<LigneEmargement>(ligne);
    }),
  ),

  /** Historique des émargements de l'étudiant connecté. */
  http.get(
    `${API}/me/emargements`,
    route(({ request }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;

      const historique: EmargementEtudiant[] = [];
      for (const cours of db.cours) {
        const ligne = lignesDe(cours).find((l) => l.etudiant.id === etudiant.id);
        if (ligne) {
          historique.push({
            id: ligne.id,
            cours: resumeCours(cours),
            statut: ligne.statut,
            signeLe: ligne.signeLe,
          });
        }
      }
      return HttpResponse.json<EmargementEtudiant[]>(historique);
    }),
  ),
];
