import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormGroup, ReactiveFormsModule } from '@angular/forms';
import type { Observable } from 'rxjs';
import type { CreerProfRequest, ModifierProfRequest, Prof } from '../../../core/api/models';
import { correspond } from '../../../core/texte/recherche';
import { FocusInitial } from '../../../shared/focus/focus-initial';
import { ChampsPersonne, type ChampPersonne } from '../champs-personne';
import { OngletListe } from '../onglet-liste';
import {
  champsPersonne,
  exigerMotDePasse,
  genererMotDePasse,
  MESSAGES_PERSONNE,
} from '../personne';

/** Formateurs : compte de connexion et fiche, créés et supprimés ensemble par le back. */
@Component({
  selector: 'app-onglet-formateurs',
  imports: [ChampsPersonne, FocusInitial, ReactiveFormsModule],
  templateUrl: './formateurs.html',
  styleUrl: '../admin-commun.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OngletFormateurs extends OngletListe<Prof, CreerProfRequest | ModifierProfRequest> {
  protected readonly formulaire = new FormGroup(champsPersonne());
  /** Erreur d'un champ commun, passée au composant ChampsPersonne. */
  protected readonly erreurPersonne = (champ: ChampPersonne) =>
    this.erreurChamp(champ, MESSAGES_PERSONNE[champ]);

  protected lister(): Observable<Prof[]> {
    return this.admin.profs();
  }

  protected creer(valeurs: CreerProfRequest | ModifierProfRequest): Observable<Prof> {
    return this.admin.creerProf(valeurs as CreerProfRequest);
  }

  protected modifier(
    prof: Prof,
    valeurs: CreerProfRequest | ModifierProfRequest,
  ): Observable<Prof> {
    return this.admin.modifierProf(prof.id, valeurs as ModifierProfRequest);
  }

  protected supprimerElement(prof: Prof): Observable<void> {
    return this.admin.supprimerProf(prof.id);
  }

  protected correspond(prof: Prof, recherche: string): boolean {
    return correspond(recherche, prof.prenom, prof.nom, prof.mail);
  }

  protected nom(prof: Prof): string {
    return `${prof.prenom} ${prof.nom}`;
  }

  protected remplir(prof: Prof | null): void {
    exigerMotDePasse(this.formulaire.controls.motDePasse, prof === null);
    this.formulaire.setValue({
      nom: prof?.nom ?? '',
      prenom: prof?.prenom ?? '',
      mail: prof?.mail ?? '',
      motDePasse: '',
    });
  }

  protected valeurs(): CreerProfRequest | ModifierProfRequest {
    const v = this.formulaire.getRawValue();
    return {
      nom: v.nom.trim(),
      prenom: v.prenom.trim(),
      mail: v.mail.trim(),
      // Modification : champ vide = mot de passe inchangé (null pour le back).
      motDePasse: v.motDePasse === '' ? null : v.motDePasse,
    } as CreerProfRequest | ModifierProfRequest;
  }

  protected generer(): void {
    this.formulaire.controls.motDePasse.setValue(genererMotDePasse());
  }
}
