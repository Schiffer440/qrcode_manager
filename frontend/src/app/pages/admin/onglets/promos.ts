import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import type { Observable } from 'rxjs';
import {
  LIMITES_SAISIE,
  type PromotionDetaillee,
  type PromotionRequest,
  type Salle,
} from '../../../core/api/models';
import { pluriel } from '../../../core/texte/pluriel';
import { correspond } from '../../../core/texte/recherche';
import { FocusInitial } from '../../../shared/focus/focus-initial';
import { OngletListe } from '../onglet-liste';

/** Promos : nom, salle attitrée (la « classe » de la promo) et effectif. */
@Component({
  selector: 'app-onglet-promos',
  imports: [FocusInitial, ReactiveFormsModule, RouterLink],
  templateUrl: './promos.html',
  styleUrl: '../admin-commun.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OngletPromos extends OngletListe<PromotionDetaillee, PromotionRequest> {
  protected readonly pluriel = pluriel;
  /** Salles proposées comme salle attitrée. */
  protected readonly salles = signal<readonly Salle[]>([]);

  protected readonly formulaire = new FormGroup({
    nom: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(LIMITES_SAISIE.tailleMaxNomPromotion),
      ],
    }),
    /** Id de la salle attitrée, '' pour aucune (valeur d'une option de <select>). */
    salleId: new FormControl('', { nonNullable: true }),
  });

  protected readonly messagesNom = {
    required: 'Saisissez le nom de la promo.',
    pattern: 'Saisissez le nom de la promo.',
    maxlength: `${LIMITES_SAISIE.tailleMaxNomPromotion} caractères au plus.`,
  };

  override ngOnInit(): void {
    super.ngOnInit();
    this.admin
      .salles()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (salles) => this.salles.set(salles), error: () => this.salles.set([]) });
  }

  protected lister(): Observable<PromotionDetaillee[]> {
    return this.admin.promotions();
  }

  protected creer(valeurs: PromotionRequest): Observable<PromotionDetaillee> {
    return this.admin.creerPromotion(valeurs);
  }

  protected modifier(promo: PromotionDetaillee, valeurs: PromotionRequest) {
    return this.admin.modifierPromotion(promo.id, valeurs);
  }

  protected supprimerElement(promo: PromotionDetaillee): Observable<void> {
    return this.admin.supprimerPromotion(promo.id);
  }

  protected correspond(promo: PromotionDetaillee, recherche: string): boolean {
    return correspond(recherche, promo.nom, promo.salle?.numero);
  }

  protected nom(promo: PromotionDetaillee): string {
    return `promo ${promo.nom}`;
  }

  protected remplir(promo: PromotionDetaillee | null): void {
    this.formulaire.setValue({
      nom: promo?.nom ?? '',
      salleId: promo?.salle ? String(promo.salle.id) : '',
    });
  }

  protected valeurs(): PromotionRequest {
    const { nom, salleId } = this.formulaire.getRawValue();
    return { nom: nom.trim(), salleId: salleId === '' ? null : Number(salleId) };
  }
}
