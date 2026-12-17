import { InjectionToken } from '@angular/core';
import type { Compte, Role } from '../core/api/models';
import { configurationDemo } from './mode-demo.config';

/** Compte de démonstration proposé sur la page de connexion. */
export interface CompteDemo {
  nom: string;
  role: Role;
  mail: string;
  motDePasse: string;
}

/** Outils réservés au mode démo (mocks MSW) : jamais présents dans le build de production. */
export interface ModeDemo {
  /** Comptes proposés en un clic sur la page de connexion. */
  comptes: readonly CompteDemo[];
  /** Remet les données de démo à zéro, dans tous les onglets. */
  reinitialiser(): void;
  /**
   * Crée, pour ce formateur, un cours de test qui commence maintenant (promo B3 Dev : Alice, Bob, Inès)
   * et renvoie son id. Écrit directement dans la base de démo : l'API réserve la création des cours
   * à l'administration (ADR 0013), et ce raccourci sert à montrer le déroulé d'une feuille.
   */
  creerCoursDeTest(prof: Pick<Compte, 'id' | 'nom' | 'prenom'>, maintenant?: Date): number;
}

/**
 * null par défaut (dev contre le vrai back, production). En configuration « mock »,
 * angular.json remplace mode-demo.config.ts par mode-demo.config.mock.ts :
 * aucun identifiant ni outil de démo n'est donc présent dans le build de production.
 * Les tests fournissent leur propre valeur avec { provide: MODE_DEMO, useValue: ... }.
 */
export const MODE_DEMO = new InjectionToken<ModeDemo | null>('MODE_DEMO', {
  factory: () => configurationDemo,
});
