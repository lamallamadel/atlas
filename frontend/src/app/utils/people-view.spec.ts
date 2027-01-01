import { describe, expect, it } from 'vitest';
import { statusBadge } from './people-view';

describe('statusBadge : étapes du mandat de location (SF-03 EX-CRM-076)', () => {
  it('colore la candidature et l’accord du bailleur comme une offre, le bail signé comme une signature', () => {
    expect(['CRM_APPLICATION_RECEIVED', 'CRM_APPLICATION_COMPLETE', 'CRM_LANDLORD_APPROVED'].map(statusBadge))
      .toEqual(['info', 'info', 'info']);
    expect(statusBadge('CRM_LEASE_SIGNED')).toBe('won');
  });

  it('ne change pas la couleur des étapes du mandat de vente', () => {
    expect(['CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION', 'CRM_COMPROMISE_SIGNED', 'CRM_VISIT_DONE', 'CRM_CLOSED_LOST'].map(statusBadge))
      .toEqual(['info', 'info', 'won', 'rdv', 'lost']);
  });
});
