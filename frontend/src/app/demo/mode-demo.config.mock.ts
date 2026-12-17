import type { Compte, Cours } from '../core/api/models';
import { heureParis } from '../core/dates/paris';
import {
  chargerDb,
  db,
  FEUILLE_VIERGE,
  MOT_DE_PASSE_DEMO,
  prochainId,
  resetDb,
  sauvegarderDb,
} from '../../mocks/data';
import type { ModeDemo } from './mode-demo';

/** Durée d'un cours de test. */
const DUREE_COURS_TEST_MS = 90 * 60_000;

/**
 * Cours qui commence à la minute en cours et dure 1 h 30, sans dépasser 23 h 59
 * (un cours commence et finit le même jour). Promo B3 Dev, salle 204.
 * Ajouté directement à la base de démo, sans la vérification des créneaux de l'API :
 * il peut chevaucher un cours prévu, ce qui est sans conséquence pour une démonstration.
 */
function creerCoursDeTest(
  prof: Pick<Compte, 'id' | 'nom' | 'prenom'>,
  maintenant = new Date(),
): number {
  const debut = new Date(maintenant);
  debut.setSeconds(0, 0);
  const finDeJournee = new Date(debut);
  finDeJournee.setHours(23, 59, 0, 0);
  const fin = new Date(Math.min(debut.getTime() + DUREE_COURS_TEST_MS, finDeJournee.getTime()));
  chargerDb(); // Un autre onglet a pu modifier la base.
  const cours: Cours = {
    id: prochainId(),
    nomCours: `Cours de test de ${heureParis(debut)}`,
    debut: debut.toISOString(),
    fin: fin.toISOString(),
    promotion: db.promotions[0],
    prof: { id: prof.id, nom: prof.nom, prenom: prof.prenom },
    salle: db.salles[0],
    ...FEUILLE_VIERGE,
  };
  db.cours.push(cours);
  sauvegarderDb();
  return cours.id;
}

/** Mode mock : comptes de la fausse base MSW (src/mocks/data.ts), avec le mot de passe commun. */
export const configurationDemo: ModeDemo = {
  comptes: db.comptes.map((c) => ({
    nom: `${c.prenom} ${c.nom}`,
    role: c.role,
    mail: c.mail,
    motDePasse: MOT_DE_PASSE_DEMO,
  })),
  reinitialiser: resetDb,
  creerCoursDeTest,
};
