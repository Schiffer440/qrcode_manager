import type { CompteDemo, ModeDemo } from '../app/demo/mode-demo';
import { db, FEUILLE_VIERGE, MOT_DE_PASSE_DEMO, prochainId } from '../mocks/data';

export const COMPTE_PROF_DEMO: CompteDemo = {
  nom: 'Claire Martin',
  role: 'PROF',
  mail: 'prof@ecole.fr',
  motDePasse: MOT_DE_PASSE_DEMO,
};

/** Mode démo de test : compte les réinitialisations, cours de test fixe (promo B3 Dev) ajouté à la base des mocks. */
export function modeDemoDeTest(): ModeDemo & { reinitialisations: () => number } {
  let reinitialisations = 0;
  return {
    comptes: [COMPTE_PROF_DEMO],
    reinitialiser: () => {
      reinitialisations++;
    },
    creerCoursDeTest: (prof, maintenant = new Date()) => {
      const id = prochainId();
      db.cours.push({
        id,
        nomCours: 'Cours de test',
        debut: maintenant.toISOString(),
        fin: new Date(maintenant.getTime() + 60_000).toISOString(),
        promotion: db.promotions[0],
        prof: { id: prof.id, nom: prof.nom, prenom: prof.prenom },
        salle: db.salles[0],
        ...FEUILLE_VIERGE,
      });
      return id;
    },
    reinitialisations: () => reinitialisations,
  };
}
