import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { DossierDealComponent } from '../../components/deals/dossier-deal.component';
import { Contact, CustomerAccount, Deal } from '../../services/people-api.service';
import { accountAction, contactName, contactRole } from '../../utils/people-view';
import { ContactsComponent } from './contacts.component';

const contact = (id: number, displayName: string | null): Contact => ({ id, displayName, firstName: null, lastName: null, phone: '0611', email: null, address: null, createdAt: '2026-12-26T10:00:00', confidential: false });
const account: CustomerAccount = { id: 5, kind: 'PURCHASE', status: 'OPEN', dossierId: 9, openedAt: '2026-12-26T10:00:00', closedAt: null, closeReason: null, next: ['ACTIVE', 'CLOSED'] };

describe('contacts et comptes', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  it('nomme les personnes et les actions en français', () => {
    expect(contactName(contact(1, null))).toBe('0611');
    expect(contactRole('NOTARY')).toBe('Notaire');
    expect(accountAction('SUSPENDED', 'ACTIVE')).toBe('Reprendre');
    expect(accountAction('OPEN', 'ACTIVE')).toBe('Démarrer');
  });

  it('liste les contacts avec leur fiche', async () => {
    const f = TestBed.createComponent(ContactsComponent);
    f.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/contacts').flush({ content: [contact(3, 'Samira Alami')], page: 0, size: 20, totalElements: 1, totalPages: 1 });
    f.detectChanges();
    const link = (f.nativeElement as HTMLElement).querySelector('.ct-row a')!;
    expect(link.textContent).toContain('Samira Alami');
    expect(link.getAttribute('href')).toBe('/pro/contacts/3');
  });

  it('propose le contact connu et attend le choix de l’agent', async () => {
    const deal: Deal = { converted: true, kind: 'PURCHASE', contact: contact(4, 'S. Alami'), others: [], accounts: [account], candidates: [contact(3, 'Samira Alami')] };
    const f = TestBed.createComponent(DossierDealComponent);
    f.componentRef.setInput('dossierId', 9);
    f.detectChanges();
    http.expectOne('/api/v1/dossiers/9/deal').flush(deal);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Est-ce la même personne');
    expect(el.textContent).toContain('Ouvert');

    f.componentInstance.choose(deal.candidates[0]);
    const put = http.expectOne('/api/v1/dossiers/9/deal/contact');
    expect(put.request.body).toEqual({ contactId: 3 });
    put.flush({ ...deal, contact: deal.candidates[0], candidates: [] });
    f.detectChanges();
    expect(el.textContent).not.toContain('Est-ce la même personne');
  });
});
