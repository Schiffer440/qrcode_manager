import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { EmargementService } from '../../core/api/emargement.service';
import type { DemandeSignature, LigneEmargement } from '../../core/api/models';
import { heureParis } from '../../core/dates/paris';
import { ZoneSignature } from '../../shared/zone-signature/zone-signature';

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
 * Fenêtre « Signer la feuille d'émargement », ouverte quand le formateur a demandé les signatures
 * et que l'élève est noté présent (ADR 0009). Fenêtre modale native (<dialog>) : le focus y reste
 * et Échap la ferme (= « Plus tard »).
 */
@Component({
  selector: 'app-fenetre-signature',
  imports: [ZoneSignature],
  template: `
    <dialog #fenetre class="fenetre" aria-labelledby="fenetre-titre" (cancel)="reporter($event)">
      <h2 id="fenetre-titre" class="fenetre__titre">Signez la feuille d'émargement</h2>
      <p class="fenetre__cours">
        {{ demande().cours.intitule }}, de {{ heure(demande().cours.debut) }} à
        {{ heure(demande().cours.fin) }}
      </p>
      <p class="fenetre__aide">
        Votre formateur vous a noté présent. Signez pour confirmer votre présence.
      </p>

      <app-zone-signature [(trace)]="trace" />

      <div role="alert">
        @if (erreur(); as message) {
          <p class="fenetre__erreur">{{ message }}</p>
        }
      </div>

      <div class="fenetre__actions">
        <button type="button" class="bouton bouton--lien" (click)="reporter()">Plus tard</button>
        <button
          type="button"
          class="bouton bouton--principal"
          [disabled]="envoiEnCours()"
          (click)="envoyer()"
        >
          {{ envoiEnCours() ? 'Envoi…' : 'Signer' }}
        </button>
      </div>
    </dialog>
  `,
  styleUrl: './fenetre-signature.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FenetreSignature {
  private readonly emargement = inject(EmargementService);

  readonly demande = input.required<DemandeSignature>();
  /** Signature enregistrée par le back. */
  readonly signee = output<LigneEmargement>();
  /** L'élève signera plus tard (la demande reste visible sur l'accueil). */
  readonly reportee = output<void>();

  protected readonly heure = heureParis;
  protected readonly trace = signal('');
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoiEnCours = signal(false);

  private readonly fenetre = viewChild.required<ElementRef<HTMLDialogElement>>('fenetre');

  constructor() {
    afterNextRender(() => {
      const fenetre = this.fenetre().nativeElement;
      // showModal est absent de certains environnements de test (jsdom) : la fenêtre s'ouvre alors sans modalité.
      if (typeof fenetre.showModal === 'function') {
        fenetre.showModal();
      } else {
        fenetre.setAttribute('open', '');
      }
    });
  }

  protected envoyer(): void {
    if (this.envoiEnCours()) return;
    if (!this.trace()) {
      this.erreur.set('Tracez votre signature dans le cadre avant de signer.');
      return;
    }
    this.erreur.set(null);
    this.envoiEnCours.set(true);
    this.emargement.signer(this.demande().cours.id, this.trace()).subscribe({
      next: (ligne) => {
        this.envoiEnCours.set(false);
        this.fermer();
        this.signee.emit(ligne);
      },
      error: (erreur: unknown) => {
        this.envoiEnCours.set(false);
        this.erreur.set(messageErreurSignature(erreur));
      },
    });
  }

  protected reporter(evenement?: Event): void {
    // Échap : on ferme nous-mêmes, pour prévenir l'accueil.
    evenement?.preventDefault();
    this.fermer();
    this.reportee.emit();
  }

  private fermer(): void {
    const fenetre = this.fenetre().nativeElement;
    if (typeof fenetre.close === 'function') {
      fenetre.close();
    } else {
      fenetre.removeAttribute('open');
    }
  }
}
