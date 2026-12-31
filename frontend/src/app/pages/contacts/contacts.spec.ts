import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { DossierDealComponent } from '../../components/deals/dossier-deal.component';
import { Contact, CustomerAccount, Deal } from '../../services/people-api.service';
import { accountAction, contactName, contactRole } from '../../utils/people-view';
import { ContactsComponent } from './contacts.component';
import { ContactDetailComponent } from './contact-detail.component';
import { AuthService } from '../../services/auth.service';

let admin = false;
const auth = { provide: AuthService, useValue: { hasRole: (r: string) => admin && r === 'ADMIN' } };

const contact = (id: number, displayName: string | null): Contact => ({ id, displayName, firstName: null, lastName: null, phone: '0611', email: null, address: null, createdAt: '2026-12-26T10:00:00', confidential: false });
const account: CustomerAccount = { id: 5, kind: 'PURCHASE', status: 'OPEN', dossierId: 9, openedAt: '2026-12-26T10:00:00', closedAt: null, closeReason: null, next: ['ACTIVE', 'CLOSED'] };

describe('contacts et comptes', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    admin = false;
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), auth] });
    http = TestBed.inject(HttpTestingController);
  });

  it('montre à l’administrateur les numéros illisibles à corriger (SF-31, EX-QDD-014)', () => {
    admin = true;
    const f = TestBed.createComponent(ContactsComponent);
    f.detectChanges();
    http.expectOne('/api/v1/contacts/unreadable-phones').flush({ total: 1, items: [{ contactId: 4, dossierId: null, name: 'Rachid', phone: 'abc' }] });
    http.expectOne((r) => r.url === '/api/v1/contacts').flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.detectChanges();
    const box = (f.nativeElement as HTMLElement).querySelector('[data-testid="ct-unreadable"]')!;
    expect(box.textContent).toContain('1 numéro qu’Atlas ne sait pas lire');
    expect(box.querySelector('a')!.getAttribute('href')).toBe('/pro/contacts/4');
  });

  it('montre un bouton d’import par onglet au responsable, aucun à l’agent (SF-03, EX-CRM-040, 046)', () => {
    const agentView = TestBed.createComponent(ContactsComponent);
    agentView.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/contacts').flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    agentView.detectChanges();
    expect((agentView.nativeElement as HTMLElement).textContent).not.toContain('Importer');

    admin = true;
    const f = TestBed.createComponent(ContactsComponent);
    f.detectChanges();
    http.expectOne('/api/v1/contacts/unreadable-phones').flush({ total: 0, items: [] });
    http.expectOne((r) => r.url === '/api/v1/contacts').flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Importer');
    expect(el.textContent).toContain('Imports récents');
    f.componentInstance.tab.set('societes');
    f.detectChanges();
    expect(f.componentInstance.importKind()).toBe('companies');
    expect(el.textContent).toContain('Importer des sociétés');
    f.componentInstance.tab.set('leads');
    f.detectChanges();
    expect(el.textContent).toContain('Importer des leads');
    f.componentInstance.tab.set('clients');
    f.detectChanges();
    expect(el.textContent).not.toContain('Imports récents');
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

  it('liste les leads avec leur dossier', async () => {
    const f = TestBed.createComponent(ContactsComponent);
    f.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/contacts').flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.componentInstance.tab.set('leads');
    f.componentInstance.load();
    http.expectOne((r) => r.url === '/api/v1/leads').flush({ content: [{ dossierId: 9, name: 'Omar', phone: '0612', email: null, leadSource: null, source: 'WEB', statusCode: 'CRM_NEW', agent: 'Amine', createdAt: '2026-12-26T10:00:00' }], page: 0, size: 20, totalElements: 1, totalPages: 1 });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.querySelector('.ct-row a')!.getAttribute('href')).toBe('/pro/dossiers/9');
    const cells = Array.from(el.querySelectorAll('.ct-row td')).map((td) => td.textContent?.trim());
    expect(cells).toEqual(expect.arrayContaining(['0612', 'Site web', 'Nouveau', 'Amine']));
    expect(f.componentInstance.count()).toBe('1 lead');
    // Sur téléphone, chaque valeur garde le nom de sa colonne.
    const table = el.querySelector('table[aria-label="Leads"]') as HTMLTableElement;
    expect(table.classList).toContain('ds-table-stack');
    const heads = Array.from(table.querySelectorAll('thead th')).map((th) => th.textContent?.trim());
    const labels = Array.from(table.querySelectorAll('tbody tr td')).map((td) => td.getAttribute('data-label'));
    expect(labels).toEqual(heads.slice(1));
  });

  it('liste les opportunités en cours, avec leur type et leur étape', async () => {
    const f = TestBed.createComponent(ContactsComponent);
    f.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/contacts').flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.componentInstance.tab.set('opportunites');
    f.componentInstance.kind.set('achat');
    f.componentInstance.load();
    const req = http.expectOne((r) => r.url === '/api/v1/opportunities');
    expect(req.request.params.get('state')).toBe('OPEN');
    expect(req.request.params.get('kind')).toBe('PURCHASE');
    req.flush({ content: [{ id: 1, kind: 'PURCHASE', dossierId: 9, name: 'Omar', statusCode: 'CRM_QUALIFIED', agent: 'Amine', createdAt: '2026-12-26T10:00:00' }], page: 0, size: 20, totalElements: 1, totalPages: 1 });
    f.detectChanges();
    const row = (f.nativeElement as HTMLElement).querySelector('.ct-row')!;
    expect(row.querySelector('a')!.getAttribute('href')).toBe('/pro/dossiers/9');
    expect(row.textContent).toContain('Achat');
    expect(row.textContent).not.toContain('CRM_');
  });

  it('propose le contact connu et attend le choix de l’agent', async () => {
    const deal: Deal = { converted: true, kind: 'PURCHASE', contact: contact(4, 'S. Alami'), others: [], accounts: [account], candidates: [contact(3, 'Samira Alami')], fromLead: true, campaign: null };
    const f = TestBed.createComponent(DossierDealComponent);
    f.componentRef.setInput('dossierId', 9);
    f.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/campaigns').flush({ content: [{ id: 2, name: 'Salon', startsOn: null, endsOn: null, leads: 0, qualified: 0, won: 0 }], page: 0, size: 20, totalElements: 1, totalPages: 1 });
    http.expectOne('/api/v1/dossiers/9/deal').flush(deal);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Est-ce la même personne');
    expect(el.textContent).toContain('Ouvert');

    expect(el.querySelector('select')!.textContent).toContain('Salon');
    f.componentInstance.choose(deal.candidates[0]);
    const put = http.expectOne('/api/v1/dossiers/9/deal/contact');
    expect(put.request.body).toEqual({ contactId: 3 });
    put.flush({ ...deal, contact: deal.candidates[0], candidates: [] });
    f.detectChanges();
    expect(el.textContent).not.toContain('Est-ce la même personne');
  });

  it('liste les contacts archivés à part', async () => {
    const f = TestBed.createComponent(ContactsComponent);
    f.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/contacts' && !r.params.has('archived')).flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.componentInstance.archived.set(true);
    f.componentInstance.load();
    const req = http.expectOne((r) => r.url === '/api/v1/contacts');
    expect(req.request.params.get('archived')).toBe('true');
    req.flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Aucun contact archivé.');
  });
});

describe('archivage d’un contact', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), auth] });
    http = TestBed.inject(HttpTestingController);
  });

  const sheet = (archivedAt: string | null) => ({ contact: { ...contact(3, 'Samira Alami'), archivedAt }, company: null, dossiers: [], customers: [], roles: [] });
  const button = (el: HTMLElement, label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === label) as HTMLButtonElement | undefined;

  it('archive la fiche, puis la désarchive', async () => {
    const f = TestBed.createComponent(ContactDetailComponent);
    f.detectChanges();
    // Sans paramètre d'adresse, la fiche demandée est la 0 ; la réponse dit laquelle.
    http.expectOne('/api/v1/contacts/0').flush(sheet(null));
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    f.componentInstance.archive();
    http.expectOne({ method: 'POST', url: '/api/v1/contacts/3/archive' }).flush({ ...contact(3, 'Samira Alami'), archivedAt: '2026-12-27T14:00:00' });
    f.detectChanges();
    expect(el.textContent).toContain('Archivé le');
    expect(button(el, 'Archiver')).toBeUndefined();
    f.componentInstance.restore();
    http.expectOne({ method: 'POST', url: '/api/v1/contacts/3/restore' }).flush({ ...contact(3, 'Samira Alami'), archivedAt: null });
    f.detectChanges();
    expect(el.textContent).not.toContain('Archivé le');
  });
});

describe('mise en page de la fiche contact', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  it('range les cartes en deux colonnes, garde chaque section et montre l’étape de chaque dossier', () => {
    const f = TestBed.createComponent(ContactDetailComponent);
    f.detectChanges();
    http.expectOne('/api/v1/contacts/0').flush({
      contact: { ...contact(5, 'Nadia Benali'), phone: '0662000017', createdAt: '2026-12-12T10:00:00' },
      company: { id: 2, name: 'Benali Conseil', ice: '001234567000089', rcNumber: null },
      dossiers: [{ id: 41, caseType: 'CRM_LEAD_BUY', statusCode: 'QUALIFIED', agent: 'Salma I.', createdAt: '2026-12-18T09:00:00' }],
      customers: [],
      roles: [{ dossierId: 41, role: 'BUYER', from: '2026-12-18', to: null }],
    });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const cols = el.querySelectorAll('.cd-col');
    expect(cols).toHaveLength(2);
    const titles = (c: Element) => Array.from(c.querySelectorAll('h2')).map((h) => h.textContent?.trim());
    expect(titles(cols[0])).toEqual(['Coordonnées', 'Société', 'Accords et refus']);
    expect(titles(cols[1])).toEqual(['Dossiers et rôles']);
    expect(el.textContent).toContain('Contact depuis le 12 déc. 2026');
    expect(el.textContent).toContain('ICE 001234567000089');
    expect(el.querySelector('a.cd-call')?.getAttribute('href')).toBe('tel:0662000017');
    const rows = el.querySelectorAll('[aria-label="Dossiers et rôles du contact"] li');
    expect(rows).toHaveLength(1);
    const dossier = rows[0] as HTMLElement;
    expect(dossier.textContent).toContain('Dossier 41 · Achat');
    // Le rôle du contact, en gris léger sous le dossier, avec l'agent.
    expect(dossier.querySelector('.cd-sub')?.textContent?.trim()).toBe('Acheteur depuis le 18 déc. 2026 · Salma I.');
    expect(dossier.querySelector('ds-badge')?.textContent?.trim()).toBeTruthy();
    for (const label of ['Archiver', 'Enregistrer', 'Détacher']) {
      expect(Array.from(el.querySelectorAll('button')).some((b) => b.textContent?.trim() === label)).toBe(true);
    }
  });
});

describe('dossiers et rôles réunis', () => {
  it('garde une ligne pour un rôle sur un dossier absent de la liste', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const c = TestBed.createComponent(ContactDetailComponent).componentInstance;
    const rows = c.affairs({
      contact: contact(5, 'Nadia'), company: null, customers: [],
      dossiers: [{ id: 41, caseType: 'CRM_LEAD_BUY', statusCode: 'NEW', agent: null, createdAt: '2026-12-18T09:00:00' }],
      roles: [
        { dossierId: 41, role: 'CO_BUYER', from: '2026-12-18', to: null },
        { dossierId: 12, role: 'SELLER', from: '2024-01-04', to: '2024-05-20' },
      ],
    });
    expect(rows.map((r) => [r.id, r.listed, r.roles.length])).toEqual([[41, true, 1], [12, false, 1]]);
  });
});
