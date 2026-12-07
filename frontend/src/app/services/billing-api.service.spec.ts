import { daysUntil } from './billing-api.service';

describe('daysUntil', () => {
  // Trouvé par le parcours 8 (lot T3) : un essai jusqu'au 21 décembre affichait « 15 jours restants »
  // le 7 décembre, parce que l'heure de fin dépassait l'heure courante.
  it('compte les jours du calendrier, pas les heures', () => {
    const now = new Date(2026, 11, 7, 18, 0);
    expect(daysUntil('2026-12-21T19:00:00', now)).toBe(14);
    expect(daysUntil('2026-12-21T08:00:00', now)).toBe(14);
  });

  it('vaut 0 le jour même et après', () => {
    const now = new Date(2026, 11, 7, 18, 0);
    expect(daysUntil('2026-12-07T23:00:00', now)).toBe(0);
    expect(daysUntil('2026-12-01T10:00:00', now)).toBe(0);
    expect(daysUntil(null, now)).toBe(0);
  });
});
