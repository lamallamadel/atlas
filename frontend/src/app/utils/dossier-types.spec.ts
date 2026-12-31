import { describe, expect, it } from 'vitest';
import { DOSSIER_TYPES, LISTED_DOSSIER_TYPES, dossierType, dossierTypeLabel, dossierTypeOptions } from './dossier-types';

describe('dossier-types (SF-03 EX-CRM-047)', () => {
  it('CA-CRM-13 : un mandat de location dit « Mandat de location » et « Bailleur », une location « Location » et « Locataire »', () => {
    expect([dossierType('CRM_MANDATE_RENT').label, dossierType('CRM_MANDATE_RENT').role]).toEqual(['Mandat de location', 'Bailleur']);
    expect([dossierType('CRM_LEAD_RENT').label, dossierType('CRM_LEAD_RENT').role]).toEqual(['Location', 'Locataire']);
  });

  it('donne à chaque type son libellé, son rôle, sa famille, son repère et son onglet de documents', () => {
    expect(DOSSIER_TYPES.map(t => [t.code, t.label, t.role, t.family, t.icon, t.tone, t.documentsTab])).toEqual([
      ['CRM_LEAD_BUY', 'Achat', 'Acquéreur', 'lead', 'search', 'marine', 'Compromis et documents'],
      ['CRM_LEAD_RENT', 'Location', 'Locataire', 'lead', 'search', 'marine', 'Bail et documents'],
      ['CRM_MANDATE_SALE', 'Mandat de vente', 'Vendeur', 'mandate', 'building', 'copper', 'Mandat et documents'],
      ['CRM_MANDATE_RENT', 'Mandat de location', 'Bailleur', 'mandate', 'building', 'copper', 'Mandat et documents'],
      ['CRM_LEAD', 'Prospect', 'Client', 'neutral', 'user', 'neutral', 'Compromis et documents'],
      ['CRM_LEAD_B2B_DEMO', 'Démo B2B', 'Agence', 'neutral', 'monitor', 'neutral', 'Documents'],
    ]);
  });

  it('propose un projet et des biens à qui cherche, pas à un mandat ni à une démo', () => {
    expect(DOSSIER_TYPES.filter(t => t.seeksProperty).map(t => t.code)).toEqual(['CRM_LEAD_BUY', 'CRM_LEAD_RENT', 'CRM_LEAD']);
  });

  it('n’affirme rien pour un type absent ou inconnu', () => {
    for (const code of [null, undefined, '', 'CRM_AUTRE']) {
      const t = dossierType(code);
      expect([t.label, t.family, t.tone, t.icon, t.seeksProperty]).toEqual(['', 'neutral', 'neutral', 'folder', true]);
    }
    expect(dossierTypeLabel('CRM_AUTRE', '—')).toBe('—');
    expect(dossierTypeLabel('CRM_LEAD')).toBe('Prospect');
  });

  it('donne les options d’une liste dans l’ordre demandé', () => {
    expect(dossierTypeOptions(['CRM_MANDATE_SALE', 'CRM_LEAD_BUY'])).toEqual([
      { value: 'CRM_MANDATE_SALE', label: 'Mandat de vente' },
      { value: 'CRM_LEAD_BUY', label: 'Achat' },
    ]);
  });

  it('EX-CRM-049 : le filtre de la liste propose les cinq types d’une agence, avec le rôle au pluriel, sans les démos', () => {
    expect(LISTED_DOSSIER_TYPES.map(t => [t.code, t.plural])).toEqual([
      ['CRM_LEAD_BUY', 'Acquéreurs'], ['CRM_LEAD_RENT', 'Locataires'], ['CRM_MANDATE_SALE', 'Vendeurs'],
      ['CRM_MANDATE_RENT', 'Bailleurs'], ['CRM_LEAD', 'Prospects'],
    ]);
  });
});
