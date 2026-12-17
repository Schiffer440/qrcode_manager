import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
  type AbstractControl,
  type ValidationErrors,
} from '@angular/forms';
import type { Observable } from 'rxjs';
import {
  LIMITES_SAISIE,
  type Cours,
  type CreerCoursRequest,
  type Prof,
  type PromotionDetaillee,
  type Salle,
} from '../../../core/api/models';
import {
  heureParis,
  heureSaisieParis,
  instantParis,
  jourEnLettres,
  jourParis,
} from '../../../core/dates/paris';
import { correspond } from '../../../core/texte/recherche';
import { etatFeuille } from '../../../shared/cours/etat-feuille';
import { FocusInitial } from '../../../shared/focus/focus-initial';
import { OngletListe } from '../onglet-liste';

/** Cours affichés : ceux qui ne sont pas encore finis, ceux qui sont finis, ou tous. */
export type Periode = 'a-venir' | 'passes' | 'tous';

/** Erreur du formulaire quand l'heure de fin n'est pas après l'heure de début (« HH:MM » se comparent comme du texte). */
function finApresDebut(groupe: AbstractControl): ValidationErrors | null {
  const debut = groupe.get('heureDebut')?.value as string;
  const fin = groupe.get('heureFin')?.value as string;
  return debut && fin && fin <= debut ? { finAvantDebut: true } : null;
}

/**
 * Cours (ADR 0013) : l'administration planifie chaque cours (nom, jour, horaires, promo, formateur,
 * salle), le modifie ou le supprime tant que sa feuille n'a pas été ouverte. Le back refuse en 409
 * un créneau déjà pris (salle, formateur ou promo) : son message est affiché tel quel.
 */
@Component({
  selector: 'app-onglet-cours',
  imports: [FocusInitial, ReactiveFormsModule],
  templateUrl: './cours.html',
  styleUrl: '../admin-commun.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OngletCours extends OngletListe<Cours, CreerCoursRequest> {
  protected readonly heure = heureParis;
  protected readonly jourEnLettres = jourEnLettres;
  protected readonly etatFeuille = etatFeuille;

  // ---- Listes proposées dans le formulaire et les filtres ----
  protected readonly promotions = signal<readonly PromotionDetaillee[]>([]);
  protected readonly profs = signal<readonly Prof[]>([]);
  protected readonly salles = signal<readonly Salle[]>([]);

  // ---- Filtres (en plus de la recherche) ----
  protected readonly filtrePeriode = signal<Periode>('a-venir');
  /** Jour (AAAA-MM-JJ) ; s'il est rempli, il remplace la période. */
  protected readonly filtreJour = signal('');
  /** Id de la promo ou du formateur, '' pour tous (valeur d'une option de <select>). */
  protected readonly filtrePromo = signal('');
  protected readonly filtreProf = signal('');

  protected readonly visiblesFiltres = computed(() => {
    const maintenant = Date.now();
    const jour = this.filtreJour();
    const periode = this.filtrePeriode();
    const promo = this.filtrePromo();
    const prof = this.filtreProf();
    const cours = this.visibles().filter(
      (c) =>
        (jour
          ? jourParis(c.debut) === jour
          : periode === 'tous' ||
            (periode === 'a-venir') === new Date(c.fin).getTime() > maintenant) &&
        (promo === '' || c.promotion.id === Number(promo)) &&
        (prof === '' || c.prof.id === Number(prof)),
    );
    // Les cours passés, du plus récent au plus ancien ; sinon dans l'ordre du calendrier (celui du back).
    return !jour && periode === 'passes' ? [...cours].reverse() : cours;
  });

  protected readonly formulaire = new FormGroup(
    {
      nomCours: new FormControl('', {
        nonNullable: true,
        validators: [
          Validators.required,
          Validators.pattern(/\S/),
          Validators.maxLength(LIMITES_SAISIE.tailleMaxNomCours),
        ],
      }),
      /** Jour (AAAA-MM-JJ, champ date) et heures (HH:MM, champs time), lus à Paris. */
      jour: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
      heureDebut: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
      heureFin: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
      /** Ids (valeurs d'options de <select>), '' tant que rien n'est choisi. */
      promotionId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
      profId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
      salleId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    },
    { validators: finApresDebut },
  );

  protected readonly messagesNom = {
    required: 'Saisissez le nom du cours.',
    pattern: 'Saisissez le nom du cours.',
    maxlength: `${LIMITES_SAISIE.tailleMaxNomCours} caractères au plus.`,
  };
  protected readonly messagesJour = { required: 'Choisissez le jour du cours.' };
  protected readonly messagesHeureDebut = { required: "Saisissez l'heure de début." };
  protected readonly messagesHeureFin = { required: "Saisissez l'heure de fin." };
  protected readonly messagesPromo = { required: 'Choisissez la promo.' };
  protected readonly messagesProf = { required: 'Choisissez le formateur.' };
  protected readonly messagesSalle = { required: 'Choisissez la salle.' };

  override ngOnInit(): void {
    super.ngOnInit();
    this.admin
      .promotions()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (p) => this.promotions.set(p), error: () => this.promotions.set([]) });
    this.admin
      .profs()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (p) => this.profs.set(p), error: () => this.profs.set([]) });
    this.admin
      .salles()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (s) => this.salles.set(s), error: () => this.salles.set([]) });

    // La salle attitrée de la promo choisie est proposée, sans remplacer une salle déjà choisie.
    this.formulaire.controls.promotionId.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((id) => {
        const salle = this.promotions().find((p) => p.id === Number(id))?.salle;
        if (salle && this.formulaire.controls.salleId.value === '') {
          this.formulaire.controls.salleId.setValue(String(salle.id));
        }
      });
  }

  /** Message de l'heure de fin : champ vide, puis fin avant le début (erreur du formulaire entier). */
  protected erreurHeureFin(): string | null {
    const erreur = this.erreurChamp('heureFin', this.messagesHeureFin);
    if (erreur) return erreur;
    return this.tentative() && this.formulaire.hasError('finAvantDebut')
      ? "L'heure de fin doit être après l'heure de début."
      : null;
  }

  /** Une feuille ouverte fait du cours une preuve de présence : le back refuse alors toute modification. */
  protected fige(cours: Cours): boolean {
    return cours.emargementOuvertLe !== null;
  }

  protected lister(): Observable<Cours[]> {
    return this.admin.cours();
  }

  protected creer(valeurs: CreerCoursRequest): Observable<Cours> {
    return this.admin.creerCours(valeurs);
  }

  protected modifier(cours: Cours, valeurs: CreerCoursRequest): Observable<Cours> {
    return this.admin.modifierCours(cours.id, valeurs);
  }

  protected supprimerElement(cours: Cours): Observable<void> {
    return this.admin.supprimerCours(cours.id);
  }

  protected correspond(cours: Cours, recherche: string): boolean {
    return correspond(
      recherche,
      cours.nomCours,
      cours.promotion.nom,
      cours.prof.prenom,
      cours.prof.nom,
      cours.salle.numero,
    );
  }

  protected nom(cours: Cours): string {
    return `cours ${cours.nomCours} du ${jourEnLettres(cours.debut)}`;
  }

  /** Création : jour, promo et formateur des filtres proposés. */
  protected remplir(cours: Cours | null): void {
    // Sans événement : la proposition de salle attitrée ne doit pas écraser la salle du cours modifié.
    this.formulaire.setValue(
      {
        nomCours: cours?.nomCours ?? '',
        jour: cours ? jourParis(cours.debut) : this.filtreJour() || jourParis(),
        heureDebut: cours ? heureSaisieParis(cours.debut) : '',
        heureFin: cours ? heureSaisieParis(cours.fin) : '',
        promotionId: cours ? String(cours.promotion.id) : this.filtrePromo(),
        profId: cours ? String(cours.prof.id) : this.filtreProf(),
        salleId: cours ? String(cours.salle.id) : this.salleAttitree(this.filtrePromo()),
      },
      { emitEvent: false },
    );
  }

  protected valeurs(): CreerCoursRequest {
    const v = this.formulaire.getRawValue();
    return {
      nomCours: v.nomCours.trim(),
      debut: instantParis(v.jour, v.heureDebut),
      fin: instantParis(v.jour, v.heureFin),
      promotionId: Number(v.promotionId),
      profId: Number(v.profId),
      salleId: Number(v.salleId),
    };
  }

  /** Id de la salle attitrée de la promo (valeur d'option), ou ''. */
  private salleAttitree(promotionId: string): string {
    const salle = this.promotions().find((p) => p.id === Number(promotionId))?.salle;
    return salle ? String(salle.id) : '';
  }
}
