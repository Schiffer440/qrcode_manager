import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import type { TraceSignature } from '../../core/api/models';

/**
 * Affiche une signature enregistrée, en lecture seule.
 * Le tracé est lié à l'attribut `d` d'un chemin (liaison d'attribut Angular, jamais d'innerHTML) :
 * même un tracé malveillant ne peut pas injecter de balisage.
 */
@Component({
  selector: 'app-apercu-signature',
  template: `
    <svg viewBox="0 0 600 200" role="img" [attr.aria-label]="libelle()">
      <path [attr.d]="trace()" />
    </svg>
  `,
  styles: `
    :host {
      display: inline-block;
      width: 7.5rem;
      vertical-align: middle;
    }
    svg {
      display: block;
      width: 100%;
      aspect-ratio: 3 / 1;
    }
    path {
      fill: none;
      stroke: var(--encre);
      stroke-width: 6;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApercuSignature {
  readonly trace = input.required<TraceSignature>();
  readonly libelle = input('Signature');
}
