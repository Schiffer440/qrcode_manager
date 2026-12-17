import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EmargementService } from '../../core/api/emargement.service';
import type { DemandeSignature, LigneEmargement } from '../../core/api/models';
import { heureParis } from '../../core/dates/paris';
import { Entete } from '../../shared/entete/entete';
import { FormulaireSignature } from '../../shared/signature/formulaire-signature';

type EtatSigner =
  | { etat: 'verification' }
  /** Laissez-passer absent, expiré, ou délivré à un autre élève (410). */
  | { etat: 'expire' }
  /** Plus de signature attendue (409) : déjà signé, feuille fermée ou validée. */
  | { etat: 'plus-attendue' }
  | { etat: 'erreur' }
  | { etat: 'pret'; demande: DemandeSignature }
  | { etat: 'signee'; message: string };

/**
 * Page de signature sur le téléphone, après le scan du QR code et la connexion (ADR 0016).
 * Elle vérifie le laissez-passer auprès du back, qui contrôle qu'il est bien celui de l'élève connecté,
 * puis affiche la zone de signature. La signature suit ensuite le chemin habituel (POST /cours/{id}/signature),
 * avec tous ses contrôles ; l'ordinateur ferme sa fenêtre de lui-même.
 */
@Component({
  selector: 'app-signer',
  imports: [Entete, FormulaireSignature, RouterLink],
  template: `
    <app-entete />
    <main class="telephone">
      <h1 class="telephone__titre">Signez la feuille d'émargement</h1>
      <div aria-live="polite">
        @switch (page().etat) {
          @case ('verification') {
            <p class="telephone__texte">Vérification du lien de signature…</p>
          }
          @case ('expire') {
            <p class="telephone__texte telephone__texte--alerte">
              Ce lien de signature n'est plus valable. Scannez à nouveau le QR code affiché sur
              votre ordinateur, en vous connectant avec votre propre compte.
            </p>
          }
          @case ('plus-attendue') {
            <p class="telephone__texte">
              Aucune signature n'est attendue de vous pour ce cours : elle est peut-être déjà
              enregistrée, ou le formateur a fermé la feuille.
            </p>
            <a class="bouton bouton--lien" routerLink="/">Retour à l'accueil</a>
          }
          @case ('erreur') {
            <p class="telephone__texte telephone__texte--alerte">
              Le lien de signature n'a pas pu être vérifié. Vérifiez votre connexion internet puis
              réessayez.
            </p>
            <button type="button" class="bouton bouton--lien" (click)="verifier()">
              Réessayer
            </button>
          }
        }
      </div>

      @if (page(); as p) {
        @if (p.etat === 'pret') {
          <p class="telephone__cours">
            {{ p.demande.cours.nomCours }}, de {{ heure(p.demande.cours.debut) }} à
            {{ heure(p.demande.cours.fin) }}
          </p>
          <p class="telephone__texte">
            Votre formateur vous a noté présent. Signez du doigt pour confirmer votre présence.
          </p>
          <app-formulaire-signature
            [coursId]="p.demande.cours.id"
            (signee)="signee(p.demande, $event)"
          />
        }
      }

      <div role="status">
        @if (page(); as p) {
          @if (p.etat === 'signee') {
            <p class="telephone__confirmation">{{ p.message }}</p>
          }
        }
      </div>
      @if (page().etat === 'signee') {
        <a class="bouton bouton--lien" routerLink="/">Retour à l'accueil</a>
      }
    </main>
  `,
  styleUrl: './telephone.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SignerPage {
  private readonly emargement = inject(EmargementService);
  private readonly route = inject(ActivatedRoute);

  protected readonly heure = heureParis;
  protected readonly page = signal<EtatSigner>({ etat: 'verification' });

  constructor() {
    this.verifier();
  }

  protected verifier(): void {
    const coursId = Number(this.route.snapshot.paramMap.get('coursId'));
    const passe = this.route.snapshot.queryParamMap.get('passe');
    if (!Number.isSafeInteger(coursId) || coursId <= 0 || !passe) {
      this.page.set({ etat: 'expire' });
      return;
    }
    this.page.set({ etat: 'verification' });
    this.emargement.verifierPasse(coursId, passe).subscribe({
      next: (demande) => this.page.set({ etat: 'pret', demande }),
      error: (erreur: unknown) => {
        const status = erreur instanceof HttpErrorResponse ? erreur.status : 0;
        if (status === 400 || status === 410) this.page.set({ etat: 'expire' });
        else if (status === 409) this.page.set({ etat: 'plus-attendue' });
        else this.page.set({ etat: 'erreur' });
      },
    });
  }

  protected signee(demande: DemandeSignature, ligne: LigneEmargement): void {
    const a = ligne.signeLe ? ` à ${heureParis(ligne.signeLe)}` : '';
    this.page.set({
      etat: 'signee',
      message: `Signature enregistrée pour ${demande.cours.nomCours}${a}. Vous pouvez reprendre votre ordinateur.`,
    });
  }
}
