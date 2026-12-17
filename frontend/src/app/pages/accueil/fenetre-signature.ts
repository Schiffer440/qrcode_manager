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
import type { DemandeSignature, LigneEmargement } from '../../core/api/models';
import { heureParis } from '../../core/dates/paris';
import { FocusInitial } from '../../shared/focus/focus-initial';
import { FORMAT_TELEPHONE } from '../../shared/appareil/format-telephone';
import { FormulaireSignature } from '../../shared/signature/formulaire-signature';
import { QrSignaturePanneau } from './qr-signature';

/** Réexporté : les messages d'erreur de signature sont partagés avec la page du téléphone. */
export { messageErreurSignature } from '../../shared/signature/formulaire-signature';

/**
 * Fenêtre « Signer la feuille d'émargement », ouverte quand le formateur a demandé les signatures
 * et que l'élève est noté présent (ADR 0009). Fenêtre modale native (<dialog>) : le focus y reste
 * et Échap la ferme (= « Plus tard »).
 *
 * Sur ordinateur, elle montre d'abord un QR code pour signer du doigt sur son téléphone, avec un
 * bouton pour signer quand même à la souris ; sur téléphone, directement la zone de signature (ADR 0016).
 * Une signature faite sur le téléphone fait disparaître la demande : l'accueil ferme alors la fenêtre.
 */
@Component({
  selector: 'app-fenetre-signature',
  imports: [FocusInitial, FormulaireSignature, QrSignaturePanneau],
  template: `
    <dialog #fenetre class="fenetre" aria-labelledby="fenetre-titre" (cancel)="reporter($event)">
      <h2 id="fenetre-titre" class="fenetre__titre">Signez la feuille d'émargement</h2>
      <p class="fenetre__cours">
        {{ demande().cours.nomCours }}, de {{ heure(demande().cours.debut) }} à
        {{ heure(demande().cours.fin) }}
      </p>

      @if (signerSur() === 'telephone') {
        <p class="fenetre__aide">
          Votre formateur vous a noté présent. Scannez ce QR code avec l'appareil photo de votre
          téléphone, connectez-vous, puis signez du doigt.
        </p>
        <app-qr-signature [coursId]="demande().cours.id" />
        <div class="fenetre__actions">
          <button type="button" class="bouton bouton--lien" (click)="reporter()">Plus tard</button>
          <button
            type="button"
            class="bouton bouton--principal"
            [appFocusInitial]="aChoisi()"
            (click)="choisir('ordinateur')"
          >
            Signer sur cet ordinateur
          </button>
        </div>
      } @else {
        <p class="fenetre__aide">
          Votre formateur vous a noté présent. Signez pour confirmer votre présence.
        </p>
        <app-formulaire-signature [coursId]="demande().cours.id" (signee)="signer($event)">
          <button type="button" class="bouton bouton--lien" (click)="reporter()">Plus tard</button>
          @if (!formatTelephone) {
            <button
              type="button"
              class="bouton bouton--lien"
              [appFocusInitial]="aChoisi()"
              (click)="choisir('telephone')"
            >
              Signer avec mon téléphone
            </button>
          }
        </app-formulaire-signature>
      }
    </dialog>
  `,
  styleUrl: './fenetre-signature.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FenetreSignature {
  protected readonly formatTelephone = inject(FORMAT_TELEPHONE);

  readonly demande = input.required<DemandeSignature>();
  /** Signature enregistrée par le back. */
  readonly signee = output<LigneEmargement>();
  /** L'élève signera plus tard (la demande reste visible sur l'accueil). */
  readonly reportee = output<void>();

  protected readonly heure = heureParis;
  /** Où l'élève signe : déjà sur un téléphone, pas de QR code. */
  protected readonly signerSur = signal<'telephone' | 'ordinateur'>(
    this.formatTelephone ? 'ordinateur' : 'telephone',
  );

  /**
   * L'élève a changé d'appareil : le bouton cliqué disparaît, le focus va sur celui qui permet de revenir
   * (sinon il retomberait au début de la fenêtre). À l'ouverture, la fenêtre place le focus elle-même.
   */
  protected readonly aChoisi = signal(false);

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

  protected choisir(appareil: 'telephone' | 'ordinateur'): void {
    this.aChoisi.set(true);
    this.signerSur.set(appareil);
  }

  protected signer(ligne: LigneEmargement): void {
    this.fermer();
    this.signee.emit(ligne);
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
