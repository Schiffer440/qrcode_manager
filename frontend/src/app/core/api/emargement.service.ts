import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import type {
  Cours,
  DemandeSignature,
  LigneEmargement,
  PointageRequest,
  SignerRequest,
  StatutEmargement,
  TraceSignature,
} from './models';

/**
 * Feuille d'émargement (routes décrites dans docs/api.md).
 * Côté formateur : ouvrir, pointer, demander les signatures, suivre, valider.
 * Côté élève : voir les signatures attendues, signer.
 */
@Injectable({ providedIn: 'root' })
export class EmargementService {
  private readonly http = inject(HttpClient);
  private readonly api = environment.apiUrl;

  // ---- Formateur ----

  cours(coursId: number): Observable<Cours> {
    return this.http.get<Cours>(`${this.api}/cours/${coursId}`);
  }

  /** Ouvre la feuille ; à la première ouverture, tous les élèves de la promo y sont notés absents. */
  ouvrir(coursId: number): Observable<Cours> {
    return this.http.post<Cours>(`${this.api}/cours/${coursId}/ouverture`, null);
  }

  feuille(coursId: number): Observable<LigneEmargement[]> {
    return this.http.get<LigneEmargement[]>(`${this.api}/cours/${coursId}/emargements`);
  }

  pointer(ligneId: number, statut: StatutEmargement): Observable<LigneEmargement> {
    const corps: PointageRequest = { statut };
    return this.http.patch<LigneEmargement>(`${this.api}/emargements/${ligneId}`, corps);
  }

  /** Les élèves notés présents peuvent alors signer depuis l'application. */
  demanderSignatures(coursId: number): Observable<Cours> {
    return this.http.post<Cours>(`${this.api}/cours/${coursId}/demande-signature`, null);
  }

  /** Les présents qui n'ont pas signé passent absents, puis la feuille est figée. */
  valider(coursId: number): Observable<Cours> {
    return this.http.post<Cours>(`${this.api}/cours/${coursId}/validation`, null);
  }

  // ---- Élève ----

  demandesSignature(): Observable<DemandeSignature[]> {
    return this.http.get<DemandeSignature[]>(`${this.api}/me/demandes-signature`);
  }

  signer(coursId: number, signature: TraceSignature): Observable<LigneEmargement> {
    const corps: SignerRequest = { signature };
    return this.http.post<LigneEmargement>(`${this.api}/cours/${coursId}/signature`, corps);
  }
}
