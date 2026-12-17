import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import type {
  Cours,
  DemandeSignature,
  EmargementEtudiant,
  LigneEmargement,
  PointageRequest,
  QrSignature,
  ScanQrRequest,
  ScanQrResponse,
  SignerRequest,
  StatutEmargement,
  TraceSignature,
  VerificationPasseRequest,
} from './models';

/**
 * Feuille d'émargement (routes décrites dans docs/api.md).
 * Côté formateur : ouvrir, pointer, demander les signatures, suivre, valider.
 * Côté élève : voir les signatures attendues, signer, ou passer sur son téléphone par QR code (ADR 0016).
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

  /** Historique de l'élève : une ligne par feuille où il figure. */
  mesEmargements(): Observable<EmargementEtudiant[]> {
    return this.http.get<EmargementEtudiant[]>(`${this.api}/me/emargements`);
  }

  // ---- Élève : QR code pour signer sur son téléphone (ADR 0016) ----

  /** Jeton à afficher dans le QR code de la fenêtre de signature ; il change toutes les 10 s. 409 : plus attendue. */
  qrSignature(coursId: number): Observable<QrSignature> {
    return this.http.get<QrSignature>(`${this.api}/cours/${coursId}/qr-signature`);
  }

  /** Téléphone, connecté ou non : échange le jeton scanné contre un laissez-passer de 5 min. 410 : expiré. */
  scannerQr(jeton: string): Observable<ScanQrResponse> {
    const corps: ScanQrRequest = { jeton };
    return this.http.post<ScanQrResponse>(`${this.api}/qr-signature/scan`, corps);
  }

  /** Une fois connecté : 410 si le laissez-passer n'est plus valable ou pas le sien, 409 si plus attendue. */
  verifierPasse(coursId: number, passe: string): Observable<DemandeSignature> {
    const corps: VerificationPasseRequest = { passe };
    return this.http.post<DemandeSignature>(
      `${this.api}/cours/${coursId}/qr-signature/verification`,
      corps,
    );
  }
}
