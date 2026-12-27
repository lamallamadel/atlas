import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { FeeRequestCardComponent } from './fee-request-card.component';
import { AuthService } from '../../services/auth.service';
import type { FeeRequest } from '../../services/accounting-api.service';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

export function feeRequest(extra: Partial<FeeRequest> = {}): FeeRequest {
  return {
    id: 7, atlasRef: 'AT-ORG-7', title: 'Demande n° AT-ORG-7', notice: 'Demande de facture, ne vaut pas facture',
    dossierId: 3, mandateId: null, kind: 'INVOICE', creditedRequestId: null, status: 'DRAFT', payer: null, sharePercent: null,
    salePriceCents: null,
    billingParty: { id: 1, kind: 'COMPANY', legalName: 'Société Revue SARL', addressLine: null, city: null, country: 'MA', ice: '001234567000089',
      taxId: null, rcNumber: null, rcCourt: null, email: null, phone: null, invoiceable: true },
    lines: [{ id: 70, position: 1, label: 'Honoraires de vente', feeKind: 'SALE_COMMISSION', quantity: 1, unitHtCents: 1_000_000, tvaRate: 20,
      totalHtCents: 1_000_000, totalTvaCents: 200_000, totalTtcCents: 1_200_000, creditedLineId: null }],
    totalHtCents: 1_000_000, totalTvaCents: 200_000, totalTtcCents: 1_200_000, paidCents: 0, creditedCents: 0, remainingCents: 1_200_000,
    reason: null, legalNumber: null, issuedAt: null, validatedAt: null, cancelReason: null, payments: [],
    ...extra,
  };
}

describe('Demande de facture d’honoraires', () => {
  let http: HttpTestingController;

  function create(role: string, request: FeeRequest) {
    TestBed.configureTestingModule({
      imports: [FeeRequestCardComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: AuthService, useValue: { hasRole: (r: string) => r === role } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(FeeRequestCardComponent);
    fixture.componentRef.setInput('request', request);
    fixture.detectChanges();
    return fixture;
  }

  it('says it is not an invoice before the software issued it, and lets only admin or accountant validate', () => {
    const agent = create('AGENT', feeRequest()).nativeElement as HTMLElement;
    expect(text(agent)).toContain('Demande de facture, ne vaut pas facture');
    expect(text(agent)).toContain('En préparation');
    expect(text(agent)).toContain('L’administrateur ou le comptable de l’agence valide la demande.');
    expect(text(agent)).not.toContain('Valider et envoyer au logiciel');
  });

  it('is read-only once its software was replaced', () => {
    const el = create('ACCOUNTANT', feeRequest({ status: 'ISSUED', legalNumber: 'INV/1', notice: null, replacedSoftware: 'Agence (https://a.odoo.com)' })).nativeElement as HTMLElement;
    expect(text(el)).toContain('Restée dans l’ancien logiciel, Agence (https://a.odoo.com)');
    expect(text(el)).not.toContain('Saisir un règlement');
    expect(text(el)).not.toContain('Émettre un avoir');
  });

  it('names the payer in French', () => {
    const el = create('AGENT', feeRequest({ payer: 'BUYER' })).nativeElement as HTMLElement;
    expect(text(el)).toContain('payeur : acquéreur ou locataire');
    expect(text(el)).not.toContain('BUYER');
  });

  it('validates for the accountant', () => {
    const fixture = create('ACCOUNTANT', feeRequest());
    expect(text(fixture.nativeElement)).toContain('Valider et envoyer au logiciel');
    let changed: FeeRequest | null = null;
    fixture.componentInstance.changed.subscribe((r) => (changed = r));
    fixture.componentInstance.validate();
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/fee-requests/7/validate').flush(feeRequest({ status: 'READY' }));
    expect(changed!.status).toBe('READY');
  });

  it('keeps the lines when a billing party is chosen, and saves typed amounts in cents', () => {
    const fixture = create('AGENT', feeRequest());
    const cmp = fixture.componentInstance;
    cmp.chooseParty({ ...feeRequest().billingParty!, id: 9 });
    expect(http.expectOne('/api/v1/fee-requests/7').request.body).toEqual({ billingPartyId: 9, lines: null });

    cmp.lines.set([{ label: 'Honoraires', feeKind: 'FLAT_FEE', quantity: 1, unitHt: '15 000,50', tvaRate: 20 }]);
    cmp.saveLines();
    expect(http.expectOne('/api/v1/fee-requests/7').request.body).toEqual({
      billingPartyId: null, lines: [{ label: 'Honoraires', feeKind: 'FLAT_FEE', quantity: 1, unitHtCents: 1_500_050, tvaRate: 20 }],
    });
  });

  it('shows the legal number of an issued invoice and records a check', () => {
    const issued = feeRequest({ status: 'ISSUED', legalNumber: 'INV/2026/00001', notice: null, issuedAt: '2026-12-20T10:00:00' });
    const fixture = create('ADMIN', issued);
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Facture INV/2026/00001');
    expect(text(el)).toContain('Reste dû');
    const cmp = fixture.componentInstance;
    cmp.open('payment');
    cmp.payment = { method: 'CHECK', amount: '2 000,00', paidOn: '2026-12-21', reference: '1234567', bank: 'Banque Populaire' };
    cmp.recordPayment();
    expect(http.expectOne('/api/v1/fee-requests/7/payments').request.body).toEqual({
      method: 'CHECK', amountCents: 200_000, paidOn: '2026-12-21', reference: '1234567', bank: 'Banque Populaire',
    });
  });

  it('asks a reason before a credit note', () => {
    const fixture = create('ACCOUNTANT', feeRequest({ status: 'ISSUED', legalNumber: 'INV/2026/00001', notice: null }));
    const cmp = fixture.componentInstance;
    cmp.open('credit');
    cmp.confirmReason();
    expect(cmp.error()).toBe('Indiquez le motif.');
    http.expectNone('/api/v1/fee-requests/7/credit-notes');
    cmp.reason = 'Erreur de prix';
    cmp.confirmReason();
    expect(http.expectOne('/api/v1/fee-requests/7/credit-notes').request.body).toEqual({ reason: 'Erreur de prix', lines: [] });
  });
});
