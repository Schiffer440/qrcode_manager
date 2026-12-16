import type { CompteDemo, ModeDemo } from '../app/demo/mode-demo';
import { MOT_DE_PASSE_DEMO } from '../mocks/data';

export const COMPTE_PROF_DEMO: CompteDemo = {
  nom: 'Claire Martin',
  role: 'PROF',
  mail: 'prof@ecole.fr',
  motDePasse: MOT_DE_PASSE_DEMO,
};

/** Mode démo de test : compte les réinitialisations, cours de test fixe (promo B3 Dev). */
export function modeDemoDeTest(): ModeDemo & { reinitialisations: () => number } {
  let reinitialisations = 0;
  return {
    comptes: [COMPTE_PROF_DEMO],
    reinitialiser: () => {
      reinitialisations++;
    },
    coursDeTest: (maintenant = new Date()) => ({
      nomCours: 'Cours de test',
      debut: maintenant.toISOString(),
      fin: new Date(maintenant.getTime() + 60_000).toISOString(),
      promotionId: 1,
      salleId: 1,
    }),
    reinitialisations: () => reinitialisations,
  };
}
