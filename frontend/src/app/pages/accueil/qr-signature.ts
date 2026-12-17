import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  DOCUMENT,
  inject,
  input,
  OnInit,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, exhaustMap, interval, map, of, startWith, Subject, takeUntil } from 'rxjs';
import { EmargementService } from '../../core/api/emargement.service';
import { QrCode } from '../../shared/qr-code/qr-code';

/** Le QR code change toutes les 10 s (ADR 0016) : même durée que la fenêtre du back. */
export const INTERVALLE_QR_MS = 10_000;

/** Route publique du front ouverte par le téléphone qui scanne (pages/scan). */
export const CHEMIN_SCAN = 'scan';

type EtatQr =
  | { etat: 'chargement' }
  | { etat: 'pret'; url: string }
  /** Le back ne délivre plus de jeton (409) : signature faite, ou feuille fermée entre-temps. */
  | { etat: 'termine' }
  | { etat: 'erreur' };

/**
 * QR code de la fenêtre de signature : il mène le téléphone de l'élève à la page de signature,
 * après connexion. Un nouveau jeton est demandé toutes les 10 s ; une photo du QR transmise à
 * quelqu'un d'autre ne sert donc plus au bout de 20 s, et ne sert de toute façon qu'à cet élève.
 */
@Component({
  selector: 'app-qr-signature',
  imports: [QrCode],
  template: `
    <div class="qr-signature">
      @switch (qr().etat) {
        @case ('chargement') {
          <p class="qr-signature__message">Préparation du QR code…</p>
        }
        @case ('termine') {
          <p class="qr-signature__message">Ce QR code n'est plus valable.</p>
        }
        @case ('erreur') {
          <p class="qr-signature__message">
            Le QR code n'a pas pu être chargé. Nouvel essai dans quelques secondes, ou signez sur
            cet ordinateur.
          </p>
        }
      }
      @if (qr(); as q) {
        @if (q.etat === 'pret') {
          <app-qr-code
            class="qr-signature__code"
            [texte]="q.url"
            libelle="QR code à scanner avec l'appareil photo de votre téléphone"
          />
        }
      }
    </div>
    <p class="qr-signature__rythme">Le QR code change toutes les 10 secondes.</p>
  `,
  styleUrl: './qr-signature.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class QrSignaturePanneau implements OnInit {
  private readonly emargement = inject(EmargementService);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  readonly coursId = input.required<number>();

  protected readonly qr = signal<EtatQr>({ etat: 'chargement' });

  /** Dans ngOnInit, pas dans le constructeur : l'id du cours (entrée) n'y est pas encore connu. */
  ngOnInit(): void {
    const fin = new Subject<void>();
    // Premier jeton tout de suite (pas après un tour de minuterie), puis un nouveau toutes les 10 s.
    interval(INTERVALLE_QR_MS)
      .pipe(
        startWith(-1),
        // Pas de nouvelle requête tant que la précédente n'a pas répondu.
        exhaustMap(() =>
          this.emargement.qrSignature(this.coursId()).pipe(
            map(({ jeton }): EtatQr => ({ etat: 'pret', url: this.urlDeScan(jeton) })),
            catchError((erreur: unknown) =>
              of<EtatQr>(
                erreur instanceof HttpErrorResponse && erreur.status === 409
                  ? { etat: 'termine' }
                  : { etat: 'erreur' },
              ),
            ),
          ),
        ),
        takeUntil(fin),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((etat) => {
        this.qr.set(etat);
        // Plus de signature attendue : inutile de redemander un jeton (l'accueil ferme la fenêtre).
        if (etat.etat === 'termine') fin.next();
      });
  }

  /** URL absolue de la page de scan, sur le même site que celui affiché (local, déployé…). */
  private urlDeScan(jeton: string): string {
    const url = new URL(CHEMIN_SCAN, this.document.baseURI);
    url.searchParams.set('jeton', jeton);
    return url.href;
  }
}
