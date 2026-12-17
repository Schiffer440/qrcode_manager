import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { EmargementService } from '../../core/api/emargement.service';
import type { LigneEmargement } from '../../core/api/models';
import { ZoneSignature } from '../zone-signature/zone-signature';

/** Message affiché quand l'API refuse la signature. */
export function messageErreurSignature(erreur: unknown): string {
  const status = erreur instanceof HttpErrorResponse ? erreur.status : 0;
  switch (status) {
    case 400:
      return "La signature n'a pas été acceptée. Effacez-la et signez à nouveau.";
    case 403:
      return 'Le formateur ne vous a pas noté présent : vous ne pouvez pas signer ce cours.';
    case 409:
      return "Le formateur n'attend plus de signature pour ce cours.";
    default:
      return "La signature n'a pas pu être envoyée. Vérifiez votre connexion internet puis réessayez.";
  }
}

/**
 * Zone de signature et bouton « Signer » d'un cours : envoie POST /cours/{id}/signature (ADR 0009).
 * Utilisé par la fenêtre de signature de l'accueil et par la page ouverte sur le téléphone (ADR 0016).
 * Les actions secondaires (« Plus tard », changement d'appareil) sont projetées avant le bouton.
 */
@Component({
  selector: 'app-formulaire-signature',
  imports: [ZoneSignature],
  template: `
    <app-zone-signature [(trace)]="trace" />

    <div role="alert">
      @if (erreur(); as message) {
        <p class="formulaire__erreur">{{ message }}</p>
      }
    </div>

    <div class="formulaire__actions">
      <ng-content />
      <button
        type="button"
        class="bouton bouton--principal"
        [disabled]="envoiEnCours()"
        (click)="envoyer()"
      >
        {{ envoiEnCours() ? 'Envoi…' : 'Signer' }}
      </button>
    </div>
  `,
  styleUrl: './formulaire-signature.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FormulaireSignature {
  private readonly emargement = inject(EmargementService);

  readonly coursId = input.required<number>();
  /** Signature enregistrée par le back. */
  readonly signee = output<LigneEmargement>();

  protected readonly trace = signal('');
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoiEnCours = signal(false);

  protected envoyer(): void {
    if (this.envoiEnCours()) return;
    if (!this.trace()) {
      this.erreur.set('Tracez votre signature dans le cadre avant de signer.');
      return;
    }
    this.erreur.set(null);
    this.envoiEnCours.set(true);
    this.emargement.signer(this.coursId(), this.trace()).subscribe({
      next: (ligne) => {
        this.envoiEnCours.set(false);
        this.signee.emit(ligne);
      },
      error: (erreur: unknown) => {
        this.envoiEnCours.set(false);
        this.erreur.set(messageErreurSignature(erreur));
      },
    });
  }
}
