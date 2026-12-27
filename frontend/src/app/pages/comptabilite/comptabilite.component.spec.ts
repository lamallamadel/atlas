import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { ComptabiliteComponent } from './comptabilite.component';
import { AuthService } from '../../services/auth.service';
import type { AccountingReview } from '../../services/accounting-api.service';
import { feeRequest } from '../../components/fee-request-card/fee-request-card.component.spec';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

const REVIEW: AccountingReview = {
  operations: [{
    id: 41, operation: 'INVOICE', status: 'MANUAL_REVIEW', subject: 'Demande n° AT-ORG-7', requestId: 7, dossierId: 3,
    errorCode: 'ACCOUNTING_TOTALS_MISMATCH', message: 'Les totaux du logiciel diffèrent de ceux d’Atlas.', attempts: 1,
    since: '2026-12-21T09:00:00', actions: ['RETRY', 'LINK', 'HANDLED', 'CANCEL'],
  }],
  findings: [{
    id: 5, kind: 'RESIDUAL_MISMATCH', requestId: 8, dossierId: 4, subject: 'Facture INV/2026/00002', atlasValue: '12 000,00 MAD',
    remoteValue: '2 000,00 MAD', message: 'Le reste dû diffère dans le logiciel.', detectedAt: '2026-12-22T04:15:00',
  }],
  payments: [],
  total: 2,
};

describe('Page Comptabilité', () => {
  let http: HttpTestingController;
  let role = 'ACCOUNTANT';
  beforeEach(() => { role = 'ACCOUNTANT'; });

  async function create(url: string) {
    TestBed.configureTestingModule({
      imports: [ComptabiliteComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'pro/comptabilite', component: ComptabiliteComponent }]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } }],
    });
    http = TestBed.inject(HttpTestingController);
    await TestBed.inject(Router).navigateByUrl(url);
    const fixture = TestBed.createComponent(ComptabiliteComponent);
    fixture.detectChanges();
    return fixture;
  }

  function flushCounts() {
    http.match((r) => r.url === '/api/v1/fee-requests').forEach((r) =>
      r.flush(r.request.params.getAll('status')!.includes('DRAFT') ? [feeRequest()] : []));
    http.match('/api/v1/accounting/review').forEach((r) => r.flush(REVIEW));
  }

  it('lists the requests to validate ; the accountant sees the dossier number without a link', async () => {
    const fixture = await create('/pro/comptabilite');
    flushCounts();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Demande n° AT-ORG-7');
    expect(text(el)).toContain('Valider et envoyer au logiciel');
    expect(text(el)).toContain('dossier 3');
    expect(el.querySelector('a[href^="/pro/dossiers"]')).toBeNull();
  });

  it('gives the admin the link to the dossier', async () => {
    role = 'ADMIN';
    const fixture = await create('/pro/comptabilite');
    flushCounts();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('a[href="/pro/dossiers/3?onglet=facturation"]')).toBeTruthy();
  });

  it('shows apart what the software has not received yet, and never waits for a credit note payment', async () => {
    const fixture = await create('/pro/comptabilite?onglet=encaisser');
    http.match((r) => r.url === '/api/v1/fee-requests').forEach((r) => r.flush(r.request.params.getAll('status')!.includes('DRAFT') ? [] : [
      feeRequest({ id: 1, status: 'ISSUED', legalNumber: 'INV/1' }),
      feeRequest({ id: 2, status: 'ISSUED', legalNumber: 'RINV/1', kind: 'CREDIT_NOTE' }),
      feeRequest({ id: 3, status: 'ISSUING', title: 'Demande n° 3' }),
      feeRequest({ id: 4, status: 'ISSUED', legalNumber: 'OLD/1', replacedSoftware: 'Ancien' }),
    ]));
    http.match('/api/v1/accounting/review').forEach((r) => r.flush(REVIEW));
    fixture.detectChanges();
    const t = text(fixture.nativeElement);
    expect(t).toContain('Facture INV/1');
    expect(t).not.toContain('RINV/1');
    expect(t.indexOf('En cours d’envoi')).toBeGreaterThan(t.indexOf('Facture INV/1'));
    expect(t.indexOf('Demande n° 3')).toBeGreaterThan(t.indexOf('En cours d’envoi'));
    expect(t.indexOf('Facture OLD/1')).toBeGreaterThan(t.indexOf('Restées dans l’ancien logiciel comptable'));
    expect(fixture.componentInstance.counts().encaisser).toBe(1);
  });

  it('shows what the software refused and what the daily check found, and relaunches', async () => {
    const fixture = await create('/pro/comptabilite?onglet=traiter');
    flushCounts();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Facture · Demande n° AT-ORG-7');
    expect(text(el)).toContain('Les totaux du logiciel diffèrent de ceux d’Atlas.');
    expect(text(el)).toContain('Reste dû différent · Facture INV/2026/00002');
    expect(text(el)).toContain('Atlas : 12 000,00 MAD · logiciel : 2 000,00 MAD');

    fixture.componentInstance.act(REVIEW.operations[0], 'RETRY');
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/accounting/review/41/retry').flush({ ...REVIEW.operations[0], status: 'PENDING', actions: [] });
  });

  it('asks a numeric id before linking to a document of the software', async () => {
    const fixture = await create('/pro/comptabilite?onglet=traiter');
    flushCounts();
    const cmp = fixture.componentInstance;
    cmp.act(REVIEW.operations[0], 'LINK');
    cmp.formValue = 'INV/2026';
    cmp.confirm(REVIEW.operations[0]);
    http.expectNone('/api/v1/accounting/review/41/link');
    cmp.formValue = '4242';
    cmp.confirm(REVIEW.operations[0]);
    expect(http.expectOne('/api/v1/accounting/review/41/link').request.body).toEqual({ remoteId: 4242 });
  });
});
