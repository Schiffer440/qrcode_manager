import { Injectable } from '@angular/core';
import { environment } from '../../../environments/environment';

const CLE = 'emargement.token';

/**
 * Stockage du jeton d'authentification renvoyé par POST /api/auth/login.
 * localStorage par défaut ; sessionStorage (un jeton par onglet) en mode mock, voir environment.ts.
 */
@Injectable({ providedIn: 'root' })
export class TokenStore {
  private readonly stockage: Storage = environment.jetonParOnglet ? sessionStorage : localStorage;

  get(): string | null {
    return this.stockage.getItem(CLE);
  }

  set(token: string): void {
    this.stockage.setItem(CLE, token);
  }

  clear(): void {
    this.stockage.removeItem(CLE);
  }
}
