import { Injectable } from '@angular/core';

const CLE = 'emargement.token';

/** Stockage du jeton d'authentification renvoyé par POST /api/auth/login. */
@Injectable({ providedIn: 'root' })
export class TokenStore {
  get(): string | null {
    return localStorage.getItem(CLE);
  }

  set(token: string): void {
    localStorage.setItem(CLE, token);
  }

  clear(): void {
    localStorage.removeItem(CLE);
  }
}
