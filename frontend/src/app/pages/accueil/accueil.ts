import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, exhaustMap, of, timer } from 'rxjs';
import { CoursService } from '../../core/api/cours.service';
import { EmargementService } from '../../core/api/emargement.service';
import type { Compte, Cours, DemandeSignature, LigneEmargement } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { heureParis, jourEnLettres, jourParis } from '../../core/dates/paris';
import { MODE_DEMO } from '../../demo/mode-demo';
import { etatFeuille } from '../../shared/cours/etat-feuille';
import { Entete } from '../../shared/entete/entete';
import { ONGLETS_ADMIN } from '../admin/onglets-admin';
import { FenetreSignature } from './fenetre-signature';

/** Fréquence à laquelle l'accueil de l'élève vérifie si une signature est attendue. */
export const INTERVALLE_DEMANDES_MS = 5_000;

type ChargementCours =
  { etat: 'chargement' } | { etat: 'erreur' } | { etat: 'pret'; cours: readonly Cours[] };

/**
 * Accueil après connexion : salutation et cours du jour.
 * - Formateur : chaque cours mène à sa feuille d'émargement ; en mode démo, création d'un cours de test.
 * - Élève : la fenêtre de signature s'ouvre quand le formateur demande les signatures (ADR 0009) ;
 *   sur ordinateur, elle propose d'abord un QR code pour signer sur son téléphone (ADR 0016).
 */
@Component({
  selector: 'app-accueil',
  imports: [Entete, FenetreSignature, RouterLink],
  templateUrl: './accueil.html',
  styleUrl: './accueil.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AccueilPage {
  private readonly auth = inject(AuthService);
  private readonly coursService = inject(CoursService);
  private readonly emargement = inject(EmargementService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly demo = inject(MODE_DEMO);

  /**
   * Compte lu une fois à l'ouverture (garanti par connecteGuard). Pas de lecture réactive :
   * à la déconnexion, le compte passe à null avant que la navigation ne détruise la page.
   */
  protected readonly compte: Compte = this.auth.compte()!;
  protected readonly aujourdhui = jourEnLettres();
  protected readonly heure = heureParis;
  protected readonly etatFeuille = etatFeuille;
  /** Administration : accès direct à chaque rubrique depuis l'accueil. */
  protected readonly ongletsAdmin = ONGLETS_ADMIN;

  /** Seuls formateurs et étudiants ont des cours (GET /api/cours refuse l'administration). */
  protected readonly aDesCours = this.compte.role !== 'ADMIN';
  protected readonly chargement = signal<ChargementCours>({ etat: 'chargement' });

  // ---- Formateur : cours de test (mode démo) ----
  protected readonly creationEnCours = signal(false);
  protected readonly erreurCreation = signal<string | null>(null);

  // ---- Élève : signatures attendues ----
  protected readonly demandes = signal<readonly DemandeSignature[]>([]);
  /** Cours dont l'élève a fermé la fenêtre (« Plus tard ») : rappel sur la page, sans fenêtre. */
  private readonly reportees = signal<ReadonlySet<number>>(new Set());
  protected readonly demandeOuverte = computed(
    () => this.demandes().find((d) => !this.reportees().has(d.cours.id)) ?? null,
  );
  protected readonly demandesReportees = computed(() =>
    this.demandes().filter((d) => this.reportees().has(d.cours.id)),
  );
  protected readonly confirmation = signal<string | null>(null);

  constructor() {
    if (this.aDesCours) {
      this.chargerCours();
    }
    if (this.compte.role === 'ETUDIANT') {
      this.surveillerDemandes();
    }
  }

  protected chargerCours(): void {
    this.chargement.set({ etat: 'chargement' });
    this.coursService
      .duJour(jourParis())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (cours) => this.chargement.set({ etat: 'pret', cours }),
        error: (erreur: unknown) => {
          if (this.sessionExpiree(erreur)) return;
          this.chargement.set({ etat: 'erreur' });
        },
      });
  }

  /** Mode démo : crée un cours qui commence maintenant (dans la base de démo), puis ouvre sa feuille. */
  protected creerCoursDeTest(): void {
    if (!this.demo || this.creationEnCours()) return;
    this.creationEnCours.set(true);
    this.erreurCreation.set(null);
    try {
      const id = this.demo.creerCoursDeTest(this.compte);
      void this.router.navigate(['/cours', id]);
    } catch {
      this.creationEnCours.set(false);
      this.erreurCreation.set("Le cours de test n'a pas pu être créé.");
    }
  }

  protected signee(demande: DemandeSignature, ligne: LigneEmargement): void {
    this.demandes.update((liste) => liste.filter((d) => d.cours.id !== demande.cours.id));
    this.confirmer(demande.cours.nomCours, ligne.signeLe);
  }

  private confirmer(nomCours: string, signeLe: string | null): void {
    const a = signeLe ? ` à ${heureParis(signeLe)}` : '';
    this.confirmation.set(`Signature enregistrée pour ${nomCours}${a}.`);
  }

  /**
   * Des demandes ont disparu sans signature sur cette page : l'élève a peut-être signé sur son
   * téléphone (QR code, ADR 0016), ou le formateur a fermé la feuille. L'historique le dit.
   */
  private confirmerSignaturesAilleurs(disparues: readonly DemandeSignature[]): void {
    this.emargement
      .mesEmargements()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (historique) => {
          for (const demande of disparues) {
            const emargement = historique.find((e) => e.cours.id === demande.cours.id);
            if (emargement?.signeLe) this.confirmer(demande.cours.nomCours, emargement.signeLe);
          }
        },
        // Confirmation de confort : un échec ne mérite pas d'alerter l'élève.
        error: () => undefined,
      });
  }

  protected reporter(demande: DemandeSignature): void {
    this.reportees.update((ids) => new Set(ids).add(demande.cours.id));
  }

  protected signerMaintenant(demande: DemandeSignature): void {
    this.reportees.update((ids) => {
      const suite = new Set(ids);
      suite.delete(demande.cours.id);
      return suite;
    });
  }

  /** Interroge l'API toutes les 5 s : la fenêtre s'ouvre dès que le formateur demande les signatures. */
  private surveillerDemandes(): void {
    timer(0, INTERVALLE_DEMANDES_MS)
      .pipe(
        // Pas de nouvelle requête tant que la précédente n'a pas répondu.
        exhaustMap(() =>
          this.emargement.demandesSignature().pipe(
            catchError((erreur: unknown) => {
              this.sessionExpiree(erreur);
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((demandes) => {
        if (!demandes) return;
        const disparues = this.demandes().filter(
          (d) => !demandes.some((nouvelle) => nouvelle.cours.id === d.cours.id),
        );
        this.demandes.set(demandes);
        if (disparues.length > 0) this.confirmerSignaturesAilleurs(disparues);
      });
  }

  /** Session expirée pendant la visite : retour à la connexion. */
  private sessionExpiree(erreur: unknown): boolean {
    if (erreur instanceof HttpErrorResponse && erreur.status === 401) {
      this.auth.deconnecter();
      void this.router.navigateByUrl('/connexion');
      return true;
    }
    return false;
  }
}
