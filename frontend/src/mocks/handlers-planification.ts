import { http, HttpResponse } from 'msw';
import {
  LIMITES_SAISIE,
  type Cours,
  type CreerCoursRequest,
  type ModifierCoursRequest,
} from '../app/core/api/models';
import { heureParis, jourParis } from '../app/core/dates/paris';
import { db, FEUILLE_VIERGE, prochainId } from './data';
import { API, exiger, probleme, route } from './outils-http';

/**
 * Faux back-end de la planification des cours par l'administration (ADR 0013) : création, modification
 * et suppression. Mêmes règles, même ordre de vérification et mêmes messages que CoursService côté Spring ;
 * routes dans docs/api.md.
 */

/** Instant ISO 8601 avec fuseau (« Z » ou « +01:00 ») : sans fuseau, le back refuse l'instant, ambigu. */
const INSTANT_AVEC_FUSEAU = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:\d{2})$/;

/** Instant lisible ramené à la minute (le back ignore les secondes), ou null. */
function instant(valeur: unknown): Date | null {
  if (typeof valeur !== 'string' || !INSTANT_AVEC_FUSEAU.test(valeur)) return null;
  const date = new Date(valeur);
  if (Number.isNaN(date.getTime())) return null;
  date.setUTCSeconds(0, 0);
  return date;
}

/** « de 9 h 00 à 12 h 00 (Architecture logicielle) ». */
function creneau(cours: Cours): string {
  return `de ${heureParis(cours.debut)} à ${heureParis(cours.fin)} (${cours.nomCours})`;
}

/**
 * Vérifie la saisie comme le back : champs (400 avec `champs`), instants illisibles (400), même jour
 * à Paris et fin après début (400), promo, salle et formateur inconnus (400), créneau pris (409).
 * Renvoie le cours prêt à enregistrer (sans id ni état de feuille), ou la réponse d'erreur.
 *
 * @param exclu id du cours modifié, qui ne se gêne pas lui-même
 */
function verifierCours(
  corps: Partial<CreerCoursRequest>,
  exclu?: number,
): Omit<Cours, 'id' | keyof typeof FEUILLE_VIERGE> | Response {
  const champs: Record<string, string> = {};
  const nomCours = typeof corps.nomCours === 'string' ? corps.nomCours.trim() : '';
  if (!nomCours) champs['nomCours'] = 'ne doit pas être vide';
  else if (nomCours.length > LIMITES_SAISIE.tailleMaxNomCours) champs['nomCours'] = 'est trop long';
  for (const cle of ['debut', 'fin', 'promotionId', 'salleId', 'profId'] as const) {
    if (corps[cle] === undefined || corps[cle] === null) champs[cle] = 'ne doit pas être nul';
  }
  if (Object.keys(champs).length > 0) {
    return probleme(400, 'Données invalides', 'Les données envoyées sont invalides.', { champs });
  }

  const debut = instant(corps.debut);
  const fin = instant(corps.fin);
  if (!debut || !fin) {
    return probleme(400, 'Bad Request', 'Failed to read request');
  }
  if (jourParis(debut) !== jourParis(fin)) {
    return probleme(400, 'Bad Request', 'Le cours doit commencer et finir le même jour.');
  }
  if (fin <= debut) {
    return probleme(400, 'Bad Request', "L'heure de fin doit être après l'heure de début.");
  }
  const promotion = db.promotions.find((p) => p.id === corps.promotionId);
  if (!promotion) return probleme(400, 'Bad Request', 'Promotion inconnue.');
  const salle = db.salles.find((s) => s.id === corps.salleId);
  if (!salle) return probleme(400, 'Bad Request', 'Salle inconnue.');
  const prof = db.comptes.find((c) => c.id === corps.profId && c.role === 'PROF');
  if (!prof) return probleme(400, 'Bad Request', 'Formateur inconnu.');

  // Chevauchement : même jour (début et fin sont le même jour), debut < autre.fin et fin > autre.debut.
  const occupes = db.cours.filter(
    (c) =>
      c.id !== exclu &&
      debut < new Date(c.fin) &&
      fin > new Date(c.debut) &&
      (c.salle.id === salle.id || c.prof.id === prof.id || c.promotion.id === promotion.id),
  );
  const parSalle = occupes.find((c) => c.salle.id === salle.id);
  const parProf = occupes.find((c) => c.prof.id === prof.id);
  const conflit = parSalle
    ? `La salle ${salle.numero} est déjà occupée ${creneau(parSalle)}.`
    : parProf
      ? `${prof.prenom} ${prof.nom} a déjà un cours ${creneau(parProf)}.`
      : occupes[0]
        ? `La promo ${promotion.nom} a déjà un cours ${creneau(occupes[0])}.`
        : null;
  if (conflit) return probleme(409, 'Conflict', conflit);

  return {
    nomCours,
    debut: debut.toISOString(),
    fin: fin.toISOString(),
    promotion: { id: promotion.id, nom: promotion.nom },
    prof: { id: prof.id, nom: prof.nom, prenom: prof.prenom },
    salle: { ...salle },
  };
}

/** Le cours, ou 404 ; 409 si sa feuille a déjà été ouverte (il est alors figé). */
function coursModifiable(id: unknown): Cours | Response {
  const cours = db.cours.find((c) => c.id === Number(id));
  if (!cours) return probleme(404, 'Not Found', 'Cours introuvable.');
  if (cours.emargementOuvertLe !== null) {
    return probleme(
      409,
      'Conflict',
      "La feuille d'émargement de ce cours a déjà été ouverte : il ne peut plus être modifié ni supprimé.",
    );
  }
  return cours;
}

export const handlersPlanification = [
  http.post(
    `${API}/cours`,
    route(async ({ request }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const resultat = verifierCours((await request.json()) as Partial<CreerCoursRequest>);
      if (resultat instanceof Response) return resultat;

      const cours: Cours = { id: prochainId(), ...resultat, ...FEUILLE_VIERGE };
      db.cours.push(cours);
      return HttpResponse.json<Cours>(cours, { status: 201 });
    }),
  ),

  http.put(
    `${API}/cours/:id`,
    route(async ({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const corps = (await request.json()) as Partial<ModifierCoursRequest>;
      const cours = coursModifiable(params['id']);
      if (cours instanceof Response) return cours;
      const resultat = verifierCours(corps, cours.id);
      if (resultat instanceof Response) return resultat;

      Object.assign(cours, resultat);
      return HttpResponse.json<Cours>(cours);
    }),
  ),

  http.delete(
    `${API}/cours/:id`,
    route(({ request, params }) => {
      const admin = exiger(request, 'ADMIN');
      if (admin instanceof Response) return admin;
      const cours = coursModifiable(params['id']);
      if (cours instanceof Response) return cours;

      db.cours = db.cours.filter((c) => c.id !== cours.id);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];
