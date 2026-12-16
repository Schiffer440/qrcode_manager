import { HttpErrorResponse } from '@angular/common/http';
import type { ProblemDetail } from './models';

/** Message affiché quand le serveur n'a pas répondu du tout (réseau coupé, serveur arrêté). */
export const MESSAGE_SERVEUR_INJOIGNABLE =
  'Le serveur ne répond pas. Vérifiez votre connexion internet puis réessayez.';

/** Corps problem details d'une erreur d'API, ou null si le serveur n'a pas répondu. */
export function probleme(erreur: unknown): Partial<ProblemDetail> | null {
  if (erreur instanceof HttpErrorResponse && erreur.status > 0) {
    return (erreur.error as Partial<ProblemDetail> | null) ?? {};
  }
  return null;
}

/** Message d'une erreur d'API : le détail renvoyé par le back (problem details), sinon un message générique. */
export function messageErreur(erreur: unknown, parDefaut: string): string {
  const corps = probleme(erreur);
  if (!corps) return MESSAGE_SERVEUR_INJOIGNABLE;
  return corps.detail ?? corps.title ?? parDefaut;
}

/** Statut HTTP d'une erreur d'API ; 0 si le serveur n'a pas répondu. */
export function statut(erreur: unknown): number {
  return erreur instanceof HttpErrorResponse ? erreur.status : 0;
}

/**
 * Champs refusés par le back (400 de validation, propriété `champs`). Seules les clés sont fiables :
 * le texte vient de la validation du serveur et peut changer de langue ; l'interface affiche ses propres messages.
 */
export function champsRefuses(erreur: unknown): ReadonlySet<string> {
  return new Set(Object.keys(probleme(erreur)?.champs ?? {}));
}
