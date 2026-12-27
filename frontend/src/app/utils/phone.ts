import { AbstractControl, ValidationErrors } from '@angular/forms';

export const PHONE_ERROR = 'Numéro non valide. Exemples : 06 12 34 56 78 ou +33 6 12 34 56 78 (indicatif du pays pour l’étranger)';

/**
 * Même règle que le serveur (`PhoneNumbers`) : numéro marocain local (05, 06, 07) ou numéro
 * international avec son indicatif (+33…, 0033…), séparateurs libres.
 */
export function isPhone(raw: string | null | undefined): boolean {
  let s = (raw ?? '').replace(/[\s.\-()]/g, '');
  if (s.startsWith('00')) s = `+${s.slice(2)}`;
  return /^0[5-7]\d{8}$/.test(s) || /^\+[1-9]\d{7,14}$/.test(s);
}

/** Champ facultatif : vide accepté. */
export function phoneValidator(control: AbstractControl): ValidationErrors | null {
  const value = String(control.value ?? '').trim();
  return !value || isPhone(value) ? null : { phone: true };
}
