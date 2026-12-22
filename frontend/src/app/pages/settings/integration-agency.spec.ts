import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { IntegrationAgencyComponent } from './integration-agency.component';
import { AuthService } from '../../services/auth.service';
import type { IntegrationMembers, IntegrationSetting } from '../../services/integration-connections-api.service';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

const SETTINGS: IntegrationSetting[] = [
  { product: 'CALENDAR', provider: 'GOOGLE', label: 'Google Agenda', scope: 'USER', allowed: true, suspended: false, earlyAccess: false, activeConnections: 2 },
];

const MEMBERS: IntegrationMembers = {
  members: [
    { userId: 'u-1', name: 'Samira Alaoui', role: 'AGENT', enabled: true,
      connections: [{ id: 1, product: 'CALENDAR', provider: 'GOOGLE', status: 'CONNECTEE', statusSince: null, lastSyncAt: null }] },
    { userId: 'u-2', name: 'Karim Tazi', role: 'MANAGER', enabled: true, connections: [] },
  ],
  agency: [],
  directoryComplete: true,
};

const NOT_LINKED = {
  status: 'DECONNECTEE', provider: null, baseUrl: null, database: null, login: null, transport: null, serverVersion: null,
  companyName: null, companyVat: null, keyExpiresOn: null, lockDate: null, taxLockDate: null, setupReadAt: null, ready: false, warnings: [],
};

describe('Paramètres — intégrations : onglet Agence', () => {
  let http: HttpTestingController;

  function create(role: string) {
    TestBed.configureTestingModule({
      imports: [IntegrationAgencyComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(IntegrationAgencyComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/settings').flush(SETTINGS);
    http.expectOne('/api/v1/integrations/members').flush(MEMBERS);
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/accounting/connection').flush(NOT_LINKED);
    fixture.detectChanges();
    return fixture;
  }

  it('montre les applications reliées par membre, sans compte', () => {
    const el = create('MANAGER').nativeElement as HTMLElement;
    expect(text(el)).toContain('Samira Alaoui');
    expect(text(el)).toContain('Google Agenda Connecté');
    expect(text(el)).toContain('Karim Tazi');
    expect(text(el)).toContain('Aucune');
    expect(text(el)).not.toContain('@');
  });

  it('montre la carte du logiciel comptable (SF-25)', () => {
    const el = create('MANAGER').nativeElement as HTMLElement;
    expect(text(el)).toContain('Logiciel comptable');
    expect(text(el)).toContain('Seul l’administrateur de l’agence le relie.');
  });

  it('laisse le manager lire les réglages sans les changer', () => {
    const el = create('MANAGER').nativeElement as HTMLElement;
    expect(text(el)).toContain('Seul l’administrateur de l’agence change ces réglages.');
    expect((el.querySelector('ds-switch input') as HTMLInputElement).disabled).toBe(true);
  });

  it('demande confirmation avant d’interdire une application en usage', () => {
    const fixture = create('ADMIN');
    const cmp = fixture.componentInstance;
    cmp.toggle(SETTINGS[0], false);
    const first = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/integrations/settings/calendar/google');
    expect(first.request.body).toEqual({ allowed: false, confirm: false });
    first.flush({ code: 'CONFIRMATION_REQUIRED', affected: 2 }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('2 connexions à Google Agenda seront fermées');

    cmp.forbid(SETTINGS[0]);
    const confirmed = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/integrations/settings/calendar/google');
    expect(confirmed.request.body).toEqual({ allowed: false, confirm: true });
    confirmed.flush({ allowed: false, closed: 2 });
    http.expectOne('/api/v1/integrations/settings').flush([{ ...SETTINGS[0], allowed: false, activeConnections: 0 }]);
    http.expectOne('/api/v1/integrations/members').flush(MEMBERS);
    expect(cmp.confirming()).toBeNull();
    http.verify();
  });
});
