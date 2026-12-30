import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { SubscriptionSettingsComponent } from './subscription-settings.component';
import { BillingStatus, MessageQuotaStatus, SubscriptionView, founderApplies, mad, quote } from '../../services/billing-api.service';
import { REFERRAL_ENABLED } from '../../services/referral-api.service';
import { bannerMessage } from '../../components/subscription-banner.component';

const LIMITS = {
  messagesPerSeat: 100, aiRequestsPerSeat: 500, advancedAiRequestsPerSeat: 0, deeperAiThinking: false, aiReadsFiles: true,
  storageGbPerSeat: 5, signedMandatesPerSeat: 15, activeDossiersPerSeat: 5000, listingsPerSeat: 200,
  marketplaceProposalsPerSeat: 10, activeCampaigns: 20, scheduledReports: 10, apiRequestsPerMinute: 60, apiKeys: 2, mailAccountsPerSeat: 2,
};

// Grille par utilisateur du 2026-12-29 : 119, 189, 249 et 299 MAD HT par utilisateur et par mois.
const PLANS = [
  { plan: 'ESSENTIEL', label: 'Essentiel', seatMonthlyHtCents: 11900, seatAnnualMonthlyHtCents: 9500, limits: { ...LIMITS, messagesPerSeat: 50, aiRequestsPerSeat: 100 } },
  { plan: 'AGENCE', label: 'Agence', seatMonthlyHtCents: 18900, seatAnnualMonthlyHtCents: 15100, limits: LIMITS },
  { plan: 'PREMIUM', label: 'Premium', seatMonthlyHtCents: 24900, seatAnnualMonthlyHtCents: 19900, limits: { ...LIMITS, messagesPerSeat: 150, aiRequestsPerSeat: 1500 } },
  { plan: 'RESEAU', label: 'Réseau', seatMonthlyHtCents: 29900, seatAnnualMonthlyHtCents: 23900, limits: { ...LIMITS, messagesPerSeat: 200, aiRequestsPerSeat: 3000 } },
] as SubscriptionView['plans'];

const inDays = (n: number) => new Date(Date.now() + n * 86_400_000).toISOString();

const TRIAL: SubscriptionView = {
  state: 'TRIAL', plan: null, period: null, method: null, seats: null, members: 4,
  trialEndsAt: inDays(10), paidUntil: null, coveredUntil: inDays(10), readOnlyFrom: inDays(17), cancelAtPeriodEnd: false,
  openInvoice: null, transfer: null, cardAvailable: true, transferAvailable: true, canManage: true, plans: PLANS,
  annualDiscountPercent: 20, tvaPercent: 20, graceDays: 7,
};

describe('SubscriptionSettingsComponent', () => {
  let http: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  const AGENCY_QUOTA: MessageQuotaStatus = {
    period: '2027-03', whatsappMode: 'AGENCY', smsMode: null, counted: false, plan: 'AGENCE', seats: 8,
    includedUnits: 800, packUnits: 0, usedUnits: 0, remainingUnits: 800, smsUnits: 10, packSize: 500, packPriceHtCents: 25000,
  };

  function create(view: SubscriptionView, query: Record<string, string> = {}, quota: MessageQuotaStatus = AGENCY_QUOTA) {
    TestBed.configureTestingModule({
      imports: [SubscriptionSettingsComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: REFERRAL_ENABLED, useValue: false },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SubscriptionSettingsComponent);
    http.expectOne('/api/v1/billing/subscription').flush(view);
    http.expectOne('/api/v1/billing/invoices').flush([]);
    http.expectOne('/api/v1/message-quota').flush(quota);
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http.verify());

  it('montre l’essai, les quatre niveaux par utilisateur et le total TTC de la sélection', () => {
    const fixture = create(TRIAL);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Essai gratuit : 10 jours restants');
    expect(text(el)).toContain('Choisissez votre offre avant la fin de l’essai');
    expect(el.querySelectorAll('.sb-plan').length).toBe(4);
    expect(text(el)).toContain('189 MADHT par utilisateur et par mois');
    expect(text(el)).toContain('Premium');
    expect(text(el)).toContain('Recommandé');

    const cmp = fixture.componentInstance;
    // Sans offre : autant d'utilisateurs que de membres actifs.
    expect(cmp.seats()).toBe(4);
    cmp.period.set('ANNUAL');
    cmp.setSeats(6);
    fixture.detectChanges();
    expect(text(el)).toContain('151 MADHT par utilisateur et par mois');
    // Agence annuel, 6 utilisateurs : 6 × 151 × 12 HT, TVA 20 %.
    expect(cmp.total()).toEqual({ ht: 1_087_200, tva: 217_440, ttc: 1_304_640, monthlyHt: 90_600, founderDiscount: 0 });
    expect(text(el)).toContain('13 046,40 MAD TTC');
  });

  it('refuse moins d’utilisateurs que de membres actifs', () => {
    const fixture = create({ ...TRIAL, members: 5 });
    const cmp = fixture.componentInstance;
    cmp.plan.set('ESSENTIEL');
    cmp.setSeats(3);
    fixture.detectChanges();
    expect(cmp.canSubmit()).toBe(false);
    expect(text(fixture.nativeElement)).toContain('Votre agence compte 5 membres actifs');
    cmp.setSeats(5);
    expect(cmp.canSubmit()).toBe(true);
    cmp.setSeats(0);
    expect(cmp.seats()).toBe(1);
    cmp.setSeats(5000);
    expect(cmp.seats()).toBe(999);
  });

  it('émet la facture par virement et affiche le RIB à utiliser', () => {
    const fixture = create(TRIAL);
    const cmp = fixture.componentInstance;
    cmp.method.set('TRANSFER');
    cmp.submit();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/billing/subscription');
    expect(req.request.body).toEqual({ plan: 'AGENCE', period: 'MONTHLY', seats: 4, method: 'TRANSFER' });
    req.flush({
      checkoutUrl: null,
      view: {
        ...TRIAL, plan: 'AGENCE', period: 'MONTHLY', method: 'TRANSFER', seats: 10,
        openInvoice: { id: 7, number: 'ATL-2026-00012', amountTtcCents: 226800, dueAt: inDays(10), method: 'TRANSFER', periodStart: inDays(10) },
        transfer: { holder: 'Atlas SARL', bankName: 'Banque', rib: '011 780 0000000000000000 12', swift: null },
      },
    });
    http.expectOne('/api/v1/billing/invoices').flush([]);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Facture ATL-2026-00012 à régler');
    expect(text(el)).toContain('2 268 MAD TTC');
    expect(text(el)).toContain('011 780 0000000000000000 12');
    expect(text(el)).toContain('Offre Agence choisie : réglez la facture avant la fin de l’essai.');
    expect(text(el)).toContain('4 sur 10');
  });

  it('n’affiche un moyen de paiement que s’il est ouvert, et le manager ne fait que consulter', () => {
    const fixture = create({ ...TRIAL, cardAvailable: false, canManage: true });
    const card = fixture.nativeElement.querySelector('input[name="method"][value="CARD"]') as HTMLInputElement;
    expect(card.disabled).toBe(true);
    expect(fixture.componentInstance.method()).toBe('TRANSFER');
    expect(text(fixture.nativeElement)).toContain('Bientôt disponible.');
    TestBed.resetTestingModule();
    const manager = create({ ...TRIAL, canManage: false });
    expect(manager.nativeElement.querySelector('form')).toBeNull();
  });

  it('dit clairement la lecture seule', () => {
    const fixture = create({ ...TRIAL, state: 'READ_ONLY', coveredUntil: inDays(-10), readOnlyFrom: inDays(-3) });
    expect(text(fixture.nativeElement)).toContain('Agence en lecture seule depuis le');
    expect(text(fixture.nativeElement)).toContain('vos annonces en ligne');
  });

  it('montre les messages inclus du mois pour une agence sur le compte Atlas', () => {
    const fixture = create(TRIAL, {}, {
      ...AGENCY_QUOTA, whatsappMode: 'ATLAS', smsMode: 'ATLAS', counted: true,
      packUnits: 500, usedUnits: 1240, remainingUnits: 60,
    });
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('1240 sur 1300 messages utilisés ce mois, 60 restants.');
    expect(text(el)).toContain('Un SMS compte pour 10 messages.');
    expect(text(el)).toContain('pack de 500 messages');
  });

  it('dit qu’une agence sur ses propres comptes n’est pas comptée', () => {
    const fixture = create(TRIAL);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Vos messages passent par vos propres comptes WhatsApp et SMS');
    expect(text(el)).not.toContain('messages utilisés ce mois');
  });
});

describe('Abonnement : calculs et bandeau', () => {
  it('formate les montants en dirhams', () => {
    expect(mad(129000)).toBe('1\u00a0290\u00a0MAD');
    expect(mad(178560)).toBe('1\u00a0785,60\u00a0MAD');
    expect(quote(PLANS[0], 'MONTHLY', 1, 20)).toEqual({ ht: 11900, tva: 2380, ttc: 14280, monthlyHt: 11900, founderDiscount: 0 });
    // Un niveau n'est lié à aucun nombre d'agents : 20 utilisateurs en Essentiel.
    expect(quote(PLANS[0], 'MONTHLY', 20, 20).ht).toBe(238_000);
  });

  it('applique le prix fondateur comme le serveur : moitié du hors taxes, TVA sur le reste', () => {
    // 5 utilisateurs en Agence au prix fondateur : 945 MAD HT de remise sur 1 890.
    expect(quote(PLANS[1], 'MONTHLY', 10, 20, 50)).toEqual({ ht: 94500, tva: 18900, ttc: 113400, monthlyHt: 94500, founderDiscount: 94500 });
    const now = new Date('2026-12-10T09:00:00');
    const v = { ...TRIAL, founderOfferOpen: true, founderDiscountPercent: 50 } as SubscriptionView;
    expect(founderApplies(v, now)).toBe(true);
    expect(founderApplies({ ...v, founderOfferOpen: false }, now)).toBe(false);
    expect(founderApplies({ ...v, founderOfferOpen: false, founderUntil: '2027-12-01T00:00:00' }, now)).toBe(true);
    expect(founderApplies({ ...v, founderOfferOpen: false, founderUntil: '2026-12-01T00:00:00' }, now)).toBe(false);
  });

  it('ne montre le bandeau que lorsqu’il y a quelque chose à faire', () => {
    const now = new Date('2026-12-10T09:00:00');
    const s = (o: Partial<BillingStatus>): BillingStatus => ({
      state: 'TRIAL', coveredUntil: '2026-12-30T09:00:00', readOnlyFrom: null, cancelAtPeriodEnd: false, hasPlan: false, ...o,
    });
    expect(bannerMessage(s({}), now)).toBeNull();
    expect(bannerMessage(s({ coveredUntil: '2026-12-13T09:00:00' }), now)?.text).toContain('dans 3 jours');
    expect(bannerMessage(s({ coveredUntil: '2026-12-13T09:00:00', hasPlan: true }), now)).toBeNull();
    expect(bannerMessage(s({ state: 'PAYMENT_DUE', readOnlyFrom: '2026-12-15T09:00:00' }), now)?.tone).toBe('warning');
    expect(bannerMessage(s({ state: 'READ_ONLY' }), now)?.tone).toBe('error');
    expect(bannerMessage(s({ state: 'ACTIVE', coveredUntil: '2027-01-10T09:00:00' }), now)).toBeNull();
    expect(bannerMessage(s({ state: 'COMPLIMENTARY' }), now)).toBeNull();
  });
});
