import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { map, type Observable } from 'rxjs';
import type {
  CreerEleveRequest,
  Eleve,
  ModifierEleveRequest,
  PromotionDetaillee,
} from '../../../core/api/models';
import { correspond } from '../../../core/texte/recherche';
import { FocusInitial } from '../../../shared/focus/focus-initial';
import { ChampsPersonne, type ChampPersonne } from '../champs-personne';
import { ImportEleves } from '../import-eleves';
import { OngletListe } from '../onglet-liste';
import {
  champsPersonne,
  exigerMotDePasse,
  genererMotDePasse,
  MESSAGES_PERSONNE,
} from '../personne';

/**
 * Élèves : liste filtrable par promo (filtre gardé dans l'adresse, ?promo=), création, modification
 * (dont le changement de promo), suppression, et import d'une promo entière depuis un CSV.
 */
@Component({
  selector: 'app-onglet-eleves',
  imports: [ChampsPersonne, FocusInitial, ImportEleves, ReactiveFormsModule],
  templateUrl: './eleves.html',
  styleUrl: '../admin-commun.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OngletEleves extends OngletListe<Eleve, CreerEleveRequest | ModifierEleveRequest> {
  private readonly route = inject(ActivatedRoute);
  private readonly navigation = inject(Router);

  protected readonly promotions = signal<readonly PromotionDetaillee[]>([]);
  /** Promo filtrée, lue dans l'adresse (?promo=1) ; null pour toutes. */
  protected readonly filtrePromo = toSignal(
    this.route.queryParamMap.pipe(
      map((params) => {
        const id = Number(params.get('promo'));
        return Number.isInteger(id) && id > 0 ? id : null;
      }),
    ),
    { initialValue: null },
  );
  protected readonly visiblesFiltres = computed(() => {
    const promo = this.filtrePromo();
    return this.visibles().filter((e) => promo === null || e.promotion.id === promo);
  });

  protected readonly formulaire = new FormGroup({
    ...champsPersonne(),
    /** Id de la promo (valeur d'une option de <select>), '' tant qu'aucune n'est choisie. */
    promotionId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });
  protected readonly erreurPersonne = (champ: ChampPersonne) =>
    this.erreurChamp(champ, MESSAGES_PERSONNE[champ]);
  protected readonly messagesPromo = { required: 'Choisissez la promo de l’élève.' };

  override ngOnInit(): void {
    super.ngOnInit();
    this.chargerPromotions();
  }

  protected chargerPromotions(): void {
    this.admin
      .promotions()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (p) => this.promotions.set(p), error: () => this.promotions.set([]) });
  }

  /** Change le filtre en gardant l'adresse à jour, sans ajouter d'entrée à l'historique. */
  protected filtrer(valeur: string): void {
    void this.navigation.navigate([], {
      relativeTo: this.route,
      queryParams: { promo: valeur === '' ? null : valeur },
      replaceUrl: true,
    });
  }

  /** Après un import : liste et effectifs des promos rechargés. */
  protected apresImport(): void {
    this.charger();
    this.chargerPromotions();
  }

  protected lister(): Observable<Eleve[]> {
    return this.admin.eleves();
  }

  protected creer(valeurs: CreerEleveRequest | ModifierEleveRequest): Observable<Eleve> {
    return this.admin.creerEleve(valeurs as CreerEleveRequest);
  }

  protected modifier(
    eleve: Eleve,
    valeurs: CreerEleveRequest | ModifierEleveRequest,
  ): Observable<Eleve> {
    return this.admin.modifierEleve(eleve.id, valeurs as ModifierEleveRequest);
  }

  protected supprimerElement(eleve: Eleve): Observable<void> {
    return this.admin.supprimerEleve(eleve.id);
  }

  protected correspond(eleve: Eleve, recherche: string): boolean {
    return correspond(recherche, eleve.prenom, eleve.nom, eleve.mail, eleve.promotion.nom);
  }

  protected nom(eleve: Eleve): string {
    return `${eleve.prenom} ${eleve.nom}`;
  }

  protected remplir(eleve: Eleve | null): void {
    exigerMotDePasse(this.formulaire.controls.motDePasse, eleve === null);
    // Création : la promo du filtre est proposée.
    const promo = eleve?.promotion.id ?? this.filtrePromo();
    this.formulaire.setValue({
      nom: eleve?.nom ?? '',
      prenom: eleve?.prenom ?? '',
      mail: eleve?.mail ?? '',
      motDePasse: '',
      promotionId: promo === null ? '' : String(promo),
    });
  }

  protected valeurs(): CreerEleveRequest | ModifierEleveRequest {
    const v = this.formulaire.getRawValue();
    return {
      nom: v.nom.trim(),
      prenom: v.prenom.trim(),
      mail: v.mail.trim(),
      motDePasse: v.motDePasse === '' ? null : v.motDePasse,
      promotionId: Number(v.promotionId),
    } as CreerEleveRequest | ModifierEleveRequest;
  }

  protected generer(): void {
    this.formulaire.controls.motDePasse.setValue(genererMotDePasse());
  }
}
