import { describe, expect, it } from 'vitest';
import { dossierChannelLabel, dossierOriginLabel, leadSourceLabel, leadSourceQuery } from './lead-source';

describe('lead-source', () => {
  it('ne montre jamais un code Atlas brut', () => {
    expect(leadSourceLabel('BOURSE_MANDATS')).toBe('Bourse aux mandats');
    expect(leadSourceLabel('PORTAIL')).toBe('Portail Atlas');
    expect(leadSourceLabel('VITRINE')).toBe('Site vitrine Atlas');
    expect(leadSourceLabel('UNKNOWN')).toBe('Non renseignée');
    expect(leadSourceLabel(null)).toBe('Non renseignée');
  });

  it('rend telle quelle une source saisie par un agent', () => {
    expect(leadSourceLabel('Mubawab')).toBe('Mubawab');
    expect(leadSourceLabel('  Recommandation ')).toBe('Recommandation');
  });

  it('traduit les sources courantes écrites en anglais', () => {
    expect(['Website', 'Walk-in', 'Phone Call', 'WALK_IN', 'referral'].map(leadSourceLabel))
      .toEqual(['Site web', 'Visite en agence', 'Téléphone', 'Visite en agence', 'Recommandation']);
  });

  it('traduit le canal, en majuscules comme en minuscules', () => {
    expect(dossierChannelLabel('WALK_IN')).toBe('Visite en agence');
    expect(dossierChannelLabel('social_media')).toBe('Réseaux sociaux');
  });

  it('préfère la source au canal pour un dossier', () => {
    expect(dossierOriginLabel({ leadSource: 'BOURSE_MANDATS', source: 'WEB' })).toBe('Bourse aux mandats');
    expect(dossierOriginLabel({ leadSource: '', source: 'PHONE' })).toBe('Téléphone');
    expect(dossierOriginLabel({})).toBeNull();
  });

  it('cherche un libellé Atlas par son code', () => {
    expect(leadSourceQuery('Bourse aux mandats')).toBe('BOURSE_MANDATS');
    expect(leadSourceQuery('mandats')).toBe('BOURSE_MANDATS');
    expect(leadSourceQuery('Portail')).toBe('PORTAIL');
    expect(leadSourceQuery('Mubawab')).toBe('Mubawab');
    expect(leadSourceQuery('  ')).toBe('');
  });
});
