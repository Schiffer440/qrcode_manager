import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Entete } from '../../shared/entete/entete';
import { ONGLETS_ADMIN } from './onglets-admin';

/**
 * Espace d'administration (ADR 0012), réservé au rôle ADMIN : roleGuard n'est qu'un confort,
 * le back refuse de toute façon en 403. Chaque onglet est une route enfant (/admin/promos…) :
 * un rechargement ou un lien partagé ramène au bon onglet.
 *
 * Les onglets sont des liens de navigation (aria-current="page") et non le motif ARIA « tablist » :
 * chacun change d'adresse, ce qui correspond à une navigation entre pages.
 */
@Component({
  selector: 'app-admin',
  imports: [Entete, RouterLink, RouterLinkActive, RouterOutlet],
  template: `
    <app-entete />
    <main class="admin">
      <h1 class="admin__titre">Administration</h1>
      <nav class="onglets" aria-label="Rubriques de l'administration">
        <ul class="onglets__liste">
          @for (onglet of onglets; track onglet.chemin) {
            <li>
              <a
                class="onglets__lien"
                [routerLink]="onglet.chemin"
                routerLinkActive="onglets__lien--actif"
                ariaCurrentWhenActive="page"
                >{{ onglet.libelle }}</a
              >
            </li>
          }
        </ul>
      </nav>
      <router-outlet />
    </main>
  `,
  styleUrl: './admin.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminPage {
  protected readonly onglets = ONGLETS_ADMIN;
}
