import { conditionSentences, isRentType } from './annonce-referentials';

describe('annonce-referentials', () => {
  it('words only the stated rental conditions', () => {
    expect(conditionSentences({})).toEqual([]);
    expect(conditionSentences(null)).toEqual([]);
    expect(conditionSentences({ petsAllowed: false, depositMonths: 0, minLeaseMonths: 12 })).toEqual([
      'Animaux non acceptés', 'Durée minimale : 12 mois', 'Pas de dépôt de garantie']);
  });

  it('knows rental types', () => {
    expect(isRentType('SEASONAL')).toBe(true);
    expect(isRentType('SALE')).toBe(false);
    expect(isRentType(undefined)).toBe(false);
  });
});
