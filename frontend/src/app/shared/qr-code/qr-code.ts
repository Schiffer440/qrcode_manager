import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { encode } from 'uqr';

/** Marge blanche autour du QR code, en modules : 4 selon la norme, pour que les lecteurs le repèrent. */
const MARGE = 4;

/**
 * Attribut `d` d'un chemin SVG qui dessine les modules noirs du QR code de ce texte,
 * dans un repère d'un module par unité, marge comprise.
 * Niveau de correction M (15 %) : bonne lecture sur un écran qui reflète la lumière de la salle.
 */
export function dessinQrCode(texte: string): { taille: number; chemin: string } {
  const { size, data } = encode(texte, { ecc: 'M', border: MARGE });
  let chemin = '';
  data.forEach((ligne, y) =>
    ligne.forEach((noir, x) => {
      if (noir) chemin += `M${x} ${y}h1v1h-1z`;
    }),
  );
  return { taille: size, chemin };
}

/**
 * QR code affiché en SVG, construit dans le template (jamais par innerHTML).
 * Toujours noir sur blanc, quel que soit le thème : c'est ce que les appareils photo lisent le mieux.
 */
@Component({
  selector: 'app-qr-code',
  template: `
    <svg
      class="qr"
      role="img"
      [attr.aria-label]="libelle()"
      [attr.viewBox]="'0 0 ' + dessin().taille + ' ' + dessin().taille"
      shape-rendering="crispEdges"
    >
      <rect [attr.width]="dessin().taille" [attr.height]="dessin().taille" fill="#fff" />
      <path [attr.d]="dessin().chemin" fill="#000" />
    </svg>
  `,
  styles: `
    :host {
      display: block;
    }
    .qr {
      display: block;
      width: 100%;
      height: auto;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class QrCode {
  /** Texte encodé (ici, une URL). */
  readonly texte = input.required<string>();
  /** Description pour les lecteurs d'écran. */
  readonly libelle = input.required<string>();

  protected readonly dessin = computed(() => dessinQrCode(this.texte()));
}
