import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import type {
  CreerEleveRequest,
  CreerProfRequest,
  Eleve,
  EleveImporte,
  ModifierEleveRequest,
  ModifierProfRequest,
  Prof,
  PromotionDetaillee,
  PromotionRequest,
  Salle,
  SalleRequest,
} from './models';

/**
 * Appels de l'espace d'administration (ADR 0012, routes dans docs/api.md).
 * Le back réserve tout au rôle ADMIN, sauf la lecture des promos et des salles : les guards
 * Angular ne sont qu'un confort d'interface.
 */
@Injectable({ providedIn: 'root' })
export class AdministrationService {
  private readonly http = inject(HttpClient);
  private readonly api = environment.apiUrl;

  // ---- Promos ----

  /** Toutes les promos par ordre alphabétique, avec leur salle attitrée et leur effectif. */
  promotions(): Observable<PromotionDetaillee[]> {
    return this.http.get<PromotionDetaillee[]>(`${this.api}/promotions`);
  }

  creerPromotion(promo: PromotionRequest): Observable<PromotionDetaillee> {
    return this.http.post<PromotionDetaillee>(`${this.api}/promotions`, promo);
  }

  modifierPromotion(id: number, promo: PromotionRequest): Observable<PromotionDetaillee> {
    return this.http.put<PromotionDetaillee>(`${this.api}/promotions/${id}`, promo);
  }

  /** Refusé (409) si la promo a des élèves ou des cours. */
  supprimerPromotion(id: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/promotions/${id}`);
  }

  // ---- Salles ----

  /** Toutes les salles, par numéro croissant. */
  salles(): Observable<Salle[]> {
    return this.http.get<Salle[]>(`${this.api}/salles`);
  }

  creerSalle(salle: SalleRequest): Observable<Salle> {
    return this.http.post<Salle>(`${this.api}/salles`, salle);
  }

  modifierSalle(id: number, salle: SalleRequest): Observable<Salle> {
    return this.http.put<Salle>(`${this.api}/salles/${id}`, salle);
  }

  /** Refusé (409) si des cours y ont lieu ; les promos dont c'était la salle attitrée n'en ont plus. */
  supprimerSalle(id: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/salles/${id}`);
  }

  // ---- Formateurs ----

  profs(): Observable<Prof[]> {
    return this.http.get<Prof[]>(`${this.api}/profs`);
  }

  creerProf(prof: CreerProfRequest): Observable<Prof> {
    return this.http.post<Prof>(`${this.api}/profs`, prof);
  }

  modifierProf(id: number, prof: ModifierProfRequest): Observable<Prof> {
    return this.http.put<Prof>(`${this.api}/profs/${id}`, prof);
  }

  /** Refusé (409) si des cours lui sont attribués. */
  supprimerProf(id: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/profs/${id}`);
  }

  // ---- Élèves ----

  /** Élèves par nom ; ceux d'une seule promo si `promotionId` est donné. */
  eleves(promotionId?: number): Observable<Eleve[]> {
    const params: Record<string, number> = promotionId === undefined ? {} : { promotionId };
    return this.http.get<Eleve[]>(`${this.api}/eleves`, { params });
  }

  creerEleve(eleve: CreerEleveRequest): Observable<Eleve> {
    return this.http.post<Eleve>(`${this.api}/eleves`, eleve);
  }

  modifierEleve(id: number, eleve: ModifierEleveRequest): Observable<Eleve> {
    return this.http.put<Eleve>(`${this.api}/eleves/${id}`, eleve);
  }

  /** Refusé (409) si l'élève figure sur une feuille d'émargement. */
  supprimerEleve(id: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/eleves/${id}`);
  }

  /**
   * Crée tous les élèves du fichier CSV dans la promo, ou aucun : en cas de refus (400),
   * `ProblemDetail.lignes` liste les lignes à corriger. Les mots de passe provisoires ne sont
   * renvoyés qu'une fois, dans cette réponse.
   */
  importerEleves(promotionId: number, fichier: File): Observable<EleveImporte[]> {
    const formulaire = new FormData();
    formulaire.append('promotionId', String(promotionId));
    formulaire.append('fichier', fichier);
    return this.http.post<EleveImporte[]>(`${this.api}/eleves/import`, formulaire);
  }
}
