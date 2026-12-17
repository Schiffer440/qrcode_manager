import { DOCUMENT, inject, InjectionToken } from '@angular/core';

/**
 * Écran de téléphone (ou de tablette) : petit écran, ou écran tactile sans souris.
 * On y signe directement du doigt ; ailleurs, la fenêtre de signature propose d'abord le QR code (ADR 0016).
 */
export const REQUETE_FORMAT_TELEPHONE = '(max-width: 40rem), (pointer: coarse)';

/**
 * Vrai sur un téléphone ou une tablette, lu une fois à l'ouverture de la page.
 * Faux si le navigateur ne sait pas répondre (jsdom dans les tests) : le QR code est alors proposé,
 * et l'élève garde toujours le bouton « Signer sur cet ordinateur ».
 */
export const FORMAT_TELEPHONE = new InjectionToken<boolean>('FORMAT_TELEPHONE', {
  providedIn: 'root',
  factory: () =>
    inject(DOCUMENT).defaultView?.matchMedia?.(REQUETE_FORMAT_TELEPHONE).matches ?? false,
});
