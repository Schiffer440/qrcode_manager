import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { FormGroup, ReactiveFormsModule } from '@angular/forms';
import { FocusInitial } from '../../shared/focus/focus-initial';

/** Nom d'un des champs communs d'une personne. */
export type ChampPersonne = 'nom' | 'prenom' | 'mail' | 'motDePasse';

/**
 * Champs nom, prénom, mail et mot de passe provisoire, partagés par les formulaires de formateur et
 * d'élève. Le formulaire (et son envoi) reste celui de l'onglet ; ce composant n'affiche que les champs.
 */
@Component({
  selector: 'app-champs-personne',
  imports: [FocusInitial, ReactiveFormsModule],
  template: `
    <ng-container [formGroup]="groupe()">
      @for (champ of champsTexte; track champ.nom) {
        @let message = erreur()(champ.nom);
        <div class="champ">
          <label class="champ__libelle" [for]="prefixe() + '-' + champ.nom">{{
            champ.libelle
          }}</label>
          @if ($first) {
            <input
              appFocusInitial
              class="champ__saisie"
              [id]="prefixe() + '-' + champ.nom"
              [type]="champ.type"
              [formControlName]="champ.nom"
              [attr.autocomplete]="champ.autocomplete"
              [attr.aria-invalid]="message ? 'true' : null"
              [attr.aria-describedby]="message ? prefixe() + '-' + champ.nom + '-erreur' : null"
            />
          } @else {
            <input
              class="champ__saisie"
              [id]="prefixe() + '-' + champ.nom"
              [type]="champ.type"
              [formControlName]="champ.nom"
              [attr.autocomplete]="champ.autocomplete"
              [attr.aria-invalid]="message ? 'true' : null"
              [attr.aria-describedby]="message ? prefixe() + '-' + champ.nom + '-erreur' : null"
            />
          }
          @if (message) {
            <p class="champ__erreur" [id]="prefixe() + '-' + champ.nom + '-erreur'">
              {{ message }}
            </p>
          }
        </div>
      }

      @let erreurMotDePasse = erreur()('motDePasse');
      <div class="champ">
        <label class="champ__libelle" [for]="prefixe() + '-mot-de-passe'">
          {{
            motDePasseObligatoire() ? 'Mot de passe provisoire' : 'Nouveau mot de passe provisoire'
          }}
        </label>
        <div class="champ__ligne">
          <!-- En clair : l'administration doit pouvoir le lire pour le transmettre. -->
          <input
            class="champ__saisie"
            type="text"
            autocomplete="off"
            spellcheck="false"
            formControlName="motDePasse"
            [id]="prefixe() + '-mot-de-passe'"
            [attr.aria-invalid]="erreurMotDePasse ? 'true' : null"
            [attr.aria-describedby]="
              prefixe() +
              '-mot-de-passe-aide' +
              (erreurMotDePasse ? ' ' + prefixe() + '-mot-de-passe-erreur' : '')
            "
          />
          <button type="button" class="bouton bouton--lien" (click)="generer.emit()">
            Générer
          </button>
        </div>
        <p class="champ__aide" [id]="prefixe() + '-mot-de-passe-aide'">
          {{
            motDePasseObligatoire()
              ? "À transmettre à la personne : il ne sera plus affiché après l'enregistrement."
              : 'Laissez vide pour garder le mot de passe actuel.'
          }}
        </p>
        @if (erreurMotDePasse) {
          <p class="champ__erreur" [id]="prefixe() + '-mot-de-passe-erreur'">
            {{ erreurMotDePasse }}
          </p>
        }
      </div>
    </ng-container>
  `,
  styleUrl: './admin-commun.scss',
  // display: contents : les champs se placent directement dans la grille du formulaire parent.
  host: { style: 'display: contents' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChampsPersonne {
  readonly groupe = input.required<FormGroup>();
  /** Préfixe des id des champs (deux formulaires ne doivent pas partager d'id). */
  readonly prefixe = input.required<string>();
  /** Message d'erreur d'un champ, ou null (fourni par l'onglet, qui connaît les erreurs du serveur). */
  readonly erreur = input.required<(champ: ChampPersonne) => string | null>();
  readonly motDePasseObligatoire = input.required<boolean>();
  readonly generer = output<void>();

  protected readonly champsTexte = [
    { nom: 'prenom', libelle: 'Prénom', type: 'text', autocomplete: 'off' },
    { nom: 'nom', libelle: 'Nom', type: 'text', autocomplete: 'off' },
    { nom: 'mail', libelle: 'Adresse mail', type: 'email', autocomplete: 'off' },
  ] as const;
}
