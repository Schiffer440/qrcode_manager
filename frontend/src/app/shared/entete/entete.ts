import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import type { Compte } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { LIBELLE_ROLE } from '../../core/auth/roles';

/** En-tête des pages connectées : nom de l'application (lien vers l'accueil), compte, déconnexion. */
@Component({
  selector: 'app-entete',
  imports: [RouterLink],
  template: `
    <header class="entete">
      <a class="marque entete__marque" routerLink="/">Émargement</a>
      <div class="entete__compte">
        <p>
          <span class="entete__nom">{{ compte.prenom }} {{ compte.nom }}</span>
          <span class="entete__role">{{ libelleRole[compte.role] }}</span>
        </p>
        <button type="button" class="bouton bouton--lien" (click)="seDeconnecter()">
          Se déconnecter
        </button>
      </div>
    </header>
  `,
  styleUrl: './entete.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Entete {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  /**
   * Compte lu une fois (pages protégées par connecteGuard). Pas de lecture réactive :
   * à la déconnexion, le compte passe à null avant que la navigation ne détruise la page.
   */
  protected readonly compte: Compte = this.auth.compte()!;
  protected readonly libelleRole = LIBELLE_ROLE;

  protected seDeconnecter(): void {
    this.auth.deconnecter();
    void this.router.navigateByUrl('/connexion');
  }
}
