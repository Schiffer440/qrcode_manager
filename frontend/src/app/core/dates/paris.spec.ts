import { heureParis, jourEnLettres, jourParis } from './paris';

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
