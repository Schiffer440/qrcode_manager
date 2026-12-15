import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  model,
  signal,
  viewChild,
} from '@angular/core';
import { TAILLE_MAX_SIGNATURE, type TraceSignature } from '../../core/api/models';

/** Repère du tracé, fixé par le contrat (TraceSignature) : 600 × 200. */
const LARGEUR = 600;
const HAUTEUR = 200;
/** Écart minimal entre deux points enregistrés, pour un tracé léger sans perdre la forme. */
const PAS_MIN = 2;

/**
 * Zone où l'élève trace sa signature au doigt, au stylet ou à la souris.
 * Produit uniquement l'attribut `d` d'un chemin SVG (commandes M et L), jamais de balisage :
 * c'est ce format que le back valide et que le formateur affiche.
 *
 * Accessibilité : tracer une signature est une saisie dépendante du tracé, exception prévue
 * par WCAG 2.1.1 et 2.5.7 ; la zone est décrite par un libellé et son état (vide ou signée).
 */
@Component({
  selector: 'app-zone-signature',
  template: `
    <svg
      #surface
      class="zone"
      [attr.viewBox]="'0 0 ' + largeur + ' ' + hauteur"
      role="img"
      [attr.aria-label]="vide() ? 'Zone de signature, vide' : 'Zone de signature, signature tracée'"
      (pointerdown)="commencer($event)"
      (pointermove)="continuer($event)"
      (pointerup)="terminer()"
      (pointercancel)="terminer()"
    >
      <line class="zone__ligne" x1="30" y1="160" x2="570" y2="160" />
      <path class="zone__trace" [attr.d]="trace() || null" />
    </svg>
    <div class="zone__pied">
      <p class="zone__aide">Signez dans le cadre avec le doigt ou la souris.</p>
      @if (!vide()) {
        <button type="button" class="bouton bouton--lien" (click)="effacer()">Effacer</button>
      }
    </div>
  `,
  styleUrl: './zone-signature.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ZoneSignature {
  /** Tracé courant (liaison bidirectionnelle : [(trace)]). */
  readonly trace = model<TraceSignature>('');
  readonly vide = computed(() => this.trace() === '');

  protected readonly largeur = LARGEUR;
  protected readonly hauteur = HAUTEUR;

  private readonly surface = viewChild.required<ElementRef<SVGSVGElement>>('surface');
  private readonly enCours = signal(false);
  private dernier: { x: number; y: number } | null = null;

  protected commencer(evenement: PointerEvent): void {
    evenement.preventDefault();
    // Garde le tracé même si le doigt sort du cadre. Lève NotFoundError si le pointeur
    // n'est plus actif (événement synthétique, doigt déjà levé) : on trace quand même.
    try {
      this.surface().nativeElement.setPointerCapture?.(evenement.pointerId);
    } catch {
      /* capture facultative */
    }
    const point = this.point(evenement);
    this.enCours.set(true);
    this.dernier = point;
    this.ajouter(`M${point.x} ${point.y}`);
  }

  protected continuer(evenement: PointerEvent): void {
    if (!this.enCours() || !this.dernier) return;
    const point = this.point(evenement);
    if (Math.hypot(point.x - this.dernier.x, point.y - this.dernier.y) < PAS_MIN) return;
    this.dernier = point;
    this.ajouter(`L${point.x} ${point.y}`);
  }

  protected terminer(): void {
    this.enCours.set(false);
    this.dernier = null;
  }

  effacer(): void {
    this.trace.set('');
  }

  private ajouter(commande: string): void {
    const suite = this.trace() ? `${this.trace()} ${commande}` : commande;
    // Au-delà de la taille acceptée par le back, on n'enregistre plus de points.
    if (suite.length <= TAILLE_MAX_SIGNATURE) {
      this.trace.set(suite);
    }
  }

  /** Position du pointeur dans le repère 600 × 200, arrondie au dixième. */
  private point(evenement: PointerEvent): { x: number; y: number } {
    const cadre = this.surface().nativeElement.getBoundingClientRect();
    const echelleX = cadre.width ? LARGEUR / cadre.width : 1;
    const echelleY = cadre.height ? HAUTEUR / cadre.height : 1;
    const borne = (v: number, max: number) => Math.round(Math.min(Math.max(v, 0), max) * 10) / 10;
    return {
      x: borne((evenement.clientX - cadre.left) * echelleX, LARGEUR),
      y: borne((evenement.clientY - cadre.top) * echelleY, HAUTEUR),
    };
  }
}
