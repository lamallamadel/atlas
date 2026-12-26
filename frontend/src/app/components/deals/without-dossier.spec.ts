import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ContactConsentsComponent } from './contact-consents.component';
import { ManagementFeesComponent } from './management-fees.component';

describe('contact sans dossier', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  it('montre la dernière réponse par canal et en note une nouvelle', () => {
    const f = TestBed.createComponent(ContactConsentsComponent);
    f.componentRef.setInput('contactId', 3);
    f.detectChanges();
    const c = { orgId: 'A', channel: 'WHATSAPP', consentType: 'TRANSACTIONNEL', createdAt: '', updatedAt: '2026-12-26T10:00:00' };
    http.expectOne((r) => r.url === '/api/v1/consentements' && r.params.get('contactId') === '3')
      .flush([{ ...c, id: 2, dossierId: null, status: 'DENIED' }, { ...c, id: 1, dossierId: 9, status: 'GRANTED' }]);
    f.detectChanges();
    const rows = (f.nativeElement as HTMLElement).querySelectorAll('.cc-list li');
    expect(rows.length).toBe(1);
    expect(rows[0].textContent).toContain('Refusé');
    f.componentInstance.save();
    const sent = http.expectOne({ method: 'POST', url: '/api/v1/consentements' }).request.body;
    expect(sent.contactId).toBe(3);
    expect(sent.dossierId).toBeUndefined();
  });

  it('prépare un mois de gestion sur le compte', () => {
    const f = TestBed.createComponent(ManagementFeesComponent);
    f.componentRef.setInput('account', { id: 5, kind: 'MANAGEMENT', status: 'ACTIVE', dossierId: 9, openedAt: '', closedAt: null, closeReason: null, next: [] });
    f.detectChanges();
    http.expectOne('/api/v1/accounts/5/fee-requests').flush([]);
    const cmp = f.componentInstance;
    cmp.prepare();
    expect(cmp.error()).toContain('Montant');
    cmp.period = '2027-01';
    cmp.amount = '1 500,00';
    cmp.prepare();
    expect(http.expectOne({ method: 'POST', url: '/api/v1/accounts/5/fee-requests' }).request.body).toEqual({ period: '2027-01', amountHtCents: 150_000, tvaRate: 20 });
  });
});
