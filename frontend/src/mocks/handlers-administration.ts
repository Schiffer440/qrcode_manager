import { http, HttpResponse } from 'msw';
import {
  IMPORT_MAX_ELEVES,
  LIMITES_SAISIE,
  type Compte,
  type CreerEleveRequest,
  type CreerProfRequest,
  type Eleve,
  type EleveImporte,
  type ErreurLigneImport,
  type ModifierEleveRequest,
  type ModifierProfRequest,
  type Prof,
  type Promotion,
  type PromotionDetaillee,
  type PromotionRequest,
  type Salle,
  type SalleRequest,
} from '../app/core/api/models';
import { db, prochainId } from './data';
import { API, exiger, probleme, route } from './outils-http';

/**
 * Faux back-end de l'administration (ADR 0012) : promos, salles, formateurs, élèves et import CSV.
 * Mêmes règles, même ordre de vérification et mêmes statuts que le back (PromotionService,
 * SalleService, ProfService, EleveService, ImportElevesService) ; routes dans docs/api.md.
 */

// ---------------------------------------------------------------------------
// Utilitaires
// ---------------------------------------------------------------------------

const ordre = new Intl.Collator('fr', { sensitivity: 'accent' });

const MAIL = /^[^\s@]+@[^\s@]+$/;

type Champs = Record<string, string>;

function donneesInvalides(champs: Champs) {
  return probleme(400, 'Données invalides', 'Les données envoyées sont invalides.', { champs });
}

function texte(valeur: unknown): string {
  return typeof valeur === 'string' ? valeur.trim() : '';
}

/** Vérifie nom, prénom, mail et mot de passe ; `motDePasseObligatoire` à false pour une modification. */
function verifierPersonne(
  corps: Partial<CreerProfRequest> | Partial<ModifierProfRequest>,
  motDePasseObligatoire: boolean,
): Champs {
  const champs: Champs = {};
  for (const cle of ['nom', 'prenom'] as const) {
    const valeur = texte(corps[cle]);
    if (!valeur) champs[cle] = 'ne doit pas être vide';
    else if (valeur.length > LIMITES_SAISIE.tailleMaxNom) champs[cle] = 'est trop long';
  }
  const mail = texte(corps.mail);
  if (!mail) champs['mail'] = 'ne doit pas être vide';
  else if (!MAIL.test(mail) || mail.length > LIMITES_SAISIE.tailleMaxMail)
    champs['mail'] = "n'est pas une adresse mail valide";

  const motDePasse = corps.motDePasse;
  if (motDePasse === undefined || motDePasse === null) {
    if (motDePasseObligatoire) champs['motDePasse'] = 'ne doit pas être vide';
  } else if (
    typeof motDePasse !== 'string' ||
    motDePasse.length < LIMITES_SAISIE.tailleMinMotDePasse ||
    motDePasse.length > LIMITES_SAISIE.tailleMaxMotDePasse
  ) {
    champs['motDePasse'] =
      `doit contenir entre ${LIMITES_SAISIE.tailleMinMotDePasse} et ${LIMITES_SAISIE.tailleMaxMotDePasse} caractères`;
  }
  return champs;
}

/** Comme le back : au-delà de 72 octets (limite de BCrypt), 400 sans `champs`. */
function motDePasseTropLong(motDePasse: unknown): boolean {
  return (
    typeof motDePasse === 'string' &&
    new TextEncoder().encode(motDePasse).length > LIMITES_SAISIE.tailleMaxMotDePasseOctets
  );
}

const MOT_DE_PASSE_TROP_LONG = 'Le mot de passe est trop long.';

function mailPris(mail: string, saufCompteId?: number): boolean {
  const cherche = mail.trim().toLowerCase();
  return db.comptes.some((c) => c.mail.toLowerCase() === cherche && c.id !== saufCompteId);
}

const MAIL_DEJA_UTILISE = 'Cette adresse mail est déjà utilisée par un autre compte.';

function trierParNom<T extends { nom: string; prenom: string }>(personnes: T[]): T[] {
  return personnes.sort((a, b) => ordre.compare(a.nom, b.nom) || ordre.compare(a.prenom, b.prenom));
}

function versProf(c: Compte): Prof {
  return { id: c.id, nom: c.nom, prenom: c.prenom, mail: c.mail };
}

function versEleve(c: Compte): Eleve {
  return { id: c.id, nom: c.nom, prenom: c.prenom, mail: c.mail, promotion: c.promotion! };
}

export function detailPromo(p: Promotion): PromotionDetaillee {
  const salleId = db.sallesAttitrees[p.id];
  return {
    id: p.id,
    nom: p.nom,
    salle: db.salles.find((s) => s.id === salleId) ?? null,
    nombreEleves: db.comptes.filter((c) => c.role === 'ETUDIANT' && c.promotion?.id === p.id)
      .length,
  };
}

function creerCompte(
  role: Compte['role'],
  corps: CreerProfRequest,
  promotion: Promotion | null,
): Compte {
  const compte: Compte = {
    id: prochainId(),
    role,
    nom: corps.nom.trim(),
    prenom: corps.prenom.trim(),
    mail: corps.mail.trim().toLowerCase(),
    promotion,
  };
  db.comptes.push(compte);
  db.motsDePasse[compte.id] = corps.motDePasse;
  return compte;
}

/**
 * Modifie un compte et recopie son nouveau nom partout où il apparaît (cours, feuilles) : la base
 * des mocks garde des copies, là où le vrai back relit le compte par jointure.
 */
function modifierCompte(compte: Compte, corps: ModifierProfRequest): void {
  compte.nom = corps.nom.trim();
  compte.prenom = corps.prenom.trim();
  compte.mail = corps.mail.trim().toLowerCase();
  if (corps.motDePasse) db.motsDePasse[compte.id] = corps.motDePasse;
  const identite = { id: compte.id, nom: compte.nom, prenom: compte.prenom };
  for (const cours of db.cours) {
    if (cours.prof.id === compte.id) cours.prof = identite;
  }
  for (const lignes of Object.values(db.emargements)) {
    for (const ligne of lignes) {
      if (ligne.etudiant.id === compte.id) ligne.etudiant = identite;
    }
  }
}

function supprimerCompte(compte: Compte): void {
  db.comptes = db.comptes.filter((c) => c.id !== compte.id);
  delete db.motsDePasse[compte.id];
}

function trouverCompte(id: unknown, role: Compte['role']): Compte | undefined {
  return db.comptes.find((c) => c.id === Number(id) && c.role === role);
}

// ---------------------------------------------------------------------------
// Import CSV (mêmes règles que LecteurCsvEleves côté back)
// ---------------------------------------------------------------------------

const COLONNES: Record<string, 'nom' | 'prenom' | 'mail'> = {
  nom: 'nom',
  prenom: 'prenom',
  mail: 'mail',
  email: 'mail',
  courriel: 'mail',
  adressemail: 'mail',
};

function normaliserTitre(titre: string): string {
  return titre
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/[^a-z]/g, '');
}

/** Champs d'une ligne ; null si un guillemet n'est pas refermé. */
function champs(ligne: string, separateur: string): string[] | null {
  const resultat: string[] = [];
  let courant = '';
  let entreGuillemets = false;
  for (let i = 0; i < ligne.length; i++) {
    const c = ligne[i];
    if (entreGuillemets) {
      if (c === '"' && ligne[i + 1] === '"') {
        courant += '"';
        i++;
      } else if (c === '"') entreGuillemets = false;
      else courant += c;
    } else if (c === '"' && !courant.trim()) {
      courant = '';
      entreGuillemets = true;
    } else if (c === separateur) {
      resultat.push(courant);
      courant = '';
    } else courant += c;
  }
  if (entreGuillemets) return null;
  resultat.push(courant);
  return resultat;
}

interface LigneEleve {
  ligne: number;
  nom: string;
  prenom: string;
  mail: string;
}

function lireCsv(contenu: string): { lignes: LigneEleve[]; erreurs: ErreurLigneImport[] } {
  const lignes = contenu.replace(/^\uFEFF/, '').split(/\r\n|\r|\n/);
  const erreur = (ligne: number, message: string) => ({
    lignes: [],
    erreurs: [{ ligne, message }],
  });
  const indexEntete = lignes.findIndex((l) => l.trim());
  if (indexEntete < 0) return erreur(1, 'Le fichier est vide.');

  const separateur = lignes[indexEntete].includes(';') ? ';' : ',';
  const titres = champs(lignes[indexEntete], separateur) ?? [];
  const positions: Partial<Record<'nom' | 'prenom' | 'mail', number>> = {};
  let doublon = false;
  titres.forEach((titre, i) => {
    const colonne = COLONNES[normaliserTitre(titre)];
    if (colonne && positions[colonne] !== undefined) doublon = true;
    else if (colonne) positions[colonne] = i;
  });
  if (doublon || Object.keys(positions).length !== 3) {
    return erreur(
      indexEntete + 1,
      'La première ligne doit donner les colonnes nom, prenom et mail.',
    );
  }

  const eleves: LigneEleve[] = [];
  const erreurs: ErreurLigneImport[] = [];
  for (let i = indexEntete + 1; i < lignes.length; i++) {
    const valeurs = champs(lignes[i], separateur);
    if (!valeurs) {
      erreurs.push({ ligne: i + 1, message: 'Guillemet non refermé.' });
      continue;
    }
    if (valeurs.every((v) => !v.trim())) continue;
    if (eleves.length + erreurs.length === IMPORT_MAX_ELEVES) {
      return erreur(
        i + 1,
        `Le fichier contient plus de ${IMPORT_MAX_ELEVES} élèves : découpez-le en plusieurs fichiers.`,
      );
    }
    const valeur = (colonne: 'nom' | 'prenom' | 'mail') =>
      (valeurs[positions[colonne]!] ?? '').trim();
    eleves.push({
      ligne: i + 1,
      nom: valeur('nom'),
      prenom: valeur('prenom'),
      mail: valeur('mail'),
    });
  }
  if (erreurs.length) return { lignes: [], erreurs };
  if (!eleves.length) {
    return erreur(indexEntete + 1, "Le fichier ne contient aucun élève après la ligne d'en-tête.");
  }
  return { lignes: eleves, erreurs: [] };
}

const ALPHABET = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789';

function motDePasseProvisoire(): string {
  const alea = crypto.getRandomValues(new Uint32Array(12));
  return Array.from(alea, (n) => ALPHABET[n % ALPHABET.length]).join('');
}

/** Le contenu du fichier : UTF-8, sinon Windows-1252 (export « CSV » d'Excel sous Windows). */
async function lireFichier(fichier: Blob): Promise<string> {
  const octets = await fichier.arrayBuffer();
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(octets);
  } catch {
    return new TextDecoder('windows-1252').decode(octets);
  }
}

// ---------------------------------------------------------------------------
// Handlers
// ---------------------------------------------------------------------------

export const handlersAdministration = [
  // ---- Promos ----
  http.get(
    `${API}/promotions`,
    route(({ request }) => {
      const compte = exiger(request);
      if (compte instanceof Response) return compte;
      const promos = db.promotions.map(detailPromo).sort((a, b) => ordre.compare(a.nom, b.nom));
      return HttpResponse.json<PromotionDetaillee[]>(promos);
    }),
  ),

  http.post(
    `${API}/promotions`,
    route(async ({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<PromotionRequest>;
      const erreur = verifierPromo(corps);
      if (erreur) return erreur;

      const promo: Promotion = { id: prochainId(), nom: texte(corps.nom) };
      db.promotions.push(promo);
      if (corps.salleId != null) db.sallesAttitrees[promo.id] = corps.salleId;
      return HttpResponse.json<PromotionDetaillee>(detailPromo(promo), { status: 201 });
    }),
  ),

  http.put(
    `${API}/promotions/:id`,
    route(async ({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<PromotionRequest>;
      const champsInvalides = verifierChampsPromo(corps);
      if (champsInvalides) return champsInvalides;
      const promo = db.promotions.find((p) => p.id === Number(params['id']));
      if (!promo) return probleme(404, 'Introuvable', 'Promotion introuvable.');
      const erreur = verifierPromo(corps, promo.id);
      if (erreur) return erreur;

      promo.nom = texte(corps.nom);
      if (corps.salleId != null) db.sallesAttitrees[promo.id] = corps.salleId;
      else delete db.sallesAttitrees[promo.id];
      // Copies de la promo dans les comptes et les cours (le vrai back les relit par jointure).
      for (const c of db.comptes) if (c.promotion?.id === promo.id) c.promotion = { ...promo };
      for (const c of db.cours) if (c.promotion.id === promo.id) c.promotion = { ...promo };
      return HttpResponse.json<PromotionDetaillee>(detailPromo(promo));
    }),
  ),

  http.delete(
    `${API}/promotions/:id`,
    route(({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const id = Number(params['id']);
      if (!db.promotions.some((p) => p.id === id)) {
        return probleme(404, 'Introuvable', 'Promotion introuvable.');
      }
      if (db.comptes.some((c) => c.promotion?.id === id)) {
        return probleme(
          409,
          'Conflit',
          'Des élèves sont inscrits dans cette promo : changez-les de promo avant de la supprimer.',
        );
      }
      if (db.cours.some((c) => c.promotion.id === id)) {
        return probleme(
          409,
          'Conflit',
          'Des cours sont prévus pour cette promo : elle ne peut pas être supprimée.',
        );
      }
      db.promotions = db.promotions.filter((p) => p.id !== id);
      delete db.sallesAttitrees[id];
      return new HttpResponse(null, { status: 204 });
    }),
  ),

  // ---- Salles ----
  http.get(
    `${API}/salles`,
    route(({ request }) => {
      const compte = exiger(request);
      if (compte instanceof Response) return compte;
      return HttpResponse.json<Salle[]>([...db.salles].sort((a, b) => a.numero - b.numero));
    }),
  ),

  http.post(
    `${API}/salles`,
    route(async ({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<SalleRequest>;
      const erreur = verifierSalle(corps);
      if (erreur) return erreur;

      const salle: Salle = { id: prochainId(), numero: corps.numero! };
      db.salles.push(salle);
      return HttpResponse.json<Salle>(salle, { status: 201 });
    }),
  ),

  http.put(
    `${API}/salles/:id`,
    route(async ({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<SalleRequest>;
      const salle = db.salles.find((s) => s.id === Number(params['id']));
      if (!numeroValide(corps.numero))
        return donneesInvalides({ numero: 'numéro de salle invalide' });
      if (!salle) return probleme(404, 'Introuvable', 'Salle introuvable.');
      const erreur = verifierSalle(corps, salle.id);
      if (erreur) return erreur;

      salle.numero = corps.numero!;
      for (const c of db.cours) if (c.salle.id === salle.id) c.salle = { ...salle };
      return HttpResponse.json<Salle>(salle);
    }),
  ),

  http.delete(
    `${API}/salles/:id`,
    route(({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const id = Number(params['id']);
      if (!db.salles.some((s) => s.id === id))
        return probleme(404, 'Introuvable', 'Salle introuvable.');
      if (db.cours.some((c) => c.salle.id === id)) {
        return probleme(
          409,
          'Conflit',
          'Des cours ont lieu dans cette salle : elle ne peut pas être supprimée.',
        );
      }
      db.salles = db.salles.filter((s) => s.id !== id);
      // Les promos dont c'était la salle attitrée n'en ont plus (on delete set null en base).
      for (const [promoId, salleId] of Object.entries(db.sallesAttitrees)) {
        if (salleId === id) delete db.sallesAttitrees[Number(promoId)];
      }
      return new HttpResponse(null, { status: 204 });
    }),
  ),

  // ---- Formateurs ----
  http.get(
    `${API}/profs`,
    route(({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      return HttpResponse.json<Prof[]>(
        trierParNom(db.comptes.filter((c) => c.role === 'PROF').map(versProf)),
      );
    }),
  ),

  http.post(
    `${API}/profs`,
    route(async ({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<CreerProfRequest>;
      const champsInvalides = verifierPersonne(corps, true);
      if (Object.keys(champsInvalides).length) return donneesInvalides(champsInvalides);
      if (mailPris(corps.mail!)) return probleme(409, 'Conflit', MAIL_DEJA_UTILISE);
      if (motDePasseTropLong(corps.motDePasse)) {
        return probleme(400, 'Requête invalide', MOT_DE_PASSE_TROP_LONG);
      }

      const prof = creerCompte('PROF', corps as CreerProfRequest, null);
      return HttpResponse.json<Prof>(versProf(prof), { status: 201 });
    }),
  ),

  http.put(
    `${API}/profs/:id`,
    route(async ({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<ModifierProfRequest>;
      const champsInvalides = verifierPersonne(corps, false);
      if (Object.keys(champsInvalides).length) return donneesInvalides(champsInvalides);
      const prof = trouverCompte(params['id'], 'PROF');
      if (!prof) return probleme(404, 'Introuvable', 'Formateur introuvable.');
      if (mailPris(corps.mail!, prof.id)) return probleme(409, 'Conflit', MAIL_DEJA_UTILISE);
      if (motDePasseTropLong(corps.motDePasse)) {
        return probleme(400, 'Requête invalide', MOT_DE_PASSE_TROP_LONG);
      }

      modifierCompte(prof, corps as ModifierProfRequest);
      return HttpResponse.json<Prof>(versProf(prof));
    }),
  ),

  http.delete(
    `${API}/profs/:id`,
    route(({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const prof = trouverCompte(params['id'], 'PROF');
      if (!prof) return probleme(404, 'Introuvable', 'Formateur introuvable.');
      if (db.cours.some((c) => c.prof.id === prof.id)) {
        return probleme(
          409,
          'Conflit',
          'Des cours sont attribués à ce formateur : il ne peut pas être supprimé.',
        );
      }
      supprimerCompte(prof);
      return new HttpResponse(null, { status: 204 });
    }),
  ),

  // ---- Élèves ----
  http.get(
    `${API}/eleves`,
    route(({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const filtre = new URL(request.url).searchParams.get('promotionId');
      const eleves = db.comptes
        .filter((c) => c.role === 'ETUDIANT' && c.promotion)
        .filter((c) => filtre === null || c.promotion!.id === Number(filtre))
        .map(versEleve);
      return HttpResponse.json<Eleve[]>(trierParNom(eleves));
    }),
  ),

  http.post(
    `${API}/eleves`,
    route(async ({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<CreerEleveRequest>;
      const champsInvalides = verifierPersonne(corps, true);
      if (!Number.isInteger(corps.promotionId))
        champsInvalides['promotionId'] = 'ne doit pas être nul';
      if (Object.keys(champsInvalides).length) return donneesInvalides(champsInvalides);
      const promotion = db.promotions.find((p) => p.id === corps.promotionId);
      if (!promotion) return probleme(400, 'Requête invalide', 'Promotion inconnue.');
      if (mailPris(corps.mail!)) return probleme(409, 'Conflit', MAIL_DEJA_UTILISE);
      if (motDePasseTropLong(corps.motDePasse)) {
        return probleme(400, 'Requête invalide', MOT_DE_PASSE_TROP_LONG);
      }

      const eleve = creerCompte('ETUDIANT', corps as CreerEleveRequest, { ...promotion });
      return HttpResponse.json<Eleve>(versEleve(eleve), { status: 201 });
    }),
  ),

  http.put(
    `${API}/eleves/:id`,
    route(async ({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<ModifierEleveRequest>;
      const champsInvalides = verifierPersonne(corps, false);
      if (!Number.isInteger(corps.promotionId))
        champsInvalides['promotionId'] = 'ne doit pas être nul';
      if (Object.keys(champsInvalides).length) return donneesInvalides(champsInvalides);
      const eleve = trouverCompte(params['id'], 'ETUDIANT');
      if (!eleve) return probleme(404, 'Introuvable', 'Élève introuvable.');
      const promotion = db.promotions.find((p) => p.id === corps.promotionId);
      if (!promotion) return probleme(400, 'Requête invalide', 'Promotion inconnue.');
      if (mailPris(corps.mail!, eleve.id)) return probleme(409, 'Conflit', MAIL_DEJA_UTILISE);
      if (motDePasseTropLong(corps.motDePasse)) {
        return probleme(400, 'Requête invalide', MOT_DE_PASSE_TROP_LONG);
      }

      modifierCompte(eleve, corps as ModifierEleveRequest);
      // Les feuilles déjà ouvertes gardent leur liste d'élèves (ADR 0007) : seule la promo du compte change.
      eleve.promotion = { ...promotion };
      return HttpResponse.json<Eleve>(versEleve(eleve));
    }),
  ),

  http.delete(
    `${API}/eleves/:id`,
    route(({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const eleve = trouverCompte(params['id'], 'ETUDIANT');
      if (!eleve) return probleme(404, 'Introuvable', 'Élève introuvable.');
      const surUneFeuille = Object.values(db.emargements).some((lignes) =>
        lignes.some((l) => l.etudiant.id === eleve.id),
      );
      if (surUneFeuille) {
        return probleme(
          409,
          'Conflit',
          "Cet élève figure sur une feuille d'émargement : il ne peut pas être supprimé, pour garder la preuve des présences.",
        );
      }
      supprimerCompte(eleve);
      return new HttpResponse(null, { status: 204 });
    }),
  ),

  /** Import CSV, tout ou rien (multipart : fichier, promotionId). */
  http.post(
    `${API}/eleves/import`,
    route(async ({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const formulaire = await request.formData();
      const fichier = formulaire.get('fichier');
      const promotionId = Number(formulaire.get('promotionId'));
      // Pas de « instanceof File » : sous Node (tests), le fichier est un File d'undici, pas celui de jsdom.
      if (fichier === null || typeof fichier === 'string' || !formulaire.has('promotionId')) {
        return probleme(400, 'Requête invalide', 'Fichier et promotion attendus.');
      }
      const promotion = db.promotions.find((p) => p.id === promotionId);
      if (!promotion) return probleme(400, 'Requête invalide', 'Promotion inconnue.');
      if (fichier.size === 0) return probleme(400, 'Requête invalide', 'Le fichier est vide.');

      const lu = lireCsv(await lireFichier(fichier));
      const erreurs = lu.erreurs.length ? lu.erreurs : verifierLignes(lu.lignes);
      if (erreurs.length) {
        const detail =
          erreurs.length === 1
            ? "Une ligne est à corriger : aucun élève n'a été créé."
            : `${erreurs.length} lignes sont à corriger : aucun élève n'a été créé.`;
        return probleme(400, 'Fichier refusé', detail, { lignes: erreurs });
      }

      const importes: EleveImporte[] = lu.lignes.map((ligne) => {
        const motDePasse = motDePasseProvisoire();
        const compte = creerCompte('ETUDIANT', { ...ligne, motDePasse }, { ...promotion });
        return { ...versEleve(compte), motDePasseProvisoire: motDePasse };
      });
      return HttpResponse.json<EleveImporte[]>(importes, { status: 201 });
    }),
  ),
];

// ---------------------------------------------------------------------------
// Vérifications (après les handlers : utilisées à l'exécution seulement)
// ---------------------------------------------------------------------------

function verifierChampsPromo(corps: Partial<PromotionRequest>): Response | null {
  const nom = texte(corps.nom);
  if (!nom) return donneesInvalides({ nom: 'ne doit pas être vide' });
  if (nom.length > LIMITES_SAISIE.tailleMaxNomPromotion)
    return donneesInvalides({ nom: 'est trop long' });
  return null;
}

/** Champs, puis nom libre (sans tenir compte de la casse), puis salle attitrée connue : l'ordre du back. */
function verifierPromo(corps: Partial<PromotionRequest>, saufId?: number): Response | null {
  const champsInvalides = verifierChampsPromo(corps);
  if (champsInvalides) return champsInvalides;
  const nom = texte(corps.nom);
  if (db.promotions.some((p) => p.nom.toLowerCase() === nom.toLowerCase() && p.id !== saufId)) {
    return probleme(409, 'Conflit', `Une promo s'appelle déjà « ${nom} ».`);
  }
  if (corps.salleId != null && !db.salles.some((s) => s.id === corps.salleId)) {
    return probleme(400, 'Requête invalide', 'Salle inconnue.');
  }
  return null;
}

function numeroValide(numero: unknown): numero is number {
  return (
    Number.isInteger(numero) &&
    (numero as number) > 0 &&
    (numero as number) <= LIMITES_SAISIE.numeroSalleMax
  );
}

function verifierSalle(corps: Partial<SalleRequest>, saufId?: number): Response | null {
  if (!numeroValide(corps.numero)) return donneesInvalides({ numero: 'numéro de salle invalide' });
  if (db.salles.some((s) => s.numero === corps.numero && s.id !== saufId)) {
    return probleme(409, 'Conflit', `La salle ${corps.numero} existe déjà.`);
  }
  return null;
}

/** Toutes les erreurs du fichier, dans l'ordre des lignes : champs, mail en double dans le fichier, mail déjà pris. */
function verifierLignes(lignes: LigneEleve[]): ErreurLigneImport[] {
  const erreurs: ErreurLigneImport[] = [];
  const mailsDuFichier = new Set<string>();
  for (const ligne of lignes) {
    const problemes: string[] = [];
    if (!ligne.nom) problemes.push('le nom est vide');
    else if (ligne.nom.length > LIMITES_SAISIE.tailleMaxNom) problemes.push('le nom est trop long');
    if (!ligne.prenom) problemes.push('le prénom est vide');
    else if (ligne.prenom.length > LIMITES_SAISIE.tailleMaxNom)
      problemes.push('le prénom est trop long');
    if (!ligne.mail) problemes.push('le mail est vide');
    else if (!MAIL.test(ligne.mail) || ligne.mail.length > LIMITES_SAISIE.tailleMaxMail)
      problemes.push("le mail n'est pas valide");
    if (problemes.length) {
      const message = problemes.sort().join(', ');
      erreurs.push({
        ligne: ligne.ligne,
        message: message[0].toUpperCase() + message.slice(1) + '.',
      });
      continue;
    }
    const mail = ligne.mail.toLowerCase();
    if (mailsDuFichier.has(mail)) {
      erreurs.push({
        ligne: ligne.ligne,
        message: `Le mail ${mail} apparaît plusieurs fois dans le fichier.`,
      });
    } else if (mailPris(mail)) {
      erreurs.push({
        ligne: ligne.ligne,
        message: `Le mail ${mail} est déjà utilisé par un autre compte.`,
      });
    }
    mailsDuFichier.add(mail);
  }
  return erreurs;
}
