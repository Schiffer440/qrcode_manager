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
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, exhaustMap, filter, interval, of } from 'rxjs';
import { EmargementService } from '../../core/api/emargement.service';
import type { Cours, LigneEmargement, ProblemDetail } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { heureParis, jourEnLettres } from '../../core/dates/paris';
import { Entete } from '../../shared/entete/entete';
import { ApercuSignature } from '../../shared/zone-signature/apercu-signature';

/** Fréquence du suivi des signatures en direct. */
export const INTERVALLE_SUIVI_MS = 3_000;

/** Étape de la feuille, dans l'ordre du déroulé (ADR 0009). */
export type EtapeFeuille = 'fermee' | 'pointage' | 'signature' | 'validee';

export function etapeFeuille(cours: Cours): EtapeFeuille {
  if (cours.feuilleValideeLe) return 'validee';
  if (!cours.emargementOuvert) return 'fermee';
  return cours.signatureDemandeeLe ? 'signature' : 'pointage';
}

/** « 1 élève », « 2 élèves » : accord en nombre des messages. */
export function pluriel(nombre: number, singulier: string, plurielForme = `${singulier}s`): string {
  return `${nombre} ${nombre > 1 ? plurielForme : singulier}`;
}

/** Message d'une erreur d'API : le détail renvoyé par le back (problem details), sinon un message générique. */
function messageErreur(erreur: unknown, parDefaut: string): string {
  if (erreur instanceof HttpErrorResponse && erreur.status > 0) {
    const corps = erreur.error as Partial<ProblemDetail> | null;
    return corps?.detail ?? corps?.title ?? parDefaut;
  }
  return 'Le serveur ne répond pas. Vérifiez votre connexion internet puis réessayez.';
}

type Chargement = { etat: 'chargement' } | { etat: 'erreur'; message: string } | { etat: 'pret' };

/**
 * Feuille d'émargement d'un cours, côté formateur : ouvrir, pointer les présents, demander les
 * signatures, les suivre en direct, puis valider. Les droits sont vérifiés par le back (403
 * si le cours n'est pas celui du formateur) ; cette page ne fait qu'afficher ses réponses.
 */
@Component({
  selector: 'app-feuille',
  imports: [ApercuSignature, Entete, RouterLink],
  templateUrl: './feuille.html',
  styleUrl: './feuille.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FeuillePage {
  private readonly emargement = inject(EmargementService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly coursId = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  protected readonly heure = heureParis;
  protected readonly jour = jourEnLettres;
  protected readonly pluriel = pluriel;

  protected readonly chargement = signal<Chargement>({ etat: 'chargement' });
  protected readonly cours = signal<Cours | null>(null);
  protected readonly lignes = signal<readonly LigneEmargement[]>([]);
  protected readonly etape = computed(() => {
    const cours = this.cours();
    return cours ? etapeFeuille(cours) : null;
  });

  protected readonly presents = computed(() => this.lignes().filter((l) => l.statut === 'PRESENT'));
  protected readonly signatures = computed(() => this.lignes().filter((l) => l.signeLe));
  protected readonly presentsNonSignes = computed(() => this.presents().filter((l) => !l.signeLe));
  /** Avertissement avant validation : qui, noté présent, n'a pas signé et passera absent. */
  protected readonly avertissementValidation = computed(() => {
    const nonSignes = this.presentsNonSignes();
    if (nonSignes.length === 0) return null;
    const noms = nonSignes.map((l) => `${l.etudiant.prenom} ${l.etudiant.nom}`).join(', ');
    return nonSignes.length === 1
      ? `1 élève présent n’a pas signé : ${noms}. Il sera noté absent.`
      : `${nonSignes.length} élèves présents n’ont pas signé : ${noms}. Ils seront notés absents.`;
  });
  /** « 2 présents sur 3 élèves, 1 signature » : annoncé aux lecteurs d'écran à chaque changement. */
  protected readonly resume = computed(() => {
    const base = `${pluriel(this.presents().length, 'présent')} sur ${pluriel(this.lignes().length, 'élève')}`;
    return this.etape() === 'pointage'
      ? base
      : `${base}, ${pluriel(this.signatures().length, 'signature')}`;
  });

  /** Lignes dont le pointage est en cours d'envoi (case désactivée pendant ce temps). */
  protected readonly pointagesEnCours = signal<ReadonlySet<number>>(new Set());
  protected readonly actionEnCours = signal(false);
  /**
   * Une action (demande, validation) attend la fin des pointages en cours d'envoi, et inversement :
   * sinon « Demander la signature » cliqué juste après une case peut partir avant le pointage,
   * et le back répond qu'aucun élève n'est présent alors que la case paraît cochée.
   */
  protected readonly occupe = computed(
    () => this.actionEnCours() || this.pointagesEnCours().size > 0,
  );
  protected readonly erreur = signal<string | null>(null);
  protected readonly confirmationValidation = signal(false);

  /** Incrémenté à chaque modification locale : une réponse de suivi partie avant est ignorée. */
  private version = 0;

  constructor() {
    this.charger();
    this.suivreSignatures();
  }

  protected charger(): void {
    this.chargement.set({ etat: 'chargement' });
    this.emargement
      .cours(this.coursId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (cours) => {
          this.cours.set(cours);
          if (cours.emargementOuvertLe) {
            this.chargerFeuille();
          } else {
            this.chargement.set({ etat: 'pret' });
          }
        },
        error: (erreur: unknown) => this.echecChargement(erreur),
      });
  }

  protected ouvrir(): void {
    this.action(this.emargement.ouvrir(this.coursId), "La feuille n'a pas pu être ouverte.", () =>
      this.chargerFeuille(),
    );
  }

  protected demanderSignatures(): void {
    this.action(
      this.emargement.demanderSignatures(this.coursId),
      "La demande de signature n'a pas pu être envoyée.",
    );
  }

  protected valider(): void {
    this.action(
      this.emargement.valider(this.coursId),
      "La feuille n'a pas pu être validée.",
      () => {
        this.confirmationValidation.set(false);
        this.chargerFeuille();
      },
    );
  }

  protected pointer(ligne: LigneEmargement, present: boolean): void {
    this.version++;
    this.erreur.set(null);
    this.pointagesEnCours.update((ids) => new Set(ids).add(ligne.id));
    this.emargement.pointer(ligne.id, present ? 'PRESENT' : 'ABSENT').subscribe({
      next: (miseAJour) => {
        this.version++;
        this.terminerPointage(ligne.id);
        this.lignes.update((lignes) => lignes.map((l) => (l.id === miseAJour.id ? miseAJour : l)));
      },
      error: (erreur: unknown) => {
        this.terminerPointage(ligne.id);
        this.erreur.set(messageErreur(erreur, "Le pointage n'a pas été enregistré."));
        // La case doit refléter l'état réel enregistré par le back.
        this.chargerFeuille();
      },
    });
  }

  private terminerPointage(ligneId: number): void {
    this.pointagesEnCours.update((ids) => {
      const suite = new Set(ids);
      suite.delete(ligneId);
      return suite;
    });
  }

  private action(
    requete: ReturnType<EmargementService['ouvrir']>,
    parDefaut: string,
    ensuite?: () => void,
  ): void {
    if (this.occupe()) return;
    this.version++;
    this.actionEnCours.set(true);
    this.erreur.set(null);
    requete.subscribe({
      next: (cours) => {
        this.actionEnCours.set(false);
        this.cours.set(cours);
        ensuite?.();
      },
      error: (erreur: unknown) => {
        this.actionEnCours.set(false);
        this.erreur.set(messageErreur(erreur, parDefaut));
      },
    });
  }

  private chargerFeuille(): void {
    const version = this.version;
    this.emargement
      .feuille(this.coursId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (lignes) => {
          if (version === this.version || this.chargement().etat !== 'pret') {
            this.lignes.set(lignes);
          }
          this.chargement.set({ etat: 'pret' });
        },
        error: (erreur: unknown) => this.echecChargement(erreur),
      });
  }

  /** Pendant la signature : relit la feuille toutes les 3 s pour voir les signatures arriver. */
  private suivreSignatures(): void {
    interval(INTERVALLE_SUIVI_MS)
      .pipe(
        filter(
          () =>
            this.etape() === 'signature' &&
            this.pointagesEnCours().size === 0 &&
            !this.actionEnCours(),
        ),
        exhaustMap(() => {
          const version = this.version;
          return this.emargement.feuille(this.coursId).pipe(
            catchError(() => of(null)),
            filter(
              (lignes): lignes is LigneEmargement[] => lignes !== null && version === this.version,
            ),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((lignes) => this.lignes.set(lignes));
  }

  private echecChargement(erreur: unknown): void {
    const status = erreur instanceof HttpErrorResponse ? erreur.status : 0;
    if (status === 401) {
      this.auth.deconnecter();
      void this.router.navigateByUrl('/connexion');
      return;
    }
    const message =
      status === 403
        ? "Cette feuille d'émargement n'est pas accessible : ce cours n'est pas le vôtre."
        : status === 404
          ? "Ce cours n'existe pas."
          : "La feuille d'émargement n'a pas pu être chargée.";
    this.chargement.set({ etat: 'erreur', message });
  }
}
