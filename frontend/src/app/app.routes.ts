import { Routes } from '@angular/router';
import { anonymeGuard, connecteGuard, roleGuard } from './core/auth/guards';

/**
 * Toute l'application exige d'être connecté, sauf la page de connexion et la page de scan du QR code :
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
    // Ouverte par l'appareil photo du téléphone (QR code de la fenêtre de signature, ADR 0016) :
    // publique, car on n'est pas forcément connecté sur le téléphone. Elle mène à signer/:coursId.
    path: 'scan',
    title: 'Signature sur téléphone | Émargement',
    loadComponent: () => import('./pages/signer/scan').then((m) => m.ScanPage),
  },
  {
    // Après le scan : connexion exigée, puis vérification du laissez-passer par le back.
    path: 'signer/:coursId',
    title: 'Signer | Émargement',
    canActivate: [connecteGuard, roleGuard('ETUDIANT')],
    loadComponent: () => import('./pages/signer/signer').then((m) => m.SignerPage),
  },
  {
    path: 'cours/:id',
    title: "Feuille d'émargement | Émargement",
    canActivate: [connecteGuard, roleGuard('PROF')],
    loadComponent: () => import('./pages/feuille/feuille').then((m) => m.FeuillePage),
  },
  {
    path: 'mes-promos',
    title: 'Mes promos | Émargement',
    canActivate: [connecteGuard, roleGuard('PROF')],
    loadComponent: () => import('./pages/mes-promos/mes-promos').then((m) => m.MesPromosPage),
  },
  {
    // Une route enfant par onglet : un rechargement ou un lien partagé ramène au bon onglet.
    path: 'admin',
    canActivate: [connecteGuard, roleGuard('ADMIN')],
    loadComponent: () => import('./pages/admin/admin').then((m) => m.AdminPage),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'promos' },
      {
        path: 'promos',
        title: 'Promos | Administration',
        loadComponent: () => import('./pages/admin/onglets/promos').then((m) => m.OngletPromos),
      },
      {
        path: 'salles',
        title: 'Salles | Administration',
        loadComponent: () => import('./pages/admin/onglets/salles').then((m) => m.OngletSalles),
      },
      {
        path: 'formateurs',
        title: 'Formateurs | Administration',
        loadComponent: () =>
          import('./pages/admin/onglets/formateurs').then((m) => m.OngletFormateurs),
      },
      {
        path: 'eleves',
        title: 'Élèves | Administration',
        loadComponent: () => import('./pages/admin/onglets/eleves').then((m) => m.OngletEleves),
      },
      {
        path: 'cours',
        title: 'Cours | Administration',
        loadComponent: () => import('./pages/admin/onglets/cours').then((m) => m.OngletCours),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
