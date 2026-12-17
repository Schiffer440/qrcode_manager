import { delay, HttpResponse, type PathParams } from 'msw';
import type { Compte, ProblemDetail, Role } from '../app/core/api/models';
import { chargerDb, db, sauvegarderDb } from './data';

/**
 * Outils communs à tous les handlers du faux back-end (handlers.ts, handlers-administration.ts) :
 * enveloppe des routes, réponses d'erreur au format problem details, jeton et rôles.
 */

export const API = '/api';

export interface Requete {
  request: Request;
  params: PathParams;
}

/**
 * Enveloppe commune à toutes les routes : délai réseau réaliste, relecture de la base
 * (un autre onglet a pu la modifier) et, pour les écritures, sauvegarde.
 * Les lectures ne sauvegardent jamais : le formateur interroge la feuille toutes les 3 s,
 * et ne doit pas écraser une signature enregistrée entre-temps par l'onglet de l'élève.
 */
export function route(resolveur: (requete: Requete) => Promise<Response> | Response) {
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

export function probleme(
  status: number,
  title: string,
  detail?: string,
  complements?: Pick<ProblemDetail, 'champs' | 'lignes'>,
) {
  const corps: ProblemDetail = { status, title, detail, ...complements };
  return HttpResponse.json(corps, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

/** Jeton de mock : « mock-token-<idCompte> ». Le vrai back renverra un JWT. */
export function tokenPour(compte: Compte): string {
  return `mock-token-${compte.id}`;
}

export function compteCourant(request: Request): Compte | undefined {
  const match = request.headers.get('Authorization')?.match(/^Bearer mock-token-(\d+)$/);
  return match ? db.comptes.find((c) => c.id === Number(match[1])) : undefined;
}

/** Renvoie le compte connecté, ou une réponse 401/403 à retourner telle quelle. */
export function exiger(request: Request, ...roles: Role[]): Compte | Response {
  const compte = compteCourant(request);
  if (!compte) {
    return probleme(401, 'Non authentifié');
  }
  if (roles.length > 0 && !roles.includes(compte.role)) {
    return probleme(403, 'Accès refusé', `Rôle requis : ${roles.join(' ou ')}`);
  }
  return compte;
}
