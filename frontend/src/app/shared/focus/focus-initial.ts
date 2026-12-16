import { afterNextRender, Directive, ElementRef, inject } from '@angular/core';

/**
 * Place le focus sur l'élément dès son affichage : premier champ d'un formulaire qui s'ouvre,
 * bouton de confirmation d'une suppression. Au clavier et au lecteur d'écran, on arrive
 * directement là où l'action continue, sans chercher dans la page.
 */
@Directive({ selector: '[appFocusInitial]' })
export class FocusInitial {
  constructor() {
    const element = inject<ElementRef<HTMLElement>>(ElementRef);
    afterNextRender(() => element.nativeElement.focus());
  }
}
