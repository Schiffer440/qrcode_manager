import { Routes } from '@angular/router';
import { anonymeGuard, connecteGuard, roleGuard } from './core/auth/guards';

/**
 * Toute l'application exige d'être connecté, sauf la page de connexion :
 * dès l'arrivée sur le site, un visiteur non connecté est renvoyé vers /connexion.
 */
export const routes: Routes = [
  {
    path: 'connexion',
    title: 'Connexion | Émargement',
    canActivate: [anonymeGuard],
    loadComponent: () => import('./pages/connexion/connexion').then((m) => m.ConnexionPage),
  },
  {
    path: '',
    pathMatch: 'full',
    title: 'Accueil | Émargement',
    canActivate: [connecteGuard],
    loadComponent: () => import('./pages/accueil/accueil').then((m) => m.AccueilPage),
  },
  {
    path: 'cours/:id',
    title: "Feuille d'émargement | Émargement",
    canActivate: [connecteGuard, roleGuard('PROF')],
    loadComponent: () => import('./pages/feuille/feuille').then((m) => m.FeuillePage),
  },
  { path: '**', redirectTo: '' },
];
