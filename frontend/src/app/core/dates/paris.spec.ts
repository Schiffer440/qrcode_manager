import { heureParis, heureSaisieParis, instantParis, jourEnLettres, jourParis } from './paris';

describe("Dates à l'heure de Paris", () => {
  it('donne le jour de Paris, pas celui de UTC, juste après minuit', () => {
    // 23 h 30 UTC le 15 décembre = 0 h 30 le 16 décembre à Paris (UTC+1 en hiver).
    expect(jourParis('2026-12-15T23:30:00Z')).toBe('2026-12-16');
  });

  it("tient compte de l'heure d'été", () => {
    // 22 h 30 UTC le 1er juillet = 0 h 30 le 2 juillet à Paris (UTC+2 en été).
    expect(jourParis('2026-07-01T22:30:00Z')).toBe('2026-07-02');
  });

  it('formate les heures à la française, sans zéro initial', () => {
    expect(heureParis('2026-12-15T08:00:00Z')).toBe('9 h 00');
    expect(heureParis('2026-12-15T12:30:00Z')).toBe('13 h 30');
  });

  it('écrit la date en toutes lettres', () => {
    expect(jourEnLettres('2026-12-15T10:00:00Z')).toBe('mardi 15 décembre');
  });
});

describe("Saisie d'un jour et d'une heure à Paris", () => {
  it("donne l'instant avec le décalage d'hiver", () => {
    const instant = instantParis('2026-12-15', '09:00');
    expect(instant).toBe('2026-12-15T09:00:00+01:00');
    expect(new Date(instant).toISOString()).toBe('2026-12-15T08:00:00.000Z');
  });

  it("donne l'instant avec le décalage d'été", () => {
    expect(instantParis('2026-07-01', '09:00')).toBe('2026-07-01T09:00:00+02:00');
  });

  it("suit le passage à l'heure d'été au jour près", () => {
    // Le 29 mars 2026 à 3 h, Paris passe de +01:00 à +02:00.
    expect(instantParis('2026-03-28', '10:00')).toBe('2026-03-28T10:00:00+01:00');
    expect(instantParis('2026-03-29', '10:00')).toBe('2026-03-29T10:00:00+02:00');
  });

  it("relit l'heure d'un instant au format d'un champ time, à Paris", () => {
    expect(heureSaisieParis('2026-12-15T08:05:00Z')).toBe('09:05');
    expect(heureSaisieParis('2026-07-01T21:30:00Z')).toBe('23:30');
  });

  it("fait l'aller-retour jour + heure → instant → jour + heure", () => {
    const instant = instantParis('2026-10-25', '14:45');
    expect(jourParis(instant)).toBe('2026-10-25');
    expect(heureSaisieParis(instant)).toBe('14:45');
  });
});
