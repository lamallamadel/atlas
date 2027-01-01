import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { OwnerRequestComponent } from '../owner/owner-request.component';
import { OwnerAcceptDialogComponent } from '../owner/owner-accept-dialog.component';
import { OwnerLinkComponent } from '../owner/owner-link.component';
import { OwnerMandateComponent } from '../owner/owner-mandate.component';
import { DsDialogService } from '../../design-system';
import { OwnerOfferDialogComponent } from '../owner/owner-offer-dialog.component';
import { AgencyMarketplaceProfileComponent } from './agency-marketplace-profile.component';
import { AuthService } from '../../services/auth.service';
import { of } from 'rxjs';
import type { MandateFollowUp, MandateOffer, MandateView, OwnerProposal, OwnerRequest, RecommendedAgency } from '../../services/mandate-api.service';
import { commissionLabel, ratingLabel } from '../../services/mandate-api.service';

const MANDATE: MandateView = {
  id: 9, propertyId: 1, agencyOrgId: 'ORG-A', agencyName: 'Agence du Détroit', mandateType: 'EXCLUSIVE', durationMonths: 3,
  commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER', status: 'MANDATE_ACTIVE',
  startsAt: '2026-11-20T10:00:00', endsAt: '2027-02-20T10:00:00', signedAt: '2026-11-22T10:00:00', dossierId: 40, annonceId: 55,
  owner: null, endReason: null, endedBy: null, endedAt: null,
};

const FOLLOW_UP: MandateFollowUp = {
  mandate: MANDATE, requestId: 7, proposalId: 31, propertyTitle: 'Appartement Malabata',
  listings: [{ annonceId: 55, title: 'Appartement Malabata vue mer', status: 'PUBLISHED', contacts: 4 }],
  events: [{ id: 1, type: 'APPOINTMENT_COMPLETED', content: 'Visite faite samedi, retour positif.', createdAt: '2026-11-24T16:00:00' }],
  offers: [],
  canEnd: true, endReasons: ['SOLD_BY_OWNER', 'SOLD_THIRD_PARTY', 'WITHDRAWN_OWNER'], canReview: false, review: null,
};

const OFFER: MandateOffer = {
  id: 3, amount: 1300000, currency: 'MAD', buyerSummary: 'Couple, prêt accordé', conditions: 'Signature sous 30 jours',
  validUntil: null, status: 'OFFER_PENDING', counterAmount: null, ownerComment: null, createdAt: '2026-11-26T10:00:00', decidedAt: null,
};

const RECOMMENDED: RecommendedAgency[] = [
  { orgId: 'ORG-A', name: 'Agence du Détroit', description: null, districts: ['Malabata'], rating: 4.6, reviews: 12, invited: false, proposed: true },
  { orgId: 'ORG-C', name: 'Agence Iberia', description: null, districts: [], rating: null, reviews: 0, invited: false, proposed: false },
];

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

const PROPOSAL: OwnerProposal = {
  id: 31, agencyOrgId: 'ORG-A', agencyName: 'Agence du Détroit', agentName: 'Karim', mandateType: 'EXCLUSIVE',
  durationMonths: 3, commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER', services: ['PHOTOS'],
  estimateMin: 1350000, estimateMax: 1500000, message: null, status: 'MPROP_SENT', unread: 2, createdAt: '2026-11-25T10:00:00',
  agencyRating: 4.64, agencyReviews: 12,
};

const OWNER_REQUEST: OwnerRequest = {
  id: 7, propertyId: 1, propertyTitle: 'Appartement Malabata', visibility: 'MREQ_OPEN_MARKET', targetAgencyOrgId: null,
  targetAgencyName: null, objective: 'SALE', city: 'Tanger', district: 'Malabata', expectedPrice: 1450000, deadline: '3_MONTHS',
  mandateTypes: ['SIMPLE', 'EXCLUSIVE'], services: [], commissionNote: null, availability: null, languages: null, message: null,
  status: 'MREQ_OPEN', maxProposals: 5, openedAt: '2026-11-24T09:00:00', expiresAt: '2026-12-08T09:00:00', canOpenToMarket: false,
  proposals: [PROPOSAL, { ...PROPOSAL, id: 32, agencyName: 'Tanger Immo', mandateType: 'SIMPLE', status: 'MPROP_DECLINED', unread: 0 }],
  mandates: [],
};

let current: HttpTestingController | null = null;

function setup(params: Record<string, string>, extra: unknown[] = []) {
  const closed: unknown[] = [];
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: AuthService, useValue: { hasRole: () => false } },
      provideRouter([]),
      { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap(params) } } },
      { provide: DialogRef, useValue: { close: (v: unknown) => closed.push(v) } },
      ...extra as never[],
    ],
  });
  current = TestBed.inject(HttpTestingController);
  return { http: current, closed };
}

describe('Bourse aux mandats', () => {
  afterEach(() => {
    // Indices de performance publiés des agences : chargés en plus, sans effet sur ces parcours.
    current?.match(r => r.url.includes('/agencies/performance')).forEach(r => r.flush([]));
    current?.match(r => r.url.endsWith('/marketplace-profile/performance')).forEach(r => r.flush({ indicators: [] }));
    // Panneau du document de mandat et de sa signature : chargé en plus, testé à part.
    current?.match(r => /\/mandates\/\d+\/signature$/.test(r.url)).forEach(r => r.flush({ mode: 'PAPER', canSignOnline: false, blockedReason: 'ESIGN_DISABLED', templateVersion: 'v1', templateValidated: true, documentSha256: null, ownerSignedAt: null, agencySignedAt: null, agencySignerName: null, completed: false, signedDocumentSha256: null, level: 'SIMPLE', provider: null }));
    current?.match(r => /\/mandates\/\d+\/document$/.test(r.url)).forEach(r => r.flush({ html: '', documentSha256: 'x', templateVersion: 'v1', signed: false }));
    current?.verify();
    current = null;
  });

  it('formate la commission', () => {
    expect(commissionLabel('PERCENT', 2.5, 'SELLER')).toBe('2,5 % · Propriétaire');
    expect(commissionLabel('FLAT', 25000)).toContain('MAD');
  });

  it('le propriétaire compare les propositions et lit les échanges', () => {
    const { http } = setup({ id: '7' });
    const fixture = TestBed.createComponent(OwnerRequestComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/owner/mandate-requests/7').flush(OWNER_REQUEST);
    http.expectOne('/api/v1/owner/mandate-requests/7/recommended').flush([]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Agence du Détroit');
    expect(text(el)).toContain('Karim · 4,6 / 5 · 12 avis');
    expect(text(el)).toContain('Échanger (2)');
    // Une proposition refusée ne propose plus d'action.
    expect(fixture.componentInstance.pending(OWNER_REQUEST.proposals[1])).toBe(false);
    expect(fixture.componentInstance.pending(PROPOSAL)).toBe(true);

    fixture.componentInstance.openThread(PROPOSAL);
    http.expectOne('/api/v1/owner/proposals/31/messages').flush({
      proposalId: 31, masked: true, closed: false,
      messages: [{ id: 1, side: 'AGENCY', authorName: 'Agence', body: 'Appelez [coordonnées masquées]', createdAt: '2026-11-25T10:05:00' }],
    });
    fixture.detectChanges();
    expect(text(el)).toContain('masqués');
    expect(fixture.componentInstance.items()[0].author).toBe('AGENCY');
    expect(fixture.componentInstance.req()!.proposals[0].unread).toBe(0);
  });

  it('le propriétaire lit la mention du calcul sous la fourchette, et rien sous une fourchette saisie', () => {
    const { http } = setup({ id: '7' });
    const fixture = TestBed.createComponent(OwnerRequestComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/owner/mandate-requests/7').flush({
      ...OWNER_REQUEST, proposals: [{ ...PROPOSAL, estimateFromCalculation: true }, { ...PROPOSAL, id: 32, agencyName: 'Tanger Immo', estimateFromCalculation: false }],
    });
    http.expectOne('/api/v1/owner/mandate-requests/7/recommended').flush([]);
    fixture.detectChanges();
    const mentions = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('dd'))
      .map(dd => text(dd)).filter(t => t.includes('1 350 000'));
    expect(mentions).toEqual([
      '1 350 000 – 1 500 000 MADCalculé sur des prix affichés, pas sur des prix de vente.',
      '1 350 000 – 1 500 000 MAD',
    ]);
  });

  it('la fenêtre « Confier mon bien » redit la mention du calcul', () => {
    setup({}, [{ provide: DIALOG_DATA, useValue: { ...PROPOSAL, estimateFromCalculation: true } }]);
    const fixture = TestBed.createComponent(OwnerAcceptDialogComponent);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Calculé sur des prix affichés, pas sur des prix de vente.');
  });

  it('la fenêtre « Confier mon bien » ne dit rien du calcul pour une fourchette saisie', () => {
    setup({}, [{ provide: DIALOG_DATA, useValue: PROPOSAL }]);
    const fixture = TestBed.createComponent(OwnerAcceptDialogComponent);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).not.toContain('Calculé sur des prix affichés');
  });

  it('accepter demande le code puis le confirme', () => {
    const { http, closed } = setup({}, [{ provide: DIALOG_DATA, useValue: PROPOSAL }]);
    const fixture = TestBed.createComponent(OwnerAcceptDialogComponent);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('et à elle seule');
    fixture.componentInstance.sendCode();
    http.expectOne('/api/v1/owner/proposals/31/accept/start').flush({ channel: 'WHATSAPP' });
    expect(fixture.componentInstance.step()).toBe('code');
    fixture.componentInstance.code = ' 123456 ';
    fixture.componentInstance.confirm();
    const req = http.expectOne('/api/v1/owner/proposals/31/accept');
    expect(req.request.body).toEqual({ code: '123456' });
    req.flush({ id: 9 });
    expect(closed).toEqual([{ id: 9 }]);
  });

  it('les liens courts des alertes mènent au contact ou à la demande', () => {
    for (const [ref, target] of [['c12', ['/proprietaire/contacts', '12']], ['d5', ['/proprietaire/demandes', '5']], ['m9', ['/proprietaire/mandats', '9']], ['b4', ['/proprietaire/biens', '4']], ['x', ['/proprietaire']]] as const) {
      TestBed.resetTestingModule();
      setup({ ref });
      const nav = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      TestBed.createComponent(OwnerLinkComponent).detectChanges();
      expect(nav).toHaveBeenCalledWith(target, { replaceUrl: true });
    }
  });

  // ---------------------------------------------------------------- lot C

  it('note moyenne arrondie, et rien sans avis', () => {
    expect(ratingLabel(4.64, 12)).toBe('4,6 / 5 · 12 avis');
    expect(ratingLabel(null, 0)).toBeNull();
    expect(ratingLabel(5, 0)).toBeNull();
  });

  it('le propriétaire invite une agence recommandée', () => {
    const { http } = setup({ id: '7' });
    const fixture = TestBed.createComponent(OwnerRequestComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/owner/mandate-requests/7').flush({ ...OWNER_REQUEST, proposals: [] });
    http.expectOne('/api/v1/owner/mandate-requests/7/recommended').flush(RECOMMENDED);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Agences recommandées');
    expect(text(el)).toContain('A proposé');
    expect(text(el)).toContain('Toute la ville');
    fixture.componentInstance.invite(RECOMMENDED[1]);
    const req = http.expectOne('/api/v1/owner/mandate-requests/7/invitations');
    expect(req.request.body).toEqual({ agencyOrgId: 'ORG-C' });
    req.flush([RECOMMENDED[0], { ...RECOMMENDED[1], invited: true }]);
    fixture.detectChanges();
    expect(text(el)).toContain('Invitée');
  });

  it("pas de recommandations pour une demande adressée à une seule agence", () => {
    const { http } = setup({ id: '7' });
    TestBed.createComponent(OwnerRequestComponent).detectChanges();
    http.expectOne('/api/v1/owner/mandate-requests/7').flush({ ...OWNER_REQUEST, visibility: 'MREQ_DIRECT' });
    http.expectNone('/api/v1/owner/mandate-requests/7/recommended');
  });

  it('le propriétaire suit son mandat puis y met fin avec un motif', () => {
    const closed = { closed: of('SOLD_BY_OWNER') };
    const { http } = setup({ id: '9' }, [{ provide: DsDialogService, useValue: { open: () => closed } }]);
    const fixture = TestBed.createComponent(OwnerMandateComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/owner/mandates/9').flush(FOLLOW_UP);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Visite faite');
    expect(text(el)).toContain('Visite faite samedi, retour positif.');
    expect(text(el)).toContain('4 contacts reçus');
    expect(text(el)).toContain('Vous pourrez noter l');

    fixture.componentInstance.end();
    const req = http.expectOne('/api/v1/owner/mandates/9/end');
    expect(req.request.body).toEqual({ reason: 'SOLD_BY_OWNER' });
    req.flush({
      ...FOLLOW_UP, canEnd: false, endReasons: [], canReview: true,
      mandate: { ...MANDATE, status: 'MANDATE_TERMINATED', endReason: 'SOLD_BY_OWNER', endedBy: 'OWNER', endedAt: '2026-11-26T10:00:00' },
    });
    fixture.detectChanges();
    expect(text(el)).toContain('Vendu ou loué par le propriétaire');
    expect(text(el)).toContain('Publier mon avis');
  });

  it("l'avis part une seule fois, avec la note choisie", () => {
    const { http } = setup({ id: '9' });
    const fixture = TestBed.createComponent(OwnerMandateComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/owner/mandates/9').flush({ ...FOLLOW_UP, canEnd: false, canReview: true, mandate: { ...MANDATE, status: 'MANDATE_COMPLETED' } });
    const c = fixture.componentInstance;
    c.rating = 5;
    c.comment = '  Vendu en 6 semaines.  ';
    c.review();
    const req = http.expectOne('/api/v1/owner/mandates/9/review');
    expect(req.request.body).toEqual({ rating: 5, comment: 'Vendu en 6 semaines.' });
    req.flush({ ...FOLLOW_UP, canEnd: false, canReview: false, review: { rating: 5, comment: 'Vendu en 6 semaines.', createdAt: '2026-11-26T10:00:00' } });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('5 / 5');
    expect(text(fixture.nativeElement)).not.toContain('Publier mon avis');
  });

  it('le propriétaire répond à une offre depuis le suivi du mandat', () => {
    const answer = { decision: 'COUNTER', counterAmount: 1400000, comment: 'Prix ferme' };
    const { http } = setup({ id: '9' }, [{ provide: DsDialogService, useValue: { open: () => ({ closed: of(answer) }) } }]);
    const fixture = TestBed.createComponent(OwnerMandateComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/owner/mandates/9').flush({ ...FOLLOW_UP, offers: [OFFER] });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Offres reçues');
    expect(text(el)).toContain('1 offre à examiner');
    expect(text(el)).toContain('Couple, prêt accordé');
    fixture.componentInstance.answer(OFFER);
    const req = http.expectOne('/api/v1/owner/mandates/9/offers/3/decision');
    expect(req.request.body).toEqual(answer);
    req.flush({ ...FOLLOW_UP, offers: [{ ...OFFER, status: 'OFFER_COUNTERED', counterAmount: 1400000, ownerComment: 'Prix ferme' }] });
    fixture.detectChanges();
    expect(text(el)).toContain('Contre-proposition');
    expect(text(el)).not.toContain('Répondre');
  });

  it("la contre-proposition doit dépasser l'offre ; accepter est bloqué si une offre l'est déjà", () => {
    const { closed } = setup({}, [{ provide: DIALOG_DATA, useValue: { offer: OFFER, agencyName: 'Agence du Détroit', acceptBlocked: true } }]);
    const fixture = TestBed.createComponent(OwnerOfferDialogComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    expect(c.options[0].disabled).toBe(true);
    c.decision.set('COUNTER');
    c.counter.set(1200000);
    expect(c.counterError()).toContain('supérieur');
    expect(c.valid()).toBe(false);
    c.counter.set('1450000');
    c.comment = '  Prix ferme ';
    expect(c.valid()).toBe(true);
    c.confirm();
    expect(closed).toEqual([{ decision: 'COUNTER', counterAmount: 1450000, comment: 'Prix ferme' }]);
  });

  it("le profil de l'agence montre sa note et ses avis", () => {
    const { http } = setup({}, [{ provide: AuthService, useValue: { hasRole: () => true } }]);
    const fixture = TestBed.createComponent(AgencyMarketplaceProfileComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/agency/marketplace-profile').flush({
      orgId: 'ORG-A', verified: true, displayName: 'Agence du Détroit', description: null, languages: [], propertyTypes: [],
      transactions: ['SALE'], zones: [{ city: 'Tanger', district: null }], rating: 4.5, reviews: 2,
      recentReviews: [{ rating: 5, comment: 'Vendu en 6 semaines.', createdAt: '2027-01-12T10:00:00' }, { rating: 4, comment: null, createdAt: '2026-12-01T10:00:00' }],
    });
    fixture.detectChanges();
    const el = text(fixture.nativeElement);
    expect(el).toContain('4,5 / 5 · 2 avis');
    expect(el).toContain('Vendu en 6 semaines.');
  });
});
