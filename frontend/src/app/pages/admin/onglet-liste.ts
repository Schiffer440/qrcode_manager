import {
  afterNextRender,
  computed,
  DestroyRef,
  Directive,
  inject,
  Injector,
  type OnInit,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import type { AbstractControl, FormGroup } from '@angular/forms';
import { Router } from '@angular/router';
import type { Observable } from 'rxjs';
import { AdministrationService } from '../../core/api/administration.service';
import { champsRefuses, messageErreur, statut } from '../../core/api/erreurs';
import { AuthService } from '../../core/auth/auth.service';

/** Formulaire fermé, en création, ou en modification d'un élément. */
export type Edition<T> = null | { mode: 'creation' } | { mode: 'modification'; element: T };

/**
 * Comportement commun aux onglets de l'administration (ADR 0012) : liste avec recherche,
 * formulaire de création et de modification, suppression confirmée dans la page.
 *
 * Chaque onglet fournit ses appels d'API, son formulaire et ses libellés. Les droits sont
 * vérifiés par le back : cette classe ne fait qu'afficher ses réponses, refus compris
 * (409 d'une suppression impossible, 400 d'un champ refusé).
 *
 * Les messages sont neutres en genre (« Suppression effectuée : Alice Durand. »).
 */
@Directive()
export abstract class OngletListe<T extends { id: number }, Valeurs> implements OnInit {
  protected readonly admin = inject(AdministrationService);
  protected readonly destroyRef = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);

  // ---- Liste ----
  protected readonly elements = signal<readonly T[]>([]);
  protected readonly etat = signal<'chargement' | 'erreur' | 'pret'>('chargement');
  protected readonly recherche = signal('');
  protected readonly visibles = computed(() =>
    this.elements().filter((e) => this.correspond(e, this.recherche())),
  );

  /** Message de réussite, annoncé par les lecteurs d'écran (zone role="status"). */
  protected readonly annonce = signal<string | null>(null);
  /** Erreur d'une action (suppression refusée…), annoncée immédiatement (role="alert"). */
  protected readonly erreurAction = signal<string | null>(null);

  // ---- Suppression ----
  protected readonly aSupprimer = signal<T | null>(null);
  protected readonly suppressionEnCours = signal(false);

  // ---- Formulaire ----
  protected readonly edition = signal<Edition<T>>(null);
  /** Les erreurs de saisie ne s'affichent qu'après une première tentative, pas pendant la frappe. */
  protected readonly tentative = signal(false);
  protected readonly envoiEnCours = signal(false);
  protected readonly erreurFormulaire = signal<string | null>(null);
  /** Champs refusés par le back alors que la saisie semblait valide (règle plus stricte côté serveur). */
  protected readonly champsServeur = signal<ReadonlySet<string>>(new Set());

  protected abstract readonly formulaire: FormGroup;

  protected abstract lister(): Observable<T[]>;
  protected abstract creer(valeurs: Valeurs): Observable<T>;
  protected abstract modifier(element: T, valeurs: Valeurs): Observable<T>;
  protected abstract supprimerElement(element: T): Observable<void>;
  /** Vrai si l'élément correspond à la recherche saisie. */
  protected abstract correspond(element: T, recherche: string): boolean;
  /** Nom de l'élément dans les messages (« Promo B3 Dev », « Salle 204 », « Alice Durand »). */
  protected abstract nom(element: T): string;
  /** Remplit le formulaire : vide pour une création, avec l'élément pour une modification. */
  protected abstract remplir(element: T | null): void;
  /** Valeurs du formulaire, prêtes à envoyer (espaces autour retirés…). */
  protected abstract valeurs(): Valeurs;

  ngOnInit(): void {
    this.charger();
  }

  protected charger(): void {
    this.etat.set('chargement');
    this.lister()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (elements) => {
          this.elements.set(elements);
          this.etat.set('pret');
        },
        error: (erreur: unknown) => {
          if (!this.sessionExpiree(erreur)) this.etat.set('erreur');
        },
      });
  }

  // ---- Formulaire ----

  protected ouvrirCreation(): void {
    this.ouvrir({ mode: 'creation' }, null);
  }

  protected ouvrirModification(element: T): void {
    this.ouvrir({ mode: 'modification', element }, element);
  }

  private ouvrir(edition: Edition<T>, element: T | null): void {
    this.aSupprimer.set(null);
    this.annonce.set(null);
    this.erreurAction.set(null);
    this.erreurFormulaire.set(null);
    this.champsServeur.set(new Set());
    this.tentative.set(false);
    this.formulaire.reset();
    this.remplir(element);
    this.edition.set(edition);
  }

  protected fermer(): void {
    this.edition.set(null);
  }

  protected enregistrer(): void {
    const edition = this.edition();
    if (!edition || this.envoiEnCours()) return;
    this.tentative.set(true);
    this.erreurFormulaire.set(null);
    this.champsServeur.set(new Set());
    if (this.formulaire.invalid) {
      this.focusPremierChampInvalide();
      return;
    }
    this.envoiEnCours.set(true);
    const appel =
      edition.mode === 'creation'
        ? this.creer(this.valeurs())
        : this.modifier(edition.element, this.valeurs());
    appel.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (element) => {
        this.envoiEnCours.set(false);
        this.edition.set(null);
        this.annonce.set(
          edition.mode === 'creation'
            ? `Ajout effectué : ${this.nom(element)}.`
            : `Modifications enregistrées : ${this.nom(element)}.`,
        );
        this.charger();
      },
      error: (erreur: unknown) => {
        this.envoiEnCours.set(false);
        if (this.sessionExpiree(erreur)) return;
        const refuses = champsRefuses(erreur);
        this.champsServeur.set(refuses);
        this.erreurFormulaire.set(
          refuses.size > 0
            ? 'Certains champs ont été refusés : corrigez-les puis enregistrez à nouveau.'
            : messageErreur(erreur, "L'enregistrement a échoué."),
        );
        if (refuses.size > 0) this.focusPremierChampInvalide();
      },
    });
  }

  /**
   * Message d'erreur d'un champ, ou null. `messages` donne le texte de chaque erreur de validation
   * (required, maxlength…) ; un champ refusé par le serveur reçoit un message générique.
   */
  protected erreurChamp(nom: string, messages: Readonly<Record<string, string>>): string | null {
    if (!this.tentative()) return null;
    const controle: AbstractControl | null = this.formulaire.get(nom);
    for (const [cle, message] of Object.entries(messages)) {
      if (controle?.hasError(cle)) return message;
    }
    return this.champsServeur().has(nom)
      ? 'Valeur refusée par le serveur : vérifiez ce champ.'
      : null;
  }

  /** Le focus va sur le premier champ en erreur, pour le clavier et les lecteurs d'écran. */
  private focusPremierChampInvalide(): void {
    afterNextRender(
      () => document.querySelector<HTMLElement>('.formulaire [aria-invalid="true"]')?.focus(),
      { injector: this.injector },
    );
  }

  // ---- Suppression ----

  protected demanderSuppression(element: T): void {
    this.edition.set(null);
    this.annonce.set(null);
    this.erreurAction.set(null);
    this.aSupprimer.set(element);
  }

  protected annulerSuppression(): void {
    this.aSupprimer.set(null);
  }

  protected confirmerSuppression(): void {
    const element = this.aSupprimer();
    if (!element || this.suppressionEnCours()) return;
    this.suppressionEnCours.set(true);
    this.supprimerElement(element)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.suppressionEnCours.set(false);
          this.aSupprimer.set(null);
          this.annonce.set(`Suppression effectuée : ${this.nom(element)}.`);
          this.elements.update((liste) => liste.filter((e) => e.id !== element.id));
        },
        error: (erreur: unknown) => {
          this.suppressionEnCours.set(false);
          this.aSupprimer.set(null);
          if (this.sessionExpiree(erreur)) return;
          this.erreurAction.set(messageErreur(erreur, 'La suppression a échoué.'));
        },
      });
  }

  /** Session expirée pendant la visite : retour à la connexion. */
  protected sessionExpiree(erreur: unknown): boolean {
    if (statut(erreur) === 401) {
      this.auth.deconnecter();
      void this.router.navigateByUrl('/connexion');
      return true;
    }
    return false;
  }
}
