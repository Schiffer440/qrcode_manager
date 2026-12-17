import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import type { Cours } from './models';

@Injectable({ providedIn: 'root' })
export class CoursService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiUrl}/cours`;

  /**
   * Cours du jour donné (YYYY-MM-DD) : ceux du prof, ou de la promo de l'étudiant.
   * La planification (création, modification, suppression) est dans AdministrationService (ADR 0013).
   */
  duJour(date: string): Observable<Cours[]> {
    return this.http.get<Cours[]>(this.url, { params: { date } });
  }
}
