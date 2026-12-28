import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { AgenceComponent } from './agence.component';
import { AgencySheet } from '../../services/platform-api.service';
import { PAGE_LOADER, activeSupport, clearSupport } from '../../services/support-access';

const SHEET = {
  organization: { orgId: 'AG-A', name: 'Agence A', type: 'AGENCY', city: 'Tanger', verified: false, createdAt: '2026-12-01T10:00:00', suspendedAt: null },
  contact: { address: null, phone: '+212661000111', email: 'a@a.ma', website: null },
  verification: { status: 'PENDING', rc: '123', ice: null, contact: 'Samira', requestedAt: '2026-12-02T10:00:00', note: null },
  subscription: { orgId: 'AG-A', agencyName: 'Agence A', state: 'TRIAL', status: 'TRIAL', plan: null, period: null, method: null, coveredUntil: '2026-12-29T10:00:00', cancelAtPeriodEnd: false, openInvoice: null },
  usage: { members: 1, dossiers: 4, dossiersLast30Days: 2, publishedListings: 3, messagesLast30Days: 9, lastDossierActivity: null },
  modules: [
    { key: 'core.crm', label: 'CRM', enabled: true, core: true, enforced: true },
    { key: 'module.neuf', label: 'Programmes neufs', enabled: true, core: false, enforced: true },
  ],
  messages: { period: '2026-12', whatsappMode: null, smsMode: null, counted: false, plan: null, includedUnits: 200, packUnits: 0, usedUnits: 12, remainingUnits: 188, smsUnits: 3, packSize: 100, packPriceHtCents: 0 },
  members: [{ userId: 'u1', name: 'Samira Bennis', email: 's@a.ma', role: 'ADMIN', enabled: true }],
  membersFromDirectory: true,
  requestLimit: { custom: null, standard: 100 },
} as AgencySheet;
const ROOT = '/api/v1/admin';

describe('AgenceComponent', () => {
  const load = vi.fn();
  let http: HttpTestingController;

  function setup(query: Record<string, string> = {}) {
    clearSupport();
    load.mockReset();
    TestBed.configureTestingModule({
      imports: [AgenceComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: PAGE_LOADER, useValue: load },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ orgId: 'AG-A' }), queryParamMap: convertToParamMap(query) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AgenceComponent);
    fixture.detectChanges();
    return fixture;
  }
  function ready(sheet = SHEET, query: Record<string, string> = {}) {
    const fixture = setup(query);
    http.expectOne(`${ROOT}/agencies/AG-A`).flush(sheet);
    http.expectOne(`${ROOT}/support-access/current`).flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne((r) => r.url === `${ROOT}/journal` && r.params.get('orgId') === 'AG-A').flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, text: () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ') };
  }
  afterEach(() => { http.verify(); clearSupport(); });

  it('réunit abonnement, usage, messages et membres', () => {
    const { text } = ready();
    for (const part of ['Agence A', 'Essai gratuit', '29 décembre 2026', '+212661000111', 'Samira Bennis', 'Administrateur', 'Aucun compte WhatsApp ni SMS branché', 'En attente']) {
      expect(text()).toContain(part);
    }
  });

  it('dit que la liste des membres peut être incomplète sans l’annuaire', () => {
    expect(ready({ ...SHEET, membersFromDirectory: false }).text()).toContain('peut être incomplète');
  });

  it('montre le profil de la demande de démo d’une agence créée depuis une démo gagnée (SF-04)', () => {
    expect(ready().text()).not.toContain('Profil à la demande de démo');
    TestBed.resetTestingModule();
    const { text, fixture } = ready({ ...SHEET, demo: { dossierId: 41, profile: { actorType: 'agence', teamSize: '4-10', needs: ['CRM & leads'] } } });
    for (const part of ['Profil à la demande de démo', 'Agence', '4-10 personnes', 'CRM & leads']) {
      expect(text()).toContain(part);
    }
    const link = (fixture.nativeElement as HTMLElement).querySelector('a[href="/pro/dossiers/41"]');
    expect(link?.textContent).toContain('Ouvrir la demande de démo');
  });

  it('n’ouvre pas d’accès sans motif, puis entre dans l’agence', () => {
    const { fixture, cmp, text } = ready();
    cmp.openSupport();
    fixture.detectChanges();
    expect(text()).toContain('Indiquez un motif de 3 caractères au moins.');

    cmp.supportReason = ' Ticket 42 ';
    cmp.openSupport();
    const req = http.expectOne(`${ROOT}/support-access`);
    expect(req.request.body).toEqual({ orgId: 'AG-A', reason: 'Ticket 42' });
    req.flush({ orgId: 'AG-A', agencyName: 'Agence A', openedAt: '', expiresAt: '', remainingSeconds: 3600 });
    expect(activeSupport()?.orgId).toBe('AG-A');
    expect(load).toHaveBeenCalledWith('/pro/dashboard');
  });

  it('coupe un module et garde l’ancien état si le serveur refuse', () => {
    const { cmp } = ready();
    cmp.toggle(SHEET.modules[1], false);
    http.expectOne((r) => r.url === `${ROOT}/white-label/AG-A/features/module.neuf` && r.params.get('enabled') === 'false').flush({});
    http.expectOne((r) => r.url === `${ROOT}/journal`).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    expect(cmp.modules().find((m) => m.key === 'module.neuf')!.enabled).toBe(false);
    cmp.toggle(cmp.modules()[0], true);
    http.expectOne((r) => r.params.get('enabled') === 'true').flush({}, { status: 500, statusText: 'x' });
    expect(cmp.modules().find((m) => m.key === 'module.neuf')!.enabled).toBe(false);
  });

  it('compte les messages seulement quand l’agence passe par Atlas, et ajoute un pack payé', () => {
    const counted = { ...SHEET.messages, whatsappMode: 'ATLAS' as const, counted: true };
    const { cmp, text } = ready({ ...SHEET, messages: counted });
    expect(text()).toContain('12 sur 200');
    cmp.packs = '2';
    cmp.addPacks();
    const req = http.expectOne(`${ROOT}/message-quota/AG-A/packs`);
    expect(req.request.body).toEqual({ count: 2 });
    req.flush({ ...counted, packUnits: 1000 });
    http.expectOne((r) => r.url === `${ROOT}/journal`).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    expect(cmp.sheet()!.messages.packUnits).toBe(1000);
    cmp.packs = '0';
    cmp.addPacks();
    expect(cmp.packsError()).toContain('entre 1 et 20');
  });

  it('fixe une limite de requêtes, puis revient à la limite standard', () => {
    const { cmp, text } = ready();
    expect(text()).toContain('Limite standard : 100 requêtes par minute');
    cmp.limit = '10';
    cmp.saveLimit();
    expect(cmp.limitError()).toContain('entre 30 et 5000');
    cmp.limit = '240';
    cmp.saveLimit();
    let req = http.expectOne(`${ROOT}/agencies/AG-A/request-limit`);
    expect(req.request.body).toEqual({ requestsPerMinute: 240 });
    req.flush({ ...SHEET, requestLimit: { custom: 240, standard: 100 } });
    http.expectOne((r) => r.url === `${ROOT}/journal`).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    cmp.saveLimit(true);
    req = http.expectOne(`${ROOT}/agencies/AG-A/request-limit`);
    expect(req.request.body).toEqual({ requestsPerMinute: null });
    req.flush(SHEET);
    http.expectOne((r) => r.url === `${ROOT}/journal`).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    expect(cmp.sheet()!.requestLimit.custom).toBeNull();
  });

  it('dit que l’accès a pris fin', () => {
    expect(ready(SHEET, { acces: 'expire' }).text()).toContain('L’accès support a pris fin');
  });

  it('montre une erreur claire quand l’agence est introuvable', () => {
    const fixture = setup();
    http.expectOne(`${ROOT}/agencies/AG-A`).flush({}, { status: 404, statusText: 'x' });
    http.expectOne(`${ROOT}/support-access/current`).flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne((r) => r.url === `${ROOT}/journal`).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Agence introuvable');
  });
});
