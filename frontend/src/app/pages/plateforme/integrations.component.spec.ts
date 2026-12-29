import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { IntegrationsPlateformeComponent } from './integrations.component';
import { PlatformIntegrationApp } from '../../services/integration-platform-api.service';

const APPS = '/api/v1/admin/integrations';
const EVENTS = '/api/v1/admin/integrations/events';

const app = (o: Partial<PlatformIntegrationApp>): PlatformIntegrationApp => ({
  product: 'CALENDAR', provider: 'GOOGLE', label: 'Google Agenda', configured: true, suspended: false, suspendedAt: null,
  earlyAccess: false, testers: 0, providerTesters: 0, maxTesters: 100, activeConnections: 0, ...o,
});

describe('IntegrationsPlateformeComponent', () => {
  let http: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [IntegrationsPlateformeComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  function open(apps: PlatformIntegrationApp[]) {
    const fixture = TestBed.createComponent(IntegrationsPlateformeComponent);
    fixture.detectChanges();
    http.expectOne(APPS).flush(apps);
    http.expectOne((r) => r.url === EVENTS).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    fixture.detectChanges();
    return fixture;
  }

  it('dit ce que la suspension va faire avant de la demander', () => {
    const fixture = open([app({ activeConnections: 4 })]);
    const cmp = fixture.componentInstance;
    expect(text(fixture.nativeElement)).toContain('Ouverte');

    cmp.deciding.set('CALENDAR/GOOGLE');
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('4 connexions seront mises en pause dans toutes les agences');
    expect(cmp.suspendText(app({ activeConnections: 1 }))).toContain('1 connexion sera mise en pause');
    expect(cmp.suspendText(app({ suspended: true, activeConnections: 2 }))).toBe(
      '2 connexions retrouveront leur état d’avant et les synchronisations repartiront.');

    cmp.confirmSuspend(cmp.apps()[0]);
    const put = http.expectOne(`${APPS}/calendar/google/suspended`);
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ suspended: true });
    put.flush({ suspended: true, connections: 4 });
    http.expectOne(APPS).flush([app({ suspended: true, suspendedAt: '2026-12-29T10:00:00', activeConnections: 4 })]);
    http.expectOne((r) => r.url === EVENTS).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Suspendue');
    expect(text(fixture.nativeElement)).toContain('Rouvrir');
  });

  it('inscrit un testeur et dit la limite de l’éditeur, toutes applications comprises', () => {
    const fixture = open([app({ earlyAccess: true, testers: 1, providerTesters: 37 })]);
    const cmp = fixture.componentInstance;
    cmp.openTesters(cmp.apps()[0]);
    http.expectOne(`${APPS}/calendar/google/testers`).flush([{ id: 1, email: 'a@agence.ma' }]);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('37 adresses sur 100 pour Google, toutes applications comprises');

    cmp.testerEmail = ' b@agence.ma ';
    cmp.addTester(cmp.apps()[0]);
    const post = http.expectOne((r) => r.method === 'POST');
    expect(post.request.body).toEqual({ email: 'b@agence.ma' });
    post.flush(
      { detail: 'TESTER_LIMIT: 100 testeurs au plus pour Google, toutes applications comprises, tant que l’éditeur n’a pas vérifié Atlas.' },
      { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('100 testeurs au plus pour Google');
  });

  it('affiche le journal technique en français et filtre par application', () => {
    const fixture = TestBed.createComponent(IntegrationsPlateformeComponent);
    fixture.detectChanges();
    http.expectOne(APPS).flush([app({})]);
    http.expectOne((r) => r.url === EVENTS).flush({
      content: [{ id: 9, at: '2026-12-29T09:00:00', orgId: 'ORG-A', userId: null, product: 'CALENDAR', provider: 'GOOGLE',
        type: 'LINKER_LEFT', detail: null }],
      totalElements: 1, totalPages: 1, number: 0,
    });
    fixture.detectChanges();
    const row = text((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')[1] as HTMLElement);
    expect(row).toContain('Reliée par un membre parti');
    expect(row).toContain('Google Agenda');
    expect(row).toContain('Agence');

    const cmp = fixture.componentInstance;
    cmp.eventApp = 'CALENDAR/GOOGLE';
    cmp.eventOrg = ' ORG-A ';
    cmp.searchEvents();
    const req = http.expectOne((r) => r.url === EVENTS);
    expect(req.request.params.get('product')).toBe('calendar');
    expect(req.request.params.get('provider')).toBe('google');
    expect(req.request.params.get('orgId')).toBe('ORG-A');
    req.flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
  });
});
