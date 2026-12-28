import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Customer } from '../../services/people-api.service';
import { ClientsComponent } from './clients.component';

const page = <T>(content: T[], total = content.length) => ({ content, page: 0, size: 20, totalElements: total, totalPages: total ? 1 : 0 });
const couple: Customer = {
  id: 4, displayName: 'Youssef et Nadia Benali', active: true,
  contacts: [{ contactId: 7, displayName: 'Youssef Benali', role: 'HOLDER' }, { contactId: 8, displayName: 'Nadia Benali', role: 'CO_HOLDER' }],
  accounts: [
    { id: 11, kind: 'SALE', status: 'CLOSED', dossierId: 3, openedAt: '2025-03-12T10:00:00', closedAt: '2025-06-01T10:00:00', closeReason: null, next: [] },
    { id: 12, kind: 'PURCHASE', status: 'ACTIVE', dossierId: 9, openedAt: '2026-12-03T10:00:00', closedAt: null, closeReason: null, next: ['CLOSED'], property: 'F4 Maârif', agent: 'Salma Idrissi' },
  ],
  space: { state: 'ACTIVE', until: '2027-01-03T10:00:00' },
};

describe('Clients et comptes', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  const flushStages = () => {
    http.expectOne((r) => r.url === '/api/v1/leads').flush(page([], 12));
    http.expectOne((r) => r.url === '/api/v1/opportunities').flush(page([], 5));
    http.expectOne((r) => r.url === '/api/v1/contacts').flush(page([], 40));
  };

  it('ne liste que les clients, avec leurs comptes, et compte chaque étape de la relation', () => {
    const f = TestBed.createComponent(ClientsComponent);
    f.detectChanges();
    const customers = http.match((r) => r.url === '/api/v1/customers');
    expect(customers.length).toBe(2);
    customers.forEach((r) => r.flush(page([couple])));
    flushStages();
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const row = el.querySelector('table[aria-label="Clients"] tbody tr')!;
    expect(row.textContent).toContain('Youssef et Nadia Benali');
    expect(row.textContent).toContain('2 titulaires');
    expect(row.textContent).toContain('Vente');
    expect(row.textContent).toContain('Clos');
    expect(row.textContent).toContain('Achat');
    expect(row.textContent).toContain('F4 Maârif');
    expect(row.textContent).toContain('Accès actif');
    expect(row.textContent).toContain('Salma Idrissi');
    expect(row.querySelector('a')!.getAttribute('href')).toBe('/pro/contacts/7');
    expect(Array.from(row.querySelectorAll('td')).map((td) => td.getAttribute('data-label'))).toEqual(['Client depuis', 'Comptes', 'Espace client', 'Agent', 'État']);
    expect(f.componentInstance.since(couple)).toBe('2025-03-12T10:00:00');
    expect(f.componentInstance.stages()).toEqual({ leads: 12, opportunities: 5, customers: 1, contacts: 40 });
    expect(el.querySelector('[aria-label="Du premier message au client"]')!.textContent).toContain('à Gagné ou mandat signé');
  });

  it('une étape qui ne se charge pas affiche un tiret', () => {
    const f = TestBed.createComponent(ClientsComponent);
    f.detectChanges();
    http.match((r) => r.url === '/api/v1/customers').forEach((r) => r.flush(page([])));
    http.expectOne((r) => r.url === '/api/v1/leads').flush('x', { status: 500, statusText: 'Erreur' });
    http.expectOne((r) => r.url === '/api/v1/opportunities').flush(page([], 2));
    http.expectOne((r) => r.url === '/api/v1/contacts').flush(page([], 3));
    f.detectChanges();
    expect(f.componentInstance.stages().leads).toBeNull();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Aucun client pour l’instant');
  });
});
