import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import type { ElevePromo, PromotionDetaillee } from './models';

/** Espace du formateur connecté, en lecture (routes /me/promotions, docs/api.md). */
@Injectable({ providedIn: 'root' })
export class EspaceFormateurService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiUrl}/me/promotions`;

  /** Promos dont le formateur a au moins un cours, par ordre alphabétique. */
  mesPromotions(): Observable<PromotionDetaillee[]> {
    return this.http.get<PromotionDetaillee[]>(this.url);
  }

  /** Élèves d'une de ses promos (403 si ce n'est pas l'une des siennes). */
  eleves(promotionId: number): Observable<ElevePromo[]> {
    return this.http.get<ElevePromo[]>(`${this.url}/${promotionId}/eleves`);
  }
}
