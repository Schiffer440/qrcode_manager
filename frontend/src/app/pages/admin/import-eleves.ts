import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { AdministrationService } from '../../core/api/administration.service';
import { messageErreur, probleme } from '../../core/api/erreurs';
import {
  IMPORT_MAX_ELEVES,
  LIMITES_SAISIE,
  type EleveImporte,
  type ErreurLigneImport,
  type PromotionDetaillee,
} from '../../core/api/models';
import { pluriel } from '../../core/texte/pluriel';
import { FocusInitial } from '../../shared/focus/focus-initial';
import { csvIdentifiants, csvModeleImport, telecharger } from './fichiers-csv';

/** Taille maximale acceptée par le back (spring.servlet.multipart.max-file-size). */
export const IMPORT_TAILLE_MAX_OCTETS = LIMITES_SAISIE.tailleMaxFichierImportOctets;

type Resultat =
  | null
  | { type: 'importe'; eleves: readonly EleveImporte[] }
  | { type: 'refuse'; message: string; lignes: readonly ErreurLigneImport[] }
  | { type: 'erreur'; message: string };

/**
 * Import d'une promo entière depuis un fichier CSV (nom, prénom, mail), tout ou rien (ADR 0012).
 * Les mots de passe provisoires générés par le back ne sont affichés qu'ici, une seule fois.
 */
@Component({
  selector: 'app-import-eleves',
  imports: [FocusInitial, FormsModule],
  templateUrl: './import-eleves.html',
  styleUrls: ['./admin-commun.scss', './import-eleves.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ImportEleves {
  private readonly admin = inject(AdministrationService);
  private readonly destroyRef = inject(DestroyRef);

  readonly promotions = input.required<readonly PromotionDetaillee[]>();
  /** Promo proposée au départ (celle du filtre de la liste). */
  readonly promotionInitiale = input<number | null>(null);
  /** Émis après un import réussi, pour recharger la liste. */
  readonly importe = output<void>();

  protected readonly max = IMPORT_MAX_ELEVES;
  protected readonly pluriel = pluriel;
  protected readonly promotionId = signal<number | null>(null);
  protected readonly fichier = signal<File | null>(null);
  protected readonly tentative = signal(false);
  protected readonly envoiEnCours = signal(false);
  protected readonly resultat = signal<Resultat>(null);

  protected promotionChoisie(): number | null {
    return this.promotionId() ?? this.promotionInitiale();
  }

  protected erreurPromo(): string | null {
    return this.tentative() && this.promotionChoisie() === null
      ? 'Choisissez la promo des élèves.'
      : null;
  }

  protected erreurFichier(): string | null {
    if (!this.tentative()) return null;
    const fichier = this.fichier();
    if (!fichier) return 'Choisissez un fichier CSV.';
    if (fichier.size > IMPORT_TAILLE_MAX_OCTETS) return 'Fichier trop volumineux (256 Ko au plus).';
    return null;
  }

  protected choisirFichier(evenement: Event): void {
    this.fichier.set((evenement.target as HTMLInputElement).files?.[0] ?? null);
    this.resultat.set(null);
  }

  protected importer(): void {
    if (this.envoiEnCours()) return;
    this.tentative.set(true);
    this.resultat.set(null);
    const promotionId = this.promotionChoisie();
    const fichier = this.fichier();
    if (promotionId === null || !fichier || this.erreurFichier()) return;

    this.envoiEnCours.set(true);
    this.admin
      .importerEleves(promotionId, fichier)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (eleves) => {
          this.envoiEnCours.set(false);
          this.tentative.set(false);
          this.resultat.set({ type: 'importe', eleves });
          this.importe.emit();
        },
        error: (erreur: unknown) => {
          this.envoiEnCours.set(false);
          const lignes = probleme(erreur)?.lignes;
          this.resultat.set(
            lignes?.length
              ? { type: 'refuse', message: messageErreur(erreur, 'Fichier refusé.'), lignes }
              : { type: 'erreur', message: messageErreur(erreur, "L'import a échoué.") },
          );
        },
      });
  }

  protected telechargerIdentifiants(eleves: readonly EleveImporte[]): void {
    const promo = eleves[0]?.promotion.nom ?? 'promo';
    telecharger(
      `identifiants-${promo.replace(/[^\p{L}\p{N}]+/gu, '-')}.csv`,
      csvIdentifiants(eleves),
    );
  }

  protected telechargerModele(): void {
    telecharger('modele-import-eleves.csv', csvModeleImport());
  }
}
