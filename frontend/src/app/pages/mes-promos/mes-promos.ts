import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { statut } from '../../core/api/erreurs';
import { EspaceFormateurService } from '../../core/api/espace-formateur.service';
import type { ElevePromo, PromotionDetaillee } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { pluriel } from '../../core/texte/pluriel';
import { Entete } from '../../shared/entete/entete';

type ElevesDUnePromo = 'chargement' | 'erreur' | readonly ElevePromo[];

/**
 * Espace du formateur, en lecture (lot 5, ADR 0012) : les promos de ses cours et leurs élèves.
 * Les élèves d'une promo ne sont chargés qu'à la première ouverture, puis gardés.
 * Le back ne renvoie que les promos du formateur connecté (403 sur celles des autres).
 */
@Component({
  selector: 'app-mes-promos',
  imports: [Entete],
  templateUrl: './mes-promos.html',
  styleUrl: './mes-promos.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MesPromosPage {
  private readonly espace = inject(EspaceFormateurService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly pluriel = pluriel;
  protected readonly etat = signal<'chargement' | 'erreur' | 'pret'>('chargement');
  protected readonly promotions = signal<readonly PromotionDetaillee[]>([]);
  /** Promos dépliées. */
  protected readonly ouvertes = signal<ReadonlySet<number>>(new Set());
  protected readonly eleves = signal<ReadonlyMap<number, ElevesDUnePromo>>(new Map());

  constructor() {
    this.charger();
  }

  protected charger(): void {
    this.etat.set('chargement');
    this.espace
      .mesPromotions()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (promotions) => {
          this.promotions.set(promotions);
          this.etat.set('pret');
        },
        error: (erreur: unknown) => {
          if (!this.sessionExpiree(erreur)) this.etat.set('erreur');
        },
      });
  }

  protected basculer(promo: PromotionDetaillee): void {
    const ouverte = this.ouvertes().has(promo.id);
    this.ouvertes.update((ids) => {
      const suite = new Set(ids);
      if (ouverte) suite.delete(promo.id);
      else suite.add(promo.id);
      return suite;
    });
    const deja = this.eleves().get(promo.id);
    if (!ouverte && (deja === undefined || deja === 'erreur')) this.chargerEleves(promo.id);
  }

  protected chargerEleves(promotionId: number): void {
    this.definirEleves(promotionId, 'chargement');
    this.espace
      .eleves(promotionId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (eleves) => this.definirEleves(promotionId, eleves),
        error: (erreur: unknown) => {
          if (!this.sessionExpiree(erreur)) this.definirEleves(promotionId, 'erreur');
        },
      });
  }

  /** La liste chargée, ou null pendant le chargement ou après une erreur. */
  protected liste(etat: ElevesDUnePromo | undefined): readonly ElevePromo[] | null {
    return Array.isArray(etat) ? etat : null;
  }

  private definirEleves(promotionId: number, valeur: ElevesDUnePromo): void {
    this.eleves.update((avant) => new Map(avant).set(promotionId, valeur));
  }

  private sessionExpiree(erreur: unknown): boolean {
    if (statut(erreur) === 401) {
      this.auth.deconnecter();
      void this.router.navigateByUrl('/connexion');
      return true;
    }
    return false;
  }
}
