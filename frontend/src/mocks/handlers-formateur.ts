import { http, HttpResponse } from 'msw';
import type { ElevePromo, PromotionDetaillee } from '../app/core/api/models';
import { db } from './data';
import { detailPromo } from './handlers-administration';
import { API, exiger, probleme, route } from './outils-http';

/**
 * Faux back-end de l'espace formateur (lecture) : mêmes règles que EspaceFormateurService.
 * Le formateur est celui du jeton.
 */

const ordre = new Intl.Collator('fr', { sensitivity: 'accent' });

/** Ids des promos dont le formateur a au moins un cours. */
function promosDuFormateur(compteId: number): Set<number> {
  return new Set(db.cours.filter((c) => c.prof.id === compteId).map((c) => c.promotion.id));
}

export const handlersFormateur = [
  http.get(
    `${API}/me/promotions`,
    route(({ request }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const ids = promosDuFormateur(prof.id);
      const promos = db.promotions
        .filter((p) => ids.has(p.id))
        .map(detailPromo)
        .sort((a, b) => ordre.compare(a.nom, b.nom));
      return HttpResponse.json<PromotionDetaillee[]>(promos);
    }),
  ),

  http.get(
    `${API}/me/promotions/:id/eleves`,
    route(({ request, params }) => {
      const prof = exiger(request, 'PROF');
      if (prof instanceof Response) return prof;
      const id = Number(params['id']);
      // Même réponse pour la promo d'un autre formateur et une promo inexistante.
      if (!promosDuFormateur(prof.id).has(id)) {
        return probleme(403, 'Accès refusé', "Vous n'avez aucun cours avec cette promo.");
      }
      const eleves = db.comptes
        .filter((c) => c.role === 'ETUDIANT' && c.promotion?.id === id)
        .map((c) => ({ id: c.id, nom: c.nom, prenom: c.prenom }))
        .sort((a, b) => ordre.compare(a.nom, b.nom) || ordre.compare(a.prenom, b.prenom));
      return HttpResponse.json<ElevePromo[]>(eleves);
    }),
  ),
];
