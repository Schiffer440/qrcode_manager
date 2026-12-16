import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive } from '@angular/router';
import type { Compte, Role } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { LIBELLE_ROLE } from '../../core/auth/roles';

/** Liens de navigation propres à chaque rôle (aucun pour l'étudiant, qui n'a qu'une page). */
export const LIENS_PAR_ROLE: Readonly<
  Record<Role, readonly { chemin: string; libelle: string }[]>
> = {
  ETUDIANT: [],
  PROF: [
    { chemin: '/', libelle: 'Mes cours' },
    { chemin: '/mes-promos', libelle: 'Mes promos' },
  ],
  ADMIN: [{ chemin: '/admin', libelle: 'Administration' }],
};

/** En-tête des pages connectées : nom de l'application (lien vers l'accueil), navigation du rôle, compte, déconnexion. */
@Component({
  selector: 'app-entete',
  imports: [RouterLink, RouterLinkActive],
  template: `
    <header class="entete">
      <a class="marque entete__marque" routerLink="/">Émargement</a>
      @if (liens.length > 0) {
        <nav class="entete__nav" aria-label="Navigation principale">
          @for (lien of liens; track lien.chemin) {
            <a
              class="entete__lien"
              [routerLink]="lien.chemin"
              routerLinkActive="entete__lien--actif"
              [routerLinkActiveOptions]="{ exact: lien.chemin === '/' }"
              ariaCurrentWhenActive="page"
              >{{ lien.libelle }}</a
            >
          }
        </nav>
      }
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
  protected readonly liens = LIENS_PAR_ROLE[this.compte.role];

  protected seDeconnecter(): void {
    this.auth.deconnecter();
    void this.router.navigateByUrl('/connexion');
  }
}
