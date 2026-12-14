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

import { featureCodeFromVisionLabel } from './annonce-referentials';

describe('featureCodeFromVisionLabel', () => {
  it('maps what the photos show to declared equipment codes', () => {
    expect(featureCodeFromVisionLabel('Piscine extérieure')).toBe('piscine');
    expect(featureCodeFromVisionLabel('Cuisine équipée')).toBe('cuisine_equipee');
    expect(featureCodeFromVisionLabel('Vue sur la mer')).toBe('vue_mer');
    expect(featureCodeFromVisionLabel('Garage')).toBe('parking');
    expect(featureCodeFromVisionLabel('Climatiseurs')).toBe('climatisation');
  });
  it('returns null for anything else rather than guessing', () => {
    expect(featureCodeFromVisionLabel('Canapé')).toBeNull();
    expect(featureCodeFromVisionLabel('Table basse')).toBeNull();
    expect(featureCodeFromVisionLabel(null)).toBeNull();
  });
});
