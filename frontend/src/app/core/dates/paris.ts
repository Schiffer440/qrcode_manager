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

/** Heure à Paris au format d'un champ <input type="time"> : « 09:00 », « 13:30 ». */
export function heureSaisieParis(instant: Date | string): string {
  return new Date(instant).toLocaleTimeString('fr-FR', {
    timeZone: FUSEAU,
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  });
}

/** Décalage de Paris sur UTC à cet instant, en minutes : 60 l'hiver, 120 l'été. */
function decalageParis(instant: number): number {
  const parties = new Intl.DateTimeFormat('en-US', {
    timeZone: FUSEAU,
    hourCycle: 'h23',
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    minute: 'numeric',
    second: 'numeric',
  }).formatToParts(new Date(instant));
  const valeur = (type: Intl.DateTimeFormatPartTypes) =>
    Number(parties.find((p) => p.type === type)?.value);
  const memeHeureEnUtc = Date.UTC(
    valeur('year'),
    valeur('month') - 1,
    valeur('day'),
    valeur('hour'),
    valeur('minute'),
    valeur('second'),
  );
  return Math.round((memeHeureEnUtc - Math.floor(instant / 1000) * 1000) / 60_000);
}

/**
 * Instant ISO 8601 d'un jour (« 2026-12-15 », champ date) et d'une heure (« 09:00 », champ time)
 * lus à Paris, avec le décalage de ce jour-là : « 2026-12-15T09:00:00+01:00 », « 2026-07-01T09:00:00+02:00 ».
 * Le résultat ne dépend pas du fuseau du navigateur.
 */
export function instantParis(jour: string, heure: string): string {
  const [annee, mois, quantieme] = jour.split('-').map(Number);
  const [heures, minutes] = heure.split(':').map(Number);
  const memeHeureEnUtc = Date.UTC(annee, mois - 1, quantieme, heures, minutes);
  // Le décalage dépend de l'instant cherché : on l'estime, puis on le vérifie à l'instant obtenu.
  const decalage = decalageParis(memeHeureEnUtc - decalageParis(memeHeureEnUtc) * 60_000);
  const signe = decalage < 0 ? '-' : '+';
  const absolu = Math.abs(decalage);
  const deuxChiffres = (n: number) => String(n).padStart(2, '0');
  return `${jour}T${heure}:00${signe}${deuxChiffres(Math.floor(absolu / 60))}:${deuxChiffres(absolu % 60)}`;
}
