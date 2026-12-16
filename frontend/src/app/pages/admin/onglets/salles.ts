import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import type { Observable } from 'rxjs';
import {
  LIMITES_SAISIE,
  type PromotionDetaillee,
  type Salle,
  type SalleRequest,
} from '../../../core/api/models';
import { correspond } from '../../../core/texte/recherche';
import { FocusInitial } from '../../../shared/focus/focus-initial';
import { OngletListe } from '../onglet-liste';

/** Salles, avec les promos dont chacune est la salle attitrée. */
@Component({
  selector: 'app-onglet-salles',
  imports: [FocusInitial, ReactiveFormsModule],
  templateUrl: './salles.html',
  styleUrl: '../admin-commun.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OngletSalles extends OngletListe<Salle, SalleRequest> {
  private readonly promotions = signal<readonly PromotionDetaillee[]>([]);
  /** Noms des promos dont la salle est la salle attitrée, par id de salle. */
  protected readonly promosParSalle = computed(() => {
    const parSalle = new Map<number, string[]>();
    for (const promo of this.promotions()) {
      if (promo.salle)
        parSalle.set(promo.salle.id, [...(parSalle.get(promo.salle.id) ?? []), promo.nom]);
    }
    return parSalle;
  });

  protected readonly formulaire = new FormGroup({
    /** Texte saisi (un champ texte renvoie toujours une chaîne), converti en nombre à l'envoi. */
    numero: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.min(1),
        Validators.max(LIMITES_SAISIE.numeroSalleMax),
        Validators.pattern(/^\s*\d+\s*$/),
      ],
    }),
  });

  protected readonly messagesNumero = {
    required: 'Saisissez le numéro de la salle.',
    pattern: 'Un nombre entier, sans lettres.',
    min: `Un numéro entre 1 et ${LIMITES_SAISIE.numeroSalleMax}.`,
    max: `Un numéro entre 1 et ${LIMITES_SAISIE.numeroSalleMax}.`,
  };

  override ngOnInit(): void {
    super.ngOnInit();
    this.chargerPromotions();
  }

  protected override charger(): void {
    super.charger();
    // Après une suppression ou une modification, les salles attitrées ont pu changer.
    if (this.promotions().length > 0) this.chargerPromotions();
  }

  private chargerPromotions(): void {
    this.admin
      .promotions()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (p) => this.promotions.set(p), error: () => this.promotions.set([]) });
  }

  protected lister(): Observable<Salle[]> {
    return this.admin.salles();
  }

  protected creer(valeurs: SalleRequest): Observable<Salle> {
    return this.admin.creerSalle(valeurs);
  }

  protected modifier(salle: Salle, valeurs: SalleRequest): Observable<Salle> {
    return this.admin.modifierSalle(salle.id, valeurs);
  }

  protected supprimerElement(salle: Salle): Observable<void> {
    return this.admin.supprimerSalle(salle.id);
  }

  protected correspond(salle: Salle, recherche: string): boolean {
    return correspond(recherche, salle.numero, ...(this.promosParSalle().get(salle.id) ?? []));
  }

  protected nom(salle: Salle): string {
    return `salle ${salle.numero}`;
  }

  protected remplir(salle: Salle | null): void {
    this.formulaire.setValue({ numero: salle ? String(salle.numero) : '' });
  }

  protected valeurs(): SalleRequest {
    return { numero: Number(this.formulaire.getRawValue().numero.trim()) };
  }
}
