import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import type { Role } from '../api/models';
import { AuthService } from './auth.service';

/** Paramètre de l'URL de connexion qui mémorise la page demandée avant connexion. */
export const PARAM_RETOUR = 'retour';

/**
 * Renvoie l'URL de retour si c'est un chemin interne à l'application, sinon « / ».
 * Empêche une redirection ouverte du type /connexion?retour=//site-pirate.fr.
 */
export function urlDeRetourSure(valeur: string | null | undefined): string {
  if (!valeur || !valeur.startsWith('/') || valeur.startsWith('//') || valeur.includes('\\')) {
    return '/';
  }
  return valeur;
}

/** Route réservée aux utilisateurs connectés ; sinon, page de connexion avec la page demandée en retour. */
export const connecteGuard: CanActivateFn = (_route, state) => {
  const router = inject(Router);
  return inject(AuthService)
    .restaurer()
    .pipe(
      map((connecte) =>
        connecte
          ? true
          : router.createUrlTree(['/connexion'], {
              queryParams: state.url === '/' ? {} : { [PARAM_RETOUR]: state.url },
            }),
      ),
    );
};

/** Page de connexion : un utilisateur déjà connecté est renvoyé vers l'accueil. */
export const anonymeGuard: CanActivateFn = () => {
  const router = inject(Router);
  return inject(AuthService)
    .restaurer()
    .pipe(map((connecte) => (connecte ? router.createUrlTree(['/']) : true)));
};

/**
 * Route réservée à certains rôles (confort d'interface : le back refuse de toute façon en 403).
 * À placer après connecteGuard ; un compte d'un autre rôle est renvoyé vers l'accueil.
 */
export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    const router = inject(Router);
    return auth
      .restaurer()
      .pipe(
        map((connecte) =>
          connecte && roles.includes(auth.compte()!.role) ? true : router.createUrlTree(['/']),
        ),
      );
  };
}
