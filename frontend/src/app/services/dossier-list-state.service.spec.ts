import { DossierListStateService } from './dossier-list-state.service';

describe('DossierListStateService', () => {
  it('ne garde que les filtres renseignés', () => {
    const state = new DossierListStateService();
    expect(state.query).toEqual({});

    state.remember({ type: 'CRM_MANDATE_SALE', etape: 'CRM_OFFER_RECEIVED', status: null });
    expect(state.query).toEqual({ type: 'CRM_MANDATE_SALE', etape: 'CRM_OFFER_RECEIVED' });

    state.remember({ type: '', etape: '', status: 'WON' });
    expect(state.query).toEqual({ status: 'WON' });

    state.remember({});
    expect(state.query).toEqual({});
  });

  it('rend une copie : la modifier ne change pas ce qui est retenu', () => {
    const state = new DossierListStateService();
    state.remember({ type: 'CRM_LEAD' });
    state.query['type'] = 'AUTRE';
    expect(state.query).toEqual({ type: 'CRM_LEAD' });
  });
});
