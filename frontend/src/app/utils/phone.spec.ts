import { FormControl } from '@angular/forms';
import { isPhone, phoneValidator } from './phone';

describe('phone', () => {
  it('accepte les numéros marocains et étrangers, quelle que soit l’écriture', () => {
    for (const n of ['0612345678', '05 22 33 44 55', '+212 6 12 34 56 78', '00212612345678', '+33 6 12 34 56 78', '0033612345678', '+1 (415) 555-2671', '+34 612.345.678']) {
      expect(isPhone(n), n).toBe(true);
    }
  });

  it('refuse ce qui n’est pas un numéro', () => {
    for (const n of ['123', 'abc', '06123', '+33 6', '+0612345678', '']) expect(isPhone(n), n).toBe(false);
  });

  it('laisse un champ vide', () => {
    expect(phoneValidator(new FormControl(''))).toBeNull();
    expect(phoneValidator(new FormControl('123'))).toEqual({ phone: true });
  });
});
