import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { IntegrationAppsComponent } from './integration-apps.component';
import { AuthService } from '../../services/auth.service';
import type { IntegrationApp } from '../../services/integration-connections-api.service';
import { appBadge, groupApps, primaryAction } from '../../utils/integration-view';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

function app(extra: Partial<IntegrationApp> = {}): IntegrationApp {
  return {
    product: 'CALENDAR', provider: 'GOOGLE', label: 'Google Agenda', scope: 'USER',
    usable: true, suspended: false, earlyAccess: false, tester: false, connection: null, ...extra,
  };
}

const LINKED = app({
  connection: {
    id: 7, status: 'CONNECTEE', statusSince: null, accountLabel: 'agent@gmail.test',
    lastSyncAt: null, lastErrorCode: null, missingScopes: [],
  },
});

describe('Paramètres — intégrations : applications du membre', () => {
  let http: HttpTestingController;

  function create(apps: IntegrationApp[], role = 'AGENT') {
    TestBed.configureTestingModule({
      imports: [IntegrationAppsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(IntegrationAppsComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/catalog').flush(apps);
    fixture.detectChanges();
    return fixture;
  }

  it('range les applications par usage, avec leur état vérifié', () => {
    const outlook = app({ provider: 'MICROSOFT', label: 'Outlook', connection: { ...LINKED.connection!, id: 8, status: 'A_RECONNECTER', accountLabel: null } });
    const notion = app({ product: 'NOTES', provider: 'NOTION', label: 'Notion', earlyAccess: true, usable: false });
    const el = create([LINKED, outlook, notion]).nativeElement as HTMLElement;
    const groups = [...el.querySelectorAll('.ia-group__title')].map((h) => h.textContent!.trim());
    expect(groups).toEqual(['Agenda', 'Notes']);
    expect(text(el)).toContain('Compte agent@gmail.test');
    expect(text(el)).toContain('Connecté');
    expect(text(el)).toContain('À reconnecter');
    expect(text(el)).toContain('L’accès a été retiré chez Microsoft');
    expect(text(el)).toContain('Accès anticipé');
    expect(text(el)).toContain('réservé aux comptes testeurs');
  });

  it('ouvre l’import d’un carnet de contacts relié (SF-18)', () => {
    const contacts = app({ product: 'CONTACTS', label: 'Contacts Google', connection: { ...LINKED.connection!, id: 11 } });
    const el = create([contacts]).nativeElement as HTMLElement;
    const link = [...el.querySelectorAll('a')].find((a) => a.textContent!.includes('Importer des contacts'))!;
    expect(link.getAttribute('href')).toBe('/pro/contacts/import?connexion=11');
  });

  it('dit ce qui sera lu et écrit avant de partir chez l’éditeur', () => {
    const fixture = create([app()]);
    const cmp = fixture.componentInstance;
    const redirect = vi.fn();
    cmp.redirect = redirect;
    const button = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].find((b) => b.textContent!.includes('Relier'))!;
    button.click();
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Atlas lira vos créneaux occupés des 30 prochains jours');
    http.expectNone('/api/v1/integrations/calendar/google/connect');

    cmp.connect(app());
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/integrations/calendar/google/connect')
      .flush({ authorizationUrl: 'https://accounts.google.test/autoriser' });
    expect(redirect).toHaveBeenCalledWith('https://accounts.google.test/autoriser');
  });

  it('demande s’il faut garder ou effacer ce qui a été rattaché, et garde par défaut', () => {
    const fixture = create([LINKED]);
    const cmp = fixture.componentInstance;
    let changed = 0;
    cmp.changed.subscribe(() => changed++);
    cmp.startClosing(LINKED);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Les garder');
    expect(text(fixture.nativeElement)).toContain('Les effacer aussi');

    cmp.disconnect(LINKED);
    const kept = http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/integrations/connections/7');
    expect(kept.request.params.get('purge')).toBe('false');
    kept.flush(null);
    http.expectOne('/api/v1/integrations/catalog').flush([LINKED]);
    expect(changed).toBe(1);

    cmp.startClosing(LINKED);
    cmp.purge = true;
    cmp.disconnect(LINKED);
    const purged = http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/integrations/connections/7');
    expect(purged.request.params.get('purge')).toBe('true');
  });

  it('n’offre pas de relier une application suspendue ou d’agence à un agent', () => {
    const el = create([
      app({ suspended: true, usable: false }),
      app({ product: 'ACCOUNTING', provider: 'ODOO', label: 'Odoo', scope: 'ORG', usable: false }),
    ]).nativeElement as HTMLElement;
    expect([...el.querySelectorAll('button')].some((b) => b.textContent!.includes('Relier'))).toBe(false);
    expect(text(el)).toContain('Momentanément indisponible');
    expect(text(el)).toContain('L’administrateur de l’agence relie cette application pour toute l’agence.');
  });

  it('dit que le module est coupé plutôt qu’une erreur vague', () => {
    TestBed.configureTestingModule({
      imports: [IntegrationAppsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { hasRole: () => false } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(IntegrationAppsComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/catalog').flush({ detail: 'FEATURE_DISABLED: module coupé' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Les intégrations sont désactivées pour l’agence.');
  });

  it('n’affiche qu’une application sur sa fiche', () => {
    const outlook = app({ provider: 'MICROSOFT', label: 'Outlook' });
    TestBed.configureTestingModule({
      imports: [IntegrationAppsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { hasRole: () => false } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(IntegrationAppsComponent);
    fixture.componentRef.setInput('only', 'calendar-microsoft');
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/catalog').flush([LINKED, outlook]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect([...el.querySelectorAll('article h4')].map((h) => h.textContent!.trim())).toEqual(['Outlook']);
    expect(el.querySelector('.ia-group__title')!.classList).toContain('sr-only');
  });

  it('choisit l’action de la carte selon l’état', () => {
    expect(primaryAction(app())).toBe('connect');
    expect(primaryAction(LINKED)).toBeNull();
    expect(primaryAction({ ...LINKED, connection: { ...LINKED.connection!, status: 'INCOMPLETE' } })).toBe('complete');
    expect(primaryAction(app({ usable: false }))).toBeNull();
    expect(appBadge(app({ suspended: true })).label).toBe('Momentanément indisponible');
    expect(groupApps([app({ product: 'SHEETS' }), app({ product: 'CRM' })])[0].group.label).toBe('CRM et tableurs');
  });
});
