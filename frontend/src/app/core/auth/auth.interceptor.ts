import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { environment } from '../../../environments/environment';
import { TokenStore } from './token-store';

/** Vrai si l'URL vise notre API : « /api » ou « /api/... », mais pas « /apix ». */
function versNotreApi(url: string): boolean {
  return url === environment.apiUrl || url.startsWith(`${environment.apiUrl}/`);
}

/** Ajoute le jeton aux appels vers notre API, et seulement vers elle (jamais vers un tiers). */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = inject(TokenStore).get();
  if (!token || !versNotreApi(req.url)) {
    return next(req);
  }
  return next(req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};
