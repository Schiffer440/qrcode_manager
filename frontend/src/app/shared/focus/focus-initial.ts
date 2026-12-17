import { afterNextRender, Directive, ElementRef, inject, input } from '@angular/core';

/**
 * Place le focus sur l'élément dès son affichage : premier champ d'un formulaire qui s'ouvre,
 * bouton de confirmation d'une suppression. Au clavier et au lecteur d'écran, on arrive
 * directement là où l'action continue, sans chercher dans la page.
 *
 * `[appFocusInitial]="condition"` : ne prend le focus que si la condition est vraie à l'affichage
 * (l'attribut seul, sans valeur, le prend toujours).
 */
@Directive({ selector: '[appFocusInitial]' })
export class FocusInitial {
  readonly actif = input(true, {
    alias: 'appFocusInitial',
    // Attribut sans valeur : chaîne vide, donc actif.
    transform: (valeur: boolean | '') => valeur !== false,
  });

  constructor() {
    const element = inject<ElementRef<HTMLElement>>(ElementRef);
    afterNextRender(() => {
      if (this.actif()) element.nativeElement.focus();
    });
  }
}
