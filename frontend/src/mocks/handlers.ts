import { delay, http, HttpResponse } from 'msw';
import type {
  Compte,
  Cours,
  CreerCoursRequest,
  EmargementEtudiant,
  LigneEmargement,
  LoginRequest,
  LoginResponse,
  ProblemDetail,
  QrToken,
  Role,
  ScanResponse,
  SignatureRequest,
  StatutEmargement,
} from '../app/core/api/models';
import { db, INTENTION_DUREE_MS, MOT_DE_PASSE_DEMO, prochainId, QR_FENETRE_MS } from './data';

/**
 * Faux back-end : reproduit le comportement attendu de l'API Spring
 * (authentification, rôles, règles métier) pour développer et tester le front
 * sans le back. Le contrat est défini dans src/app/core/api/models.ts.
 */

const API = '/api';

const STATUTS: readonly StatutEmargement[] = ['ABSENT', 'PRESENT', 'RETARD', 'EXCUSE'];

/** Retard toléré après le début du cours avant de passer en RETARD. */
const TOLERANCE_RETARD_MS = 10 * 60_000;

// ---------------------------------------------------------------------------
// Utilitaires
// ---------------------------------------------------------------------------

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

/** Date locale (YYYY-MM-DD) d'une date ISO. */
function jourLocal(iso: string): string {
  const d = new Date(iso);
  const mois = String(d.getMonth() + 1).padStart(2, '0');
  const jour = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${mois}-${jour}`;
}

function fenetreQr(maintenant = Date.now()): number {
  return Math.floor(maintenant / QR_FENETRE_MS);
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
  return db.comptes.filter((c) => c.role === 'ETUDIANT' && c.promotion?.id === promotionId);
}

// ---------------------------------------------------------------------------
// Handlers
// ---------------------------------------------------------------------------

export const handlers = [
  // ---- Authentification ----
  http.post(`${API}/auth/login`, async ({ request }) => {
    await delay();
    const { mail, motDePasse } = (await request.json()) as LoginRequest;
    const compte = db.comptes.find((c) => c.mail.toLowerCase() === mail?.toLowerCase());
    if (!compte || motDePasse !== MOT_DE_PASSE_DEMO) {
      return probleme(401, 'Identifiants invalides');
    }
    return HttpResponse.json<LoginResponse>({ token: tokenPour(compte), compte });
  }),

  http.get(`${API}/auth/me`, ({ request }) => {
    const compte = exiger(request);
    return compte instanceof Response ? compte : HttpResponse.json<Compte>(compte);
  }),

  // ---- Cours ----
  /** Cours du prof connecté, ou de la promo de l'étudiant connecté. Filtre optionnel ?date=YYYY-MM-DD. */
  http.get(`${API}/cours`, async ({ request }) => {
    await delay();
    const compte = exiger(request, 'PROF', 'ETUDIANT');
    if (compte instanceof Response) return compte;

    const date = new URL(request.url).searchParams.get('date');
    const cours = db.cours
      .filter((c) =>
        compte.role === 'PROF' ? c.prof.id === compte.id : c.promotion.id === compte.promotion?.id,
      )
      .filter((c) => !date || jourLocal(c.debut) === date)
      .sort((a, b) => a.debut.localeCompare(b.debut));
    return HttpResponse.json<Cours[]>(cours);
  }),

  http.post(`${API}/cours`, async ({ request }) => {
    await delay();
    const prof = exiger(request, 'PROF');
    if (prof instanceof Response) return prof;

    const corps = (await request.json()) as CreerCoursRequest;
    if (!corps.intitule?.trim()) {
      return probleme(400, 'Requête invalide', "L'intitulé est obligatoire");
    }
    if (new Date(corps.fin) <= new Date(corps.debut)) {
      return probleme(400, 'Requête invalide', 'La fin doit être après le début');
    }
    const promotion = db.promotions.find((p) => p.id === corps.promotionId);
    if (!promotion) {
      return probleme(400, 'Requête invalide', 'Promotion inconnue');
    }
    const cours: Cours = {
      id: prochainId(),
      intitule: corps.intitule.trim(),
      debut: corps.debut,
      fin: corps.fin,
      promotion,
      prof: { id: prof.id, nom: prof.nom, prenom: prof.prenom },
      salle: db.salles.find((s) => s.id === corps.salleId) ?? null,
      emargementOuvertLe: null,
      emargementFermeLe: null,
    };
    db.cours.push(cours);
    return HttpResponse.json<Cours>(cours, { status: 201 });
  }),

  // ---- Émargement : côté prof ----
  /** Ouvre l'émargement : crée une ligne ABSENT par étudiant attendu (liste figée). */
  http.post(`${API}/cours/:id/ouverture`, async ({ request, params }) => {
    await delay();
    const prof = exiger(request, 'PROF');
    if (prof instanceof Response) return prof;
    const cours = coursDuProf(prof, params['id']);
    if (cours instanceof Response) return cours;

    if (!db.emargements.has(cours.id)) {
      db.emargements.set(
        cours.id,
        etudiantsDeLaPromo(cours.promotion.id).map((e) => ({
          id: prochainId(),
          etudiant: { id: e.id, nom: e.nom, prenom: e.prenom },
          statut: 'ABSENT',
          methode: null,
          scanneLe: null,
          signeLe: null,
        })),
      );
    }
    cours.emargementOuvertLe ??= new Date().toISOString();
    cours.emargementFermeLe = null;
    return HttpResponse.json<Cours>(cours);
  }),

  http.post(`${API}/cours/:id/fermeture`, async ({ request, params }) => {
    await delay();
    const prof = exiger(request, 'PROF');
    if (prof instanceof Response) return prof;
    const cours = coursDuProf(prof, params['id']);
    if (cours instanceof Response) return cours;

    cours.emargementFermeLe = new Date().toISOString();
    return HttpResponse.json<Cours>(cours);
  }),

  /**
   * Jeton tournant à afficher dans le QR code, valable une fenêtre de QR_FENETRE_MS.
   *
   * ⚠ MOCK UNIQUEMENT : le format « qr-<idCours>-<fenêtre> » est prévisible, donc
   * falsifiable par n'importe qui. Le vrai back doit signer le jeton côté serveur
   * (HMAC-SHA256 avec un secret jamais exposé au front, sur idCours + fenêtre) et
   * vérifier la signature au scan. Ne pas reprendre ce format dans Spring.
   */
  http.get(`${API}/cours/:id/qr-token`, ({ request, params }) => {
    const prof = exiger(request, 'PROF');
    if (prof instanceof Response) return prof;
    const cours = coursDuProf(prof, params['id']);
    if (cours instanceof Response) return cours;
    if (!cours.emargementOuvertLe || cours.emargementFermeLe) {
      return probleme(409, 'Émargement fermé');
    }

    const fenetre = fenetreQr();
    return HttpResponse.json<QrToken>({
      token: `qr-${cours.id}-${fenetre}`,
      expireLe: new Date((fenetre + 1) * QR_FENETRE_MS).toISOString(),
    });
  }),

  http.get(`${API}/cours/:id/emargements`, async ({ request, params }) => {
    await delay();
    const prof = exiger(request, 'PROF');
    if (prof instanceof Response) return prof;
    const cours = coursDuProf(prof, params['id']);
    if (cours instanceof Response) return cours;

    return HttpResponse.json<LigneEmargement[]>(db.emargements.get(cours.id) ?? []);
  }),

  /** Pointage manuel par le prof (absent, retard, excusé...). */
  http.patch(`${API}/emargements/:id`, async ({ request, params }) => {
    await delay();
    const prof = exiger(request, 'PROF');
    if (prof instanceof Response) return prof;

    const { statut } = (await request.json()) as { statut: StatutEmargement };
    if (!STATUTS.includes(statut)) {
      return probleme(400, 'Requête invalide', `Statut attendu : ${STATUTS.join(', ')}`);
    }
    for (const [coursId, lignes] of db.emargements) {
      const ligne = lignes.find((l) => l.id === Number(params['id']));
      if (ligne) {
        const cours = coursDuProf(prof, coursId);
        if (cours instanceof Response) return cours;
        ligne.statut = statut;
        ligne.methode = 'MANUEL';
        return HttpResponse.json<LigneEmargement>(ligne);
      }
    }
    return probleme(404, 'Émargement introuvable');
  }),

  // ---- Émargement : côté étudiant ----
  /**
   * Scan du QR code : valide le jeton (fenêtre courante ou précédente) et ouvre
   * une intention de signature de INTENTION_DUREE_MS, pour laisser le temps
   * de se connecter puis de signer.
   */
  http.post(`${API}/emargements/scan`, async ({ request }) => {
    await delay();
    const etudiant = exiger(request, 'ETUDIANT');
    if (etudiant instanceof Response) return etudiant;

    const { token } = (await request.json()) as { token: string };
    const match = token?.match(/^qr-(\d+)-(\d+)$/);
    const fenetre = fenetreQr();
    if (!match || ![fenetre, fenetre - 1].includes(Number(match[2]))) {
      return probleme(410, 'QR code expiré', 'Scannez à nouveau le QR code affiché en salle');
    }

    const cours = db.cours.find((c) => c.id === Number(match[1]));
    if (!cours || !cours.emargementOuvertLe || cours.emargementFermeLe) {
      return probleme(409, 'Émargement fermé');
    }
    const ligne = db.emargements.get(cours.id)?.find((l) => l.etudiant.id === etudiant.id);
    if (!ligne) {
      return probleme(403, 'Accès refusé', "Vous n'êtes pas inscrit à ce cours");
    }
    if (ligne.signeLe) {
      return probleme(409, 'Déjà signé', 'Votre présence est déjà enregistrée');
    }

    const maintenant = Date.now();
    ligne.scanneLe ??= new Date(maintenant).toISOString();
    ligne.methode = 'QR';
    ligne.statut =
      maintenant > new Date(cours.debut).getTime() + TOLERANCE_RETARD_MS ? 'RETARD' : 'PRESENT';

    const intentionId = crypto.randomUUID();
    const expireLe = maintenant + INTENTION_DUREE_MS;
    db.intentions.set(intentionId, { coursId: cours.id, etudiantId: etudiant.id, expireLe });

    return HttpResponse.json<ScanResponse>({
      intentionId,
      cours: { id: cours.id, intitule: cours.intitule, debut: cours.debut, fin: cours.fin },
      expireLe: new Date(expireLe).toISOString(),
    });
  }),

  http.post(`${API}/emargements/signature`, async ({ request }) => {
    await delay();
    const etudiant = exiger(request, 'ETUDIANT');
    if (etudiant instanceof Response) return etudiant;

    const { intentionId, signature } = (await request.json()) as SignatureRequest;
    const intention = db.intentions.get(intentionId);
    if (!intention || intention.etudiantId !== etudiant.id || intention.expireLe < Date.now()) {
      return probleme(410, 'Délai de signature dépassé', 'Scannez à nouveau le QR code');
    }
    if (!signature?.trim()) {
      return probleme(400, 'Requête invalide', 'La signature est obligatoire');
    }

    const ligne = db.emargements
      .get(intention.coursId)
      ?.find((l) => l.etudiant.id === etudiant.id);
    if (!ligne) {
      return probleme(404, 'Émargement introuvable');
    }
    ligne.signeLe = new Date().toISOString();
    db.intentions.delete(intentionId);
    return HttpResponse.json<LigneEmargement>(ligne);
  }),

  /** Historique des émargements de l'étudiant connecté. */
  http.get(`${API}/me/emargements`, async ({ request }) => {
    await delay();
    const etudiant = exiger(request, 'ETUDIANT');
    if (etudiant instanceof Response) return etudiant;

    const historique: EmargementEtudiant[] = [];
    for (const [coursId, lignes] of db.emargements) {
      const ligne = lignes.find((l) => l.etudiant.id === etudiant.id);
      const cours = db.cours.find((c) => c.id === coursId);
      if (ligne && cours) {
        historique.push({
          id: ligne.id,
          cours: { id: cours.id, intitule: cours.intitule, debut: cours.debut, fin: cours.fin },
          statut: ligne.statut,
          signeLe: ligne.signeLe,
        });
      }
    }
    return HttpResponse.json<EmargementEtudiant[]>(historique);
  }),
];
