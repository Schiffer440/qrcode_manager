import { http, HttpResponse } from 'msw';
import {
  FORMAT_TRACE_SIGNATURE,
  TAILLE_MAX_SIGNATURE,
  type Compte,
  type Cours,
  type DemandeSignature,
  type EmargementEtudiant,
  type LigneEmargement,
  type LoginRequest,
  type LoginResponse,
  type PointageRequest,
  type QrSignature,
  type ScanQrRequest,
  type ScanQrResponse,
  type SignerRequest,
  type StatutEmargement,
  type VerificationPasseRequest,
} from '../app/core/api/models';
import { db, MOT_DE_PASSE_DEMO, PASSE_DUREE_MS, prochainId, QR_FENETRE_MS } from './data';
import { handlersAdministration } from './handlers-administration';
import { handlersFormateur } from './handlers-formateur';
import { handlersPlanification } from './handlers-planification';
import { API, exiger, probleme, route, tokenPour } from './outils-http';

/** Réexporté pour les tests, qui fabriquent le jeton d'un compte de démo. */
export { tokenPour };

/**
 * Faux back-end : reproduit le comportement attendu de l'API Spring
 * (authentification, rôles, règles métier) pour développer et tester le front
 * sans le back. Le contrat est défini dans src/app/core/api/models.ts, les routes dans docs/api.md.
 */

const STATUTS: readonly StatutEmargement[] = ['ABSENT', 'PRESENT'];

// ---------------------------------------------------------------------------
// Utilitaires
// ---------------------------------------------------------------------------

/** Date (YYYY-MM-DD) d'une date ISO à l'heure de Paris, comme la colonne cours.jour. */
function jourParis(iso: string): string {
  return new Date(iso).toLocaleDateString('fr-CA', { timeZone: 'Europe/Paris' });
}

function fenetreQr(maintenant = Date.now()): number {
  return Math.floor(maintenant / QR_FENETRE_MS);
}

function aucuneSignatureAttendue(): Response {
  return probleme(
    409,
    'Signature impossible',
    "Aucune signature n'est attendue de vous pour ce cours.",
  );
}

function resumeCours(cours: Cours): DemandeSignature['cours'] {
  return { id: cours.id, nomCours: cours.nomCours, debut: cours.debut, fin: cours.fin };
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

/** Une feuille accepte pointage et signature : ouverte et pas encore validée. */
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

/** Enregistre la signature de l'élève. */
function signer(ligne: LigneEmargement, trace: string): void {
  ligne.signeLe = new Date().toISOString();
  ligne.signature = trace;
}

/** Signature attendue de l'élève : noté présent, demande envoyée, pas encore signé, feuille non validée. */
function demandeDe(cours: Cours, etudiant: Compte): DemandeSignature | null {
  const attendue =
    cours.signatureDemandeeLe &&
    feuilleModifiable(cours) &&
    lignesDe(cours).some(
      (l) => l.etudiant.id === etudiant.id && l.statut === 'PRESENT' && !l.signeLe,
    );
  return attendue ? { cours: resumeCours(cours), demandeeLe: cours.signatureDemandeeLe! } : null;
}

// ---------------------------------------------------------------------------
// Handlers
// ---------------------------------------------------------------------------

export const handlers = [
  ...handlersAdministration,
  ...handlersFormateur,
  ...handlersPlanification,

  // ---- Authentification ----
  http.post(
    `${API}/auth/login`,
    route(async ({ request }) => {
      const { mail, motDePasse } = (await request.json()) as LoginRequest;
      const compte = db.comptes.find((c) => c.mail.toLowerCase() === mail?.toLowerCase());
      if (!compte || motDePasse !== (db.motsDePasse[compte.id] ?? MOT_DE_PASSE_DEMO)) {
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
  /**
   * Cours du prof connecté, de la promo de l'étudiant connecté, ou tous pour l'administration (comme
   * CoursService.findAll). Filtre optionnel ?date=YYYY-MM-DD (jour à Paris, comme cours.jour).
   */
  http.get(
    `${API}/cours`,
    route(({ request }) => {
      const compte = exiger(request);
      if (compte instanceof Response) return compte;

      const date = new URL(request.url).searchParams.get('date');
      const cours = db.cours
        .filter((c) =>
          compte.role === 'ADMIN'
            ? true
            : compte.role === 'PROF'
              ? c.prof.id === compte.id
              : c.promotion.id === compte.promotion?.id,
        )
        .filter((c) => !date || jourParis(c.debut) === date)
        .sort((a, b) => a.debut.localeCompare(b.debut));
      return HttpResponse.json<Cours[]>(cours);
    }),
  ),

  /** Un cours : à son formateur, ou à l'administration (comme CoursService.findById). */
  http.get(
    `${API}/cours/:id`,
    route(({ request, params }) => {
      const compte = exiger(request, 'PROF', 'ADMIN');
      if (compte instanceof Response) return compte;
      if (compte.role === 'ADMIN') {
        const cours = db.cours.find((c) => c.id === Number(params['id']));
        return cours ? HttpResponse.json<Cours>(cours) : probleme(404, 'Cours introuvable');
      }
      const cours = coursDuProf(compte, params['id']);
      return cours instanceof Response ? cours : HttpResponse.json<Cours>(cours);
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
      return HttpResponse.json<Cours>(cours);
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

      const demandes = db.cours
        .map((c) => demandeDe(c, etudiant))
        .filter((d): d is DemandeSignature => d !== null);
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
      signer(ligne, signature);
      return HttpResponse.json<LigneEmargement>(ligne);
    }),
  ),

  // ---- QR code de la fenêtre de signature (ADR 0016) ----
  /**
   * Jeton à afficher dans le QR code, valable la fenêtre de QR_FENETRE_MS en cours et la suivante.
   *
   * ⚠ MOCK UNIQUEMENT : le format « qr.<cours>.<élève>.<fenêtre> » est prévisible, donc falsifiable.
   * Le vrai back le signe par HMAC (JetonsQrSignature.java) : ne pas reprendre ce format.
   */
  http.get(
    `${API}/cours/:id/qr-signature`,
    route(({ request, params }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;
      const cours = db.cours.find((c) => c.id === Number(params['id']));
      if (!cours || !demandeDe(cours, etudiant)) {
        return aucuneSignatureAttendue();
      }
      const fenetre = fenetreQr();
      return HttpResponse.json<QrSignature>({
        jeton: `qr.${cours.id}.${etudiant.id}.${fenetre}`,
        expireLe: new Date((fenetre + 1) * QR_FENETRE_MS).toISOString(),
      });
    }),
  ),

  /** Scan par le téléphone, sans connexion : jeton de la fenêtre en cours ou de la précédente → laissez-passer. */
  http.post(
    `${API}/qr-signature/scan`,
    route(async ({ request }) => {
      const { jeton } = (await request.json()) as Partial<Record<keyof ScanQrRequest, unknown>>;
      if (typeof jeton !== 'string') {
        return probleme(400, 'Requête invalide', 'Jeton de QR code attendu.');
      }
      const lu = jeton.match(/^qr\.(\d+)\.(\d+)\.(\d+)$/);
      const fenetre = fenetreQr();
      if (!lu || ![fenetre, fenetre - 1].includes(Number(lu[3]))) {
        return probleme(
          410,
          'QR code expiré',
          'Ce QR code a expiré : scannez celui affiché en ce moment sur votre ordinateur.',
        );
      }
      const expireLe = Date.now() + PASSE_DUREE_MS;
      return HttpResponse.json<ScanQrResponse>({
        coursId: Number(lu[1]),
        passe: `passe.${lu[1]}.${lu[2]}.${expireLe}`,
        expireLe: new Date(expireLe).toISOString(),
      });
    }),
  ),

  /** Après connexion : laissez-passer de cet élève et de ce cours, encore valable, et signature toujours attendue. */
  http.post(
    `${API}/cours/:id/qr-signature/verification`,
    route(async ({ request, params }) => {
      const etudiant = exiger(request, 'ETUDIANT');
      if (etudiant instanceof Response) return etudiant;
      const { passe } = (await request.json()) as Partial<
        Record<keyof VerificationPasseRequest, unknown>
      >;
      if (typeof passe !== 'string') {
        return probleme(400, 'Requête invalide', 'Laissez-passer attendu.');
      }
      const lu = passe.match(/^passe\.(\d+)\.(\d+)\.(\d+)$/);
      if (
        !lu ||
        Number(lu[1]) !== Number(params['id']) ||
        Number(lu[2]) !== etudiant.id ||
        Number(lu[3]) <= Date.now()
      ) {
        return probleme(
          410,
          'Lien expiré',
          "Ce lien de signature n'est plus valable : scannez à nouveau le QR code affiché sur votre ordinateur.",
        );
      }
      const cours = db.cours.find((c) => c.id === Number(params['id']));
      const demande = cours && demandeDe(cours, etudiant);
      return demande ? HttpResponse.json<DemandeSignature>(demande) : aucuneSignatureAttendue();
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
