import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ContactConsentsComponent } from './contact-consents.component';
import { ManagementContractComponent } from './management-contract.component';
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

  it('passe à une autre personne sans garder ses accords ni sa réponse en cours', () => {
    const f = TestBed.createComponent(ContactConsentsComponent);
    f.componentRef.setInput('contactId', 3);
    f.detectChanges();
    const c = { orgId: 'A', channel: 'WHATSAPP', consentType: 'TRANSACTIONNEL', createdAt: '', updatedAt: '2026-12-26T10:00:00', dossierId: null };
    http.expectOne((r) => r.params.get('contactId') === '3').flush([{ ...c, id: 1, status: 'GRANTED' }]);
    const cmp = f.componentInstance;
    cmp.open.set(true);
    cmp.form.status = 'DENIED' as never;
    f.componentRef.setInput('contactId', 4);
    f.detectChanges();
    // Rien de la première personne : ni ses accords, ni le formulaire ouvert, ni la réponse saisie.
    expect(cmp.consents()).toBeNull();
    expect(cmp.open()).toBe(false);
    expect(cmp.form.status).toBe('GRANTED');
    http.expectOne((r) => r.params.get('contactId') === '4').flush([]);
    expect(cmp.consents()).toEqual([]);
    cmp.save();
    expect(http.expectOne({ method: 'POST', url: '/api/v1/consentements' }).request.body.contactId).toBe(4);
  });

  it('prépare un mois de gestion sur le compte', () => {
    const f = TestBed.createComponent(ManagementFeesComponent);
    f.componentRef.setInput('account', { id: 5, kind: 'MANAGEMENT', status: 'ACTIVE', dossierId: 9, openedAt: '', closedAt: null, closeReason: null, next: [] });
    f.detectChanges();
    http.expectOne('/api/v1/accounts/5/fee-requests').flush([]);
    http.expectOne('/api/v1/accounts/5/management-contracts').flush([]);
    const cmp = f.componentInstance;
    cmp.prepare();
    expect(cmp.error()).toContain('Montant');
    cmp.period = '2027-01';
    cmp.amount = '1 500,00';
    cmp.prepare();
    expect(http.expectOne({ method: 'POST', url: '/api/v1/accounts/5/fee-requests' }).request.body).toEqual({ period: '2027-01', amountHtCents: 150_000, tvaRate: 20 });
  });

  it('crée un contrat au pourcentage puis dit ce qui sera préparé', () => {
    const f = TestBed.createComponent(ManagementContractComponent);
    f.componentRef.setInput('account', { id: 5, kind: 'MANAGEMENT', status: 'ACTIVE', dossierId: 9, openedAt: '', closedAt: null, closeReason: null, next: [] });
    f.detectChanges();
    http.expectOne('/api/v1/accounts/5/management-contracts').flush([]);
    const cmp = f.componentInstance;
    cmp.edit(null);
    cmp.save();
    expect(cmp.error()).toContain('Loyer');
    cmp.form.rent = '6 500';
    cmp.form.percent = '8,5';
    cmp.form.startsOn = '2027-01-01';
    cmp.save();
    const input = { feeMode: 'PERCENT', monthlyRentCents: 650_000, feePercent: 8.5, flatFeeCents: null, tvaRate: 20, startsOn: '2027-01-01', endsOn: null };
    const post = http.expectOne({ method: 'POST', url: '/api/v1/accounts/5/management-contracts' });
    expect(post.request.body).toEqual(input);
    post.flush({});
    http.expectOne({ method: 'GET', url: '/api/v1/accounts/5/management-contracts' })
      .flush([{ ...input, id: 1, accountId: 5, monthlyFeeCents: 55_250, ended: false, nextPeriod: '2027-01' }]);
    f.detectChanges();
    const text = (f.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('8,5 % du loyer');
    expect(text).toContain('552,50 MAD');
    expect(text).toContain('janvier 2027');
  });
});
