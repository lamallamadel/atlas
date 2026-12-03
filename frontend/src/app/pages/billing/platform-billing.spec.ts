import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { PlatformBillingComponent } from './platform-billing.component';
import { PlatformRow } from '../../services/billing-api.service';

const row = (o: Partial<PlatformRow>): PlatformRow => ({
  orgId: 'ORG-A', agencyName: 'Agence A', state: 'TRIAL', status: 'TRIAL', plan: null, period: null, method: null,
  coveredUntil: '2026-12-20T00:00:00', cancelAtPeriodEnd: false, openInvoice: null, ...o,
});

describe('PlatformBillingComponent', () => {
  let http: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [PlatformBillingComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('met les virements à rapprocher en tête et enregistre un virement reçu', () => {
    const fixture = TestBed.createComponent(PlatformBillingComponent);
    http.expectOne('/api/v1/admin/billing').flush([
      row({ orgId: 'ORG-A', agencyName: 'Agence A' }),
      row({
        orgId: 'ORG-B', agencyName: 'Agence B', status: 'ACTIVE', plan: 'AGENCE', period: 'MONTHLY', method: 'TRANSFER',
        openInvoice: { id: 9, number: 'ATL-2026-00009', amountTtcCents: 154800, dueAt: '2026-12-20T00:00:00', method: 'TRANSFER', periodStart: '2026-12-20T00:00:00' },
      }),
    ]);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const names = Array.from(el.querySelectorAll('.pb-name')).map((n) => n.textContent);
    expect(names).toEqual(['Agence B', 'Agence A']);
    expect(text(el)).toContain('ATL-2026-00009');
    expect(el.querySelector('.pb-kpis dd')!.textContent).toBe('1');

    const cmp = fixture.componentInstance;
    const b = cmp.rows()[0];
    cmp.startPay(b);
    cmp.markPaid(b);
    expect(cmp.refError()).toContain('référence');
    cmp.reference = 'VIR-1';
    cmp.markPaid(b);
    const req = http.expectOne('/api/v1/admin/billing/invoices/9/paid');
    expect(req.request.body.reference).toBe('VIR-1');
    req.flush({ ...b, state: 'ACTIVE', openInvoice: null });
    expect(cmp.pending().length).toBe(0);
  });
});
