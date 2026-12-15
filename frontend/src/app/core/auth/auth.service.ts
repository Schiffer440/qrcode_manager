import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { catchError, map, Observable, of, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import type { Compte, LoginRequest, LoginResponse } from '../api/models';
import { TokenStore } from './token-store';

/**
 * Session de l'utilisateur côté front : jeton (via TokenStore) et compte connecté.
 *
 * Rappel : ce n'est qu'un confort d'interface. Les droits sont vérifiés par le back
 * à chaque appel ; masquer un écran ici ne protège aucune donnée.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly tokens = inject(TokenStore);
  private readonly url = `${environment.apiUrl}/auth`;

  private readonly compteConnecte = signal<Compte | null>(null);
  /** Compte connecté, ou null. */
  readonly compte = this.compteConnecte.asReadonly();

  /** POST /auth/login : stocke le jeton et le compte. Une erreur 401 signifie « identifiants invalides ». */
  connecter(identifiants: LoginRequest): Observable<Compte> {
    return this.http.post<LoginResponse>(`${this.url}/login`, identifiants).pipe(
      tap(({ token, compte }) => {
        this.tokens.set(token);
        this.compteConnecte.set(compte);
      }),
      map(({ compte }) => compte),
    );
  }

  /**
   * Restaure la session à partir du jeton stocké (rechargement de page, lien direct).
   * Renvoie true si l'utilisateur est connecté. N'appelle pas l'API sans jeton.
   */
  restaurer(): Observable<boolean> {
    if (this.compteConnecte()) {
      return of(true);
    }
    if (!this.tokens.get()) {
      return of(false);
    }
    return this.http.get<Compte>(`${this.url}/me`).pipe(
      tap((compte) => this.compteConnecte.set(compte)),
      map(() => true),
      catchError((erreur: unknown) => {
        // Jeton expiré ou révoqué : on l'oublie. Une panne serveur, elle, ne déconnecte pas.
        if (erreur instanceof HttpErrorResponse && erreur.status === 401) {
          this.tokens.clear();
        }
        return of(false);
      }),
    );
  }

  /** Oublie le jeton et le compte. Le jeton reste valide côté back jusqu'à son expiration. */
  deconnecter(): void {
    this.tokens.clear();
    this.compteConnecte.set(null);
  }
}
