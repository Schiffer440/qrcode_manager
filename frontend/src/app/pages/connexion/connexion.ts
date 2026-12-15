import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { PARAM_RETOUR, urlDeRetourSure } from '../../core/auth/guards';
import { LIBELLE_ROLE } from '../../core/auth/roles';
import { MODE_DEMO, type CompteDemo } from '../../demo/mode-demo';

/** Message affiché pour une erreur de l'API de connexion. */
export function messageErreurConnexion(erreur: unknown): string {
  const status = erreur instanceof HttpErrorResponse ? erreur.status : 0;
  if (status === 401) {
    return 'Mail ou mot de passe incorrect.';
  }
  if (status === 429) {
    return 'Trop de tentatives de connexion. Patientez une minute avant de réessayer.';
  }
  if (status === 0) {
    // Aucune réponse HTTP : réseau coupé, serveur arrêté ou injoignable.
    return 'Le serveur ne répond pas. Vérifiez votre connexion internet puis réessayez.';
  }
  // Le serveur a répondu, mais sans pouvoir traiter la connexion (route absente, erreur interne...).
  return 'La connexion est momentanément indisponible. Réessayez dans quelques minutes.';
}

/**
 * Page de connexion, affichée dès l'arrivée sur le site tant qu'on n'est pas connecté.
 * Après connexion : retour à la page demandée (paramètre ?retour=, chemins internes seulement), sinon l'accueil.
 */
@Component({
  selector: 'app-connexion',
  imports: [ReactiveFormsModule],
  templateUrl: './connexion.html',
  styleUrl: './connexion.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConnexionPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  /** Outils de démo (comptes, réinitialisation) : null hors mode mock. */
  protected readonly demo = inject(MODE_DEMO);
  protected readonly donneesReinitialisees = signal(false);
  protected readonly libelleRole = LIBELLE_ROLE;

  protected readonly formulaire = new FormGroup({
    mail: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    motDePasse: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  /** Les erreurs de saisie ne s'affichent qu'après une première tentative, pas pendant la frappe. */
  protected readonly tentative = signal(false);
  protected readonly envoiEnCours = signal(false);
  protected readonly erreurServeur = signal<string | null>(null);
  protected readonly motDePasseVisible = signal(false);

  private readonly champMail = viewChild.required<ElementRef<HTMLInputElement>>('champMail');
  private readonly champMotDePasse =
    viewChild.required<ElementRef<HTMLInputElement>>('champMotDePasse');

  protected erreurMail(): string | null {
    const controle = this.formulaire.controls.mail;
    if (!this.tentative() || controle.valid) return null;
    return controle.hasError('required')
      ? 'Saisissez votre adresse mail.'
      : "Cette adresse mail n'est pas valide.";
  }

  protected erreurMotDePasse(): string | null {
    const controle = this.formulaire.controls.motDePasse;
    return this.tentative() && controle.invalid ? 'Saisissez votre mot de passe.' : null;
  }

  protected basculerMotDePasse(): void {
    this.motDePasseVisible.update((visible) => !visible);
  }

  /** Mode démo : remet cours, pointages et signatures à zéro, dans tous les onglets. */
  protected reinitialiserDemo(): void {
    this.demo?.reinitialiser();
    this.donneesReinitialisees.set(true);
  }

  /** Mode démo : remplit le formulaire avec un compte, sans l'envoyer. */
  protected remplir(compte: CompteDemo): void {
    this.formulaire.setValue({ mail: compte.mail, motDePasse: compte.motDePasse });
    this.erreurServeur.set(null);
    this.champMotDePasse().nativeElement.focus();
  }

  protected seConnecter(): void {
    if (this.envoiEnCours()) return;
    this.tentative.set(true);
    this.erreurServeur.set(null);

    if (this.formulaire.invalid) {
      // Le focus va sur le premier champ en erreur, pour le clavier et les lecteurs d'écran.
      const champ = this.formulaire.controls.mail.invalid
        ? this.champMail()
        : this.champMotDePasse();
      champ.nativeElement.focus();
      return;
    }

    this.envoiEnCours.set(true);
    const { mail, motDePasse } = this.formulaire.getRawValue();
    this.auth.connecter({ mail: mail.trim(), motDePasse }).subscribe({
      next: () => {
        const retour = urlDeRetourSure(this.route.snapshot.queryParamMap.get(PARAM_RETOUR));
        void this.router.navigateByUrl(retour);
      },
      error: (erreur: unknown) => {
        this.envoiEnCours.set(false);
        // Un seul message à la fois : celui du serveur, pas « Saisissez votre mot de passe » en plus.
        this.tentative.set(false);
        this.erreurServeur.set(messageErreurConnexion(erreur));
        // Ne jamais garder un mot de passe refusé dans le champ.
        this.formulaire.controls.motDePasse.reset();
        this.champMotDePasse().nativeElement.focus();
      },
    });
  }
}
