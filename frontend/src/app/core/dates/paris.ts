/**
 * Dates affichées et envoyées à l'API, toujours à l'heure de Paris.
 *
 * Le centre de formation est à Paris : un navigateur réglé sur un autre fuseau
 * (ou un test lancé en UTC) doit afficher et demander les mêmes jours et heures
 * que le back, qui calcule « aujourd'hui » avec ZoneId.of("Europe/Paris").
 */

const FUSEAU = 'Europe/Paris';

/** Jour (YYYY-MM-DD) à Paris de l'instant donné, au format attendu par GET /api/cours?date=. */
export function jourParis(instant: Date | string = new Date()): string {
  // Le format canadien-français donne directement AAAA-MM-JJ.
  return new Date(instant).toLocaleDateString('fr-CA', { timeZone: FUSEAU });
}

/** Heure à Paris au format typographique français : « 9 h 00 », « 13 h 30 ». */
export function heureParis(instant: Date | string): string {
  const parties = new Intl.DateTimeFormat('fr-FR', {
    timeZone: FUSEAU,
    hour: 'numeric',
    minute: '2-digit',
  }).formatToParts(new Date(instant));
  const heures = Number(parties.find((p) => p.type === 'hour')?.value);
  const minutes = parties.find((p) => p.type === 'minute')?.value ?? '00';
  return `${heures} h ${minutes}`;
}

/** Date en toutes lettres à Paris : « mardi 15 décembre ». */
export function jourEnLettres(instant: Date | string = new Date()): string {
  return new Date(instant).toLocaleDateString('fr-FR', {
    timeZone: FUSEAU,
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });
}
