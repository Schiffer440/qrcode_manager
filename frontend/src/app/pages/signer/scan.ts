import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { EmargementService } from '../../core/api/emargement.service';

type EtatScan = 'verification' | 'expire' | 'erreur';

/**
 * Page ouverte par l'appareil photo du téléphone qui scanne le QR code de la fenêtre de signature
 * (ADR 0016). Publique : on n'est pas forcément connecté sur le téléphone. Elle échange aussitôt le
 * jeton du QR (valable 10 à 20 s) contre un laissez-passer de 5 min, puis ouvre la page de signature,
 * qui exige la connexion : le laissez-passer survit au temps de saisie du mot de passe.
 */
@Component({
  selector: 'app-scan',
  template: `
    <main class="telephone">
      <p class="marque">Émargement</p>
      <h1 class="telephone__titre">Signature sur téléphone</h1>
      <div aria-live="polite">
        @switch (etat()) {
          @case ('verification') {
            <p class="telephone__texte">Vérification du QR code…</p>
          }
          @case ('expire') {
            <p class="telephone__texte telephone__texte--alerte">
              Ce QR code a expiré. Scannez celui affiché en ce moment sur votre ordinateur : il
              change toutes les 10 secondes.
            </p>
          }
          @case ('erreur') {
            <p class="telephone__texte telephone__texte--alerte">
              Le QR code n'a pas pu être vérifié. Vérifiez votre connexion internet, puis scannez à
              nouveau le QR code affiché sur votre ordinateur.
            </p>
          }
        }
      </div>
    </main>
  `,
  styleUrl: './telephone.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ScanPage {
  private readonly emargement = inject(EmargementService);
  private readonly router = inject(Router);

  protected readonly etat = signal<EtatScan>('verification');

  constructor() {
    const jeton = inject(ActivatedRoute).snapshot.queryParamMap.get('jeton');
    if (!jeton) {
      this.etat.set('expire');
      return;
    }
    this.emargement.scannerQr(jeton).subscribe({
      // replaceUrl : le retour arrière ne repasse pas par un jeton déjà expiré.
      next: ({ coursId, passe }) =>
        void this.router.navigate(['/signer', coursId], {
          queryParams: { passe },
          replaceUrl: true,
        }),
      error: (erreur: unknown) => {
        const status = erreur instanceof HttpErrorResponse ? erreur.status : 0;
        this.etat.set(status === 400 || status === 410 ? 'expire' : 'erreur');
      },
    });
  }
}
