import { AuthService } from '../../services/auth.service';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, NEVER, of, throwError } from 'rxjs';
import { MarketplaceComponent } from './marketplace.component';
import { MarketplaceAnswerComponent } from './marketplace-answer.component';
import { MarketplaceMandateComponent } from './marketplace-mandate.component';
import { By } from '@angular/platform-browser';
import type { MandateOffer, MandateView } from '../../services/mandate-api.service';
import { AgencyProposal, AgencyRequest, MarketplaceApiService } from '../../services/marketplace-api.service';
import { FeatureService } from '../../services/feature.service';
import { Valuation, ValuationApiService } from '../../services/valuation-api.service';

const request = (id: number, o: Partial<AgencyRequest> = {}): AgencyRequest => ({
  id, direct: false, objective: 'SALE', propertyType: 'Appartement', city: 'Tanger', district: 'Malabata', surface: 92, rooms: 3,
  expectedPrice: 1450000, deadline: '3_MONTHS', mandateTypes: ['EXCLUSIVE'], services: [], commissionNote: null, availability: null,
  languages: null, message: 'Joignable au [coordonnées masquées].', ownerName: 'Nadia I.', status: 'MREQ_OPEN', openedAt: null,
  expiresAt: '2026-12-28T09:00:00', canPropose: true, cannotProposeReason: null, myProposal: null, relevance: 78, compatibleBuyers: 3,
  invited: false, ownerVerified: true, propertyVerified: false, answerBefore: '2026-12-28T09:00:00', declined: false, ...o,
});
const proposal = (id: number, o: Partial<AgencyProposal> = {}): AgencyProposal => ({
  id, requestId: 70 + id, city: 'Tanger', district: 'Cap Spartel', objective: 'SALE', agentName: 'Imane', mandateType: 'EXCLUSIVE', durationMonths: 6,
  commissionKind: 'PERCENT', commissionValue: 2, commissionPayer: 'SELLER', services: ['PHOTOS'], estimateMin: 4800000, estimateMax: 5200000, message: null,
  status: 'MPROP_SENT', unread: 0, mandateId: null, createdAt: '2026-12-12T10:00:00', propertyType: 'Villa', surface: 350, rooms: 7, expectedPrice: 5100000,
  statusAt: '2026-12-15T17:20:00', ...o,
});
const mandate = (id: number, o: Partial<MandateView> = {}): MandateView => ({
  id, propertyId: 1, agencyOrgId: 'ORG-A', agencyName: 'Agence du Détroit', mandateType: 'EXCLUSIVE', durationMonths: 6, commissionKind: 'PERCENT',
  commissionValue: 2.5, commissionPayer: 'SELLER', status: 'MANDATE_ACTIVE', startsAt: '2026-12-02T10:00:00', endsAt: '2027-06-02T10:00:00',
  signedAt: '2026-12-02T10:00:00', dossierId: 40, annonceId: 55, annonceStatus: 'PUBLISHED', endReason: null, endedBy: null, endedAt: null,
  owner: { name: 'Karima Saidi', phone: '+212661000002', propertyTitle: 'Maison', propertyType: 'Maison', city: 'Tanger', district: 'Marshan', address: '14 rue de la Kasbah', landTitleNumber: null, surface: 120, rooms: 5, expectedPrice: 2300000 },
  ...o,
});
const OFFER: MandateOffer = {
  id: 3, amount: 1300000, currency: 'MAD', buyerSummary: 'Couple, prêt accordé', conditions: null, validUntil: null, status: 'OFFER_PENDING',
  counterAmount: null, ownerComment: null, createdAt: '2026-12-15T10:00:00', decidedAt: null,
};

const VALUATION: Valuation = {
  id: 9, annonceId: null, mandateRequestId: 7, createdAt: '2027-01-01T10:35:00', createdByName: 'Imane', rulesVersion: 1,
  category: 'Appartement', transaction: 'SALE', city: 'Tanger', district: 'Malabata', surface: 92, floorBand: null, condition: null,
  scope: 'DISTRICT', comparablesCount: 9, low: 1320000, median: 1440000, high: 1560000, pricePerM2: 15652, currency: 'MAD',
  reliability: 'GOOD', corrections: [], comparables: [],
};
const VALUATION_PAGE = {
  running: true, readable: true, count: 1, latest: VALUATION,
  defaults: { category: 'Appartement', transaction: 'SALE' as const, city: 'Tanger', district: 'Malabata', surface: 92 },
};

describe('MarketplaceComponent', () => {
  let fixture: ComponentFixture<MarketplaceComponent>;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  let narrow = false;
  const api = {
    settings: vi.fn(), verification: vi.fn(), market: vi.fn(), direct: vi.fn(), proposals: vi.fn(), mandates: vi.fn(), request: vi.fn(), propose: vi.fn(),
    declineDirect: vi.fn(), withdraw: vi.fn(), thread: vi.fn(), send: vi.fn(), offers: vi.fn(), submitOffer: vi.fn(), withdrawOffer: vi.fn(),
    endMandate: vi.fn(), markSigned: vi.fn(), createAnnonce: vi.fn(), mandateSignature: vi.fn(), mandateDocument: vi.fn(),
  };
  /** Bloc « Estimation » : fermé par défaut (le serveur refuse), ouvert par les tests qui le regardent. */
  const valuations = { requestPage: vi.fn(), estimateRequest: vi.fn(), pdfContent: vi.fn() };
  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const button = (label: string) => Array.from(el().querySelectorAll('button')).find(b => b.textContent!.trim().startsWith(label));
  const child = <T>(type: new (...a: never[]) => T): T => fixture.debugElement.query(By.directive(type)).componentInstance as T;

  const start = async (query: Record<string, string> = {}) => {
    params = new BehaviorSubject(convertToParamMap(query));
    vi.stubGlobal('matchMedia', () => ({ matches: narrow, addEventListener: vi.fn(), removeEventListener: vi.fn() }));
    await TestBed.configureTestingModule({
      imports: [MarketplaceComponent],
      providers: [provideRouter([]), { provide: MarketplaceApiService, useValue: api }, { provide: ValuationApiService, useValue: valuations }, { provide: FeatureService, useValue: { isEnabled: () => true } }, { provide: AuthService, useValue: { hasRole: () => false } }, { provide: ActivatedRoute, useValue: { queryParamMap: params } }],
    }).compileComponents();
    // L'adresse est la source de vérité : naviguer change les paramètres.
    vi.spyOn(TestBed.inject(Router), 'navigate').mockImplementation((_, extras) => {
      params.next(convertToParamMap(Object.fromEntries(Object.entries(extras!.queryParams!).map(([k, v]) => [k, String(v)]))));
      return Promise.resolve(true);
    });
    fixture = TestBed.createComponent(MarketplaceComponent);
    fixture.detectChanges();
    fixture.detectChanges();
  };

  beforeEach(() => {
    narrow = false;
    vi.resetAllMocks();
    api.settings.mockReturnValue(of({ verified: true, displayName: 'Agence du Détroit', zones: [{ city: 'Tanger', district: 'Malabata' }, { city: 'Tanger', district: 'Achakar' }] }));
    api.market.mockReturnValue(of([request(7, { invited: true }), request(8, { propertyType: 'Terrain', rooms: null })]));
    api.direct.mockReturnValue(of([]));
    api.proposals.mockReturnValue(of([proposal(31, { unread: 2 }), proposal(32, { status: 'MPROP_DECLINED' })]));
    api.mandates.mockReturnValue(of([mandate(9)]));
    api.thread.mockReturnValue(of({ proposalId: 31, masked: true, closed: false, messages: [{ id: 1, side: 'OWNER', authorName: null, body: 'Qui fera les visites ?', createdAt: '2026-12-16T17:22:00' }] }));
    api.offers.mockReturnValue(of([]));
    api.mandateSignature.mockReturnValue(NEVER);
    api.mandateDocument.mockReturnValue(NEVER);
    valuations.requestPage.mockReturnValue(throwError(() => ({ status: 403 })));
  });
  afterEach(() => vi.unstubAllGlobals());

  it('shows the list, the request and the answer side by side', async () => {
    await start();
    expect(text()).toContain('Vos zones : Malabata et Achakar.');
    expect(text()).toContain('2 demandes dans vos zones');
    expect(text()).toContain('3 acheteurs chez vous');
    expect(text()).toContain('78 sur 100');
    expect(text()).toContain('Le propriétaire vous invite');
    expect(text()).toContain('Identité vérifiée, titre foncier non vérifié');
    expect(text()).toContain('[coordonnées masquées]');
    expect(button('Envoyer la proposition')).toBeDefined();
    expect(button('Je ne peux pas')).toBeUndefined();
  });

  it('sends the proposal with the accepted mandate type, then shows it in place', async () => {
    await start();
    const answer = child(MarketplaceAnswerComponent);
    expect(answer.draft().mandateType).toBe('EXCLUSIVE');
    answer.draft().commissionValue = '2';
    api.propose.mockReturnValue(of(request(7, { canPropose: false, myProposal: proposal(40, { requestId: 7 }) })));
    answer.propose();
    fixture.detectChanges();
    expect(api.propose).toHaveBeenCalledWith(7, expect.objectContaining({ mandateType: 'EXCLUSIVE', durationMonths: 3, commissionKind: 'PERCENT', commissionValue: 2, message: null }));
    expect(text()).toContain('Le propriétaire compare les propositions');
    expect(button('Retirer la proposition')).toBeDefined();
    expect(fixture.componentInstance.proposals().map(p => p.id)).toEqual([40, 31, 32]);
  });

  it('takes the calculated range into the proposal and sends it with the mention', async () => {
    valuations.requestPage.mockReturnValue(of(VALUATION_PAGE));
    await start();
    fixture.detectChanges();
    const answer = child(MarketplaceAnswerComponent);
    expect(text()).toContain('Le propriétaire ne lit rien de cette estimation tant que vous n’avez pas envoyé votre proposition.');
    expect(answer.rangeSource()).toBeNull();

    button('Reprendre la fourchette')!.click();
    fixture.detectChanges();

    expect([answer.draft().estimateMin, answer.draft().estimateMax]).toEqual([1320000, 1560000]);
    expect(answer.rangeSource()).toBe('CALCULATION');
    expect(text()).toContain('Fourchette reprise du calcul. Le propriétaire lira : « Calculé sur des prix affichés, pas sur des prix de vente. »');

    answer.draft().commissionValue = '2';
    api.propose.mockReturnValue(of(request(7, { canPropose: false, myProposal: proposal(40, { requestId: 7, estimateMin: 1320000, estimateMax: 1560000, estimateFromCalculation: true }) })));
    answer.propose();
    fixture.detectChanges();

    expect(api.propose).toHaveBeenCalledWith(7, expect.objectContaining({ estimateMin: 1320000, estimateMax: 1560000, valuationId: 9 }));
    expect(text()).toContain('1 320 000 à 1 560 000 MADCalculé sur des prix affichés, pas sur des prix de vente.');
  });

  it('sends a changed amount without the mention, and a hand-typed one without any estimation', async () => {
    valuations.requestPage.mockReturnValue(of(VALUATION_PAGE));
    await start();
    fixture.detectChanges();
    const answer = child(MarketplaceAnswerComponent);
    answer.draft().commissionValue = '2';
    api.propose.mockReturnValue(of(request(7, { canPropose: false, myProposal: proposal(40, { requestId: 7 }) })));

    button('Reprendre la fourchette')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    const label = Array.from(el().querySelectorAll('label')).find(l => l.textContent!.trim() === 'Estimation haute (MAD)')!;
    const high = el().querySelector<HTMLInputElement>(`#${label.getAttribute('for')}`)!;
    high.value = '1600000';
    high.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();

    expect(answer.rangeSource()).toBe('CHANGED');
    expect(text()).toContain('Montants modifiés : la proposition partira avec vos montants, sans la mention du calcul.');
    answer.propose();
    expect(api.propose).toHaveBeenCalledWith(7, expect.objectContaining({ estimateMin: 1320000, estimateMax: 1600000, valuationId: null }));
  });

  it('writes a proposal without the estimation block when the module is closed for the agency', async () => {
    await start();
    fixture.detectChanges();
    const answer = child(MarketplaceAnswerComponent);

    expect(valuations.requestPage).toHaveBeenCalledWith(7);
    expect(button('Estimer ce bien')).toBeUndefined();
    expect(button('Reprendre la fourchette')).toBeUndefined();
    expect(button('Envoyer la proposition')).toBeDefined();
    answer.draft().commissionValue = '2';
    api.propose.mockReturnValue(of(request(7, { canPropose: false, myProposal: proposal(40, { requestId: 7 }) })));
    answer.propose();
    expect(api.propose).toHaveBeenCalledWith(7, expect.objectContaining({ valuationId: null }));
  });

  it('keeps an unfinished answer while another request is read', async () => {
    await start();
    const answer = child(MarketplaceAnswerComponent);
    answer.draft().message = 'Nous vendons à Malabata depuis dix ans.';
    fixture.componentInstance.open(8);
    fixture.detectChanges();
    expect(answer.draft().message).toBe('');
    fixture.componentInstance.open(7);
    fixture.detectChanges();
    expect(answer.draft().message).toBe('Nous vendons à Malabata depuis dix ans.');
  });

  it('asks for an amount when the commission becomes a fixed price', async () => {
    await start();
    const answer = child(MarketplaceAnswerComponent);
    answer.setKind('FLAT');
    expect(answer.draft().commissionValue).toBeNull();
    expect(answer.valid()).toBe(false);
  });

  it('opens on the direct requests that wait, and stops counting one once declined', async () => {
    api.direct.mockReturnValue(of([request(5, { direct: true })]));
    await start();
    expect(text()).toContain('1 propriétaire vous a choisi');
    api.declineDirect.mockReturnValue(of(request(5, { direct: true, declined: true, answerBefore: null })));
    button('Je ne peux pas')!.click();
    fixture.detectChanges();
    expect(api.declineDirect).toHaveBeenCalledWith(5);
    expect(text()).toContain('Déclinée');
    expect(text()).toContain('Vous pouvez encore proposer');
    expect(fixture.componentInstance.tabs().find(t => t.value === 'directes')!.badge).toBeUndefined();
    expect(fixture.componentInstance.tab()).toBe('directes');
  });

  it('reads the exchanges next to the proposal and clears the unread count', async () => {
    await start({ onglet: 'propositions' });
    expect(text()).toContain('Qui fera les visites ?');
    expect(text()).toContain('2 %, payée par le propriétaire');
    expect(fixture.componentInstance.tabs().find(t => t.value === 'propositions')!.badge).toBeUndefined();
  });

  it('on a phone, opens nothing by itself, so nothing is marked as read', async () => {
    narrow = true;
    await start({ onglet: 'propositions' });
    expect(api.thread).not.toHaveBeenCalled();
    button('Villa à vendre')!.click();
    fixture.detectChanges();
    expect(api.thread).toHaveBeenCalledWith(31);
    expect(fixture.componentInstance.opened()).toBe(true);
    button('Retour à la liste')!.click();
    expect(fixture.componentInstance.opened()).toBe(false);
  });

  it('warns before withdrawing, since it is final', async () => {
    await start({ onglet: 'propositions' });
    button('Retirer la proposition')!.click();
    fixture.detectChanges();
    expect(api.withdraw).not.toHaveBeenCalled();
    expect(text()).toContain('Vous ne pourrez plus en faire');
    api.withdraw.mockReturnValue(of(proposal(31, { status: 'MPROP_WITHDRAWN' })));
    button('Oui, la retirer')!.click();
    fixture.detectChanges();
    expect(api.withdraw).toHaveBeenCalledWith(31);
    expect(text()).toContain('Vous avez retiré votre proposition');
  });

  it('says who follows a proposal made by a colleague, without its exchanges', async () => {
    api.market.mockReturnValue(of([request(7, { canPropose: false, myProposal: proposal(99, { requestId: 7, agentName: 'Yassine' }) })]));
    await start();
    expect(text()).toContain('Yassine suit cette proposition');
    expect(button('Retirer la proposition')).toBeUndefined();
    expect(api.thread).not.toHaveBeenCalled();
  });

  it('opens the line of an alert: a proposal, or a request that left the list', async () => {
    await start({ proposition: '32' });
    expect(fixture.componentInstance.tab()).toBe('propositions');
    expect(fixture.componentInstance.selectedId()).toBe(32);

    TestBed.resetTestingModule();
    api.request.mockReturnValue(of(request(50, { canPropose: false, cannotProposeReason: 'REQUEST_CLOSED: cette demande n\'accepte plus de proposition.' })));
    await start({ demande: '50' });
    expect(api.request).toHaveBeenCalledWith(50);
    expect(text()).toContain("Cette demande n'accepte plus de proposition.");
  });

  it('goes back to the list when the line is not accessible', async () => {
    api.request.mockReturnValue(throwError(() => ({ status: 404 })));
    await start({ demande: '51' });
    fixture.detectChanges();
    expect(params.value.has('demande')).toBe(false);
    expect(fixture.componentInstance.selectedId()).toBe(7);
  });

  it('shows the mandate with the owner, its progress and the offers', async () => {
    api.offers.mockReturnValue(of([OFFER]));
    await start({ onglet: 'mandats' });
    expect(el().querySelector('a[href="tel:+212661000002"]')).not.toBeNull();
    expect(text()).toContain('14 rue de la Kasbah, Marshan, Tanger');
    expect(text()).toContain('Annonce en ligne');
    expect(text()).toContain('Offre en attente de réponse');
    expect(text()).toContain('Couple, prêt accordé, transmise le 15 décembre');

    const panel = child(MarketplaceMandateComponent);
    panel.offer = { amount: '1400000', buyerSummary: ' Famille ', conditions: '', validUntil: '' };
    api.submitOffer.mockReturnValue(of([{ ...OFFER, id: 4, amount: 1400000 }, OFFER]));
    panel.submitOffer();
    expect(api.submitOffer).toHaveBeenCalledWith(9, { amount: 1400000, buyerSummary: 'Famille', conditions: null, validUntil: null });
    api.withdrawOffer.mockReturnValue(of([{ ...OFFER, status: 'OFFER_WITHDRAWN' }]));
    panel.withdraw(OFFER);
    expect(api.withdrawOffer).toHaveBeenCalledWith(9, 3);
  });

  it('follows the latest offer, not an older counter-offer', async () => {
    api.offers.mockReturnValue(of([{ ...OFFER, id: 4, amount: 1395000 }, { ...OFFER, status: 'OFFER_COUNTERED', counterAmount: 1395000 }]));
    await start({ onglet: 'mandats' });
    expect(text()).toContain('Offre en attente de réponse');
    expect(text()).not.toContain('Le propriétaire propose un autre prix');
  });

  it('withdraws no offer once the mandate is over', async () => {
    api.mandates.mockReturnValue(of([mandate(9, { status: 'MANDATE_COMPLETED', endedAt: '2026-12-17T10:00:00' })]));
    api.offers.mockReturnValue(of([{ ...OFFER, status: 'OFFER_ACCEPTED' }]));
    await start({ onglet: 'mandats', mandat: '9' });
    const panel = child(MarketplaceMandateComponent);
    expect(panel.offerRows().map(r => r.withdrawable)).toEqual([false]);
    expect(button('Retirer')).toBeUndefined();
  });

  it('asks why before ending a mandate', async () => {
    await start({ onglet: 'mandats' });
    button('Mettre fin au mandat')!.click();
    fixture.detectChanges();
    expect(api.endMandate).not.toHaveBeenCalled();
    const panel = child(MarketplaceMandateComponent);
    panel.endReason.set('DEAL_CLOSED_AGENCY');
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    panel.end();
    expect(api.endMandate).not.toHaveBeenCalled();
    expect(go).toHaveBeenCalledWith(['/pro/dossiers', 40], { queryParams: { conclure: 'gagne' } });
    panel.endReason.set('WITHDRAWN_AGENCY');
    api.endMandate.mockReturnValue(of(mandate(9, { status: 'MANDATE_TERMINATED', owner: null, endReason: 'WITHDRAWN_AGENCY', endedBy: 'AGENCY', endedAt: '2026-12-17T10:00:00' })));
    panel.end();
    fixture.detectChanges();
    expect(api.endMandate).toHaveBeenCalledWith(9, 'WITHDRAWN_AGENCY');
    expect(text()).toContain('Terminé par votre agence');
  });

  it('a mandate to sign shows the document and the paper option, not the offers', async () => {
    api.mandates.mockReturnValue(of([mandate(9, { status: 'MANDATE_PENDING_SIGNATURE', signedAt: null, annonceId: null, annonceStatus: null })]));
    await start({ onglet: 'mandats' });
    expect(text()).toContain('Mandat à signer');
    expect(text()).not.toContain('Offres transmises');
    api.markSigned.mockReturnValue(of(mandate(9, { annonceId: null, annonceStatus: null })));
    button('Déclarer le mandat signé')!.click();
    fixture.detectChanges();
    expect(button('Créer l’annonce')).toBeDefined();
    expect(text()).toContain('Offres transmises');
  });

  it('explains an empty tab, a failed load and an agency that is not verified', async () => {
    api.market.mockReturnValue(of([]));
    await start();
    expect(text()).toContain('Aucune demande dans vos zones');

    TestBed.resetTestingModule();
    api.market.mockReturnValue(throwError(() => new Error('500')));
    await start();
    expect(text()).toContain('n’a pas pu être chargée');

    TestBed.resetTestingModule();
    api.settings.mockReturnValue(of({ verified: false, zones: [] }));
    api.verification.mockReturnValue(throwError(() => new Error('500')));
    api.mandates.mockReturnValue(of([]));
    await start();
    expect(text()).toContain('pas encore vérifiée');
  });

  it('an agency that lost its verification keeps its mandates, without the market', async () => {
    api.settings.mockReturnValue(of({ verified: false, zones: [] }));
    api.verification.mockReturnValue(throwError(() => new Error('500')));
    await start({ onglet: 'bourse' });
    expect(text()).toContain('Vos mandats en cours restent ouverts');
    expect(text()).toContain('Karima Saidi');
    expect(text()).not.toContain('Demandes directes');
    expect(api.market).not.toHaveBeenCalled();
  });

  it('shows the kind of property in words, never its code', async () => {
    api.market.mockReturnValue(of([request(7, { propertyType: 'APARTMENT' })]));
    await start();
    expect(text()).toContain('Appartement à vendre');
    expect(text()).not.toContain('APARTMENT');
  });
});
