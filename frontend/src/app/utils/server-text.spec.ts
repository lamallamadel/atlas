import { serverText } from './server-text';

describe('serverText', () => {
  it('ôte le code et met la majuscule', () => {
    expect(serverText('OTP_INVALID: code incorrect ou expiré.', 'x')).toBe('Code incorrect ou expiré.');
  });

  it('ne montre jamais un texte par défaut en anglais', () => {
    for (const t of ['Invalid request body', 'Request failed', 'Validation failed for category shortcuts: $.a', '', null, undefined]) {
      expect(serverText(t, 'Réessayez.')).toBe('Réessayez.');
    }
  });
});
