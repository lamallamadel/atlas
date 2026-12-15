import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { OrganisationsComponent } from './organisations.component';
import { PlatformOrganization } from '../../services/platform-api.service';

const org = (o: Partial<PlatformOrganization>): PlatformOrganization => ({
  orgId: 'ORG-A', name: 'Agence A', type: 'AGENCY', city: 'Tanger', verified: true,
  createdAt: '2026-11-02T10:00:00', suspendedAt: null, ...o,
});
const page = (content: PlatformOrganization[]) => ({ content, totalElements: content.length, totalPages: 1, number: 0 });

describe('OrganisationsComponent', () => {
  let http: HttpTestingController;
  const URL = '/api/v1/admin/organizations';

  function create(rows: PlatformOrganization[]) {
    const fixture = TestBed.createComponent(OrganisationsComponent);
    fixture.detectChanges();
    http.expectOne((r) => r.url === URL).flush(page(rows));
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [OrganisationsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('refuse de suspendre sans motif', () => {
    const { fixture, cmp, el } = create([org({})]);
    cmp.start(cmp.rows()[0]);
    cmp.reason = ' ab ';
    cmp.confirm(cmp.rows()[0]);
    fixture.detectChanges();

    expect(text(el)).toContain('Indiquez un motif de 3 caractères au moins.');
    expect(text(el)).toContain('L’abonnement n’est pas modifié.');
    http.expectNone((r) => r.method === 'POST');
  });

  it('suspend puis affiche l’état renvoyé', () => {
    const { fixture, cmp, el } = create([org({})]);
    cmp.start(cmp.rows()[0]);
    cmp.reason = ' Fraude présumée ';
    cmp.confirm(cmp.rows()[0]);

    const req = http.expectOne(`${URL}/ORG-A/suspend`);
    expect(req.request.body).toEqual({ reason: 'Fraude présumée' });
    req.flush(org({ suspendedAt: '2026-12-15T09:00:00' }));
    fixture.detectChanges();

    expect(text(el)).toContain('Suspendue');
    expect(el.querySelector('button[aria-label="Réactiver Agence A"]')).not.toBeNull();
    expect(el.querySelector('button[aria-label="Suspendre Agence A"]')).toBeNull();
  });

  it('réactive une organisation suspendue', () => {
    const { cmp } = create([org({ suspendedAt: '2026-12-15T09:00:00' })]);
    cmp.start(cmp.rows()[0]);
    cmp.reason = 'Documents reçus';
    cmp.confirm(cmp.rows()[0]);

    http.expectOne(`${URL}/ORG-A/reactivate`).flush(org({}));
    expect(cmp.rows()[0].suspendedAt).toBeNull();
  });

  it('garde le formulaire ouvert et dit pourquoi le serveur refuse', () => {
    const { fixture, cmp, el } = create([org({})]);
    cmp.start(cmp.rows()[0]);
    cmp.reason = 'Doublon';
    cmp.confirm(cmp.rows()[0]);
    http.expectOne(`${URL}/ORG-A/suspend`).flush(
      { detail: 'ALREADY_SUSPENDED: cette organisation est déjà suspendue.' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    expect(text(el)).toContain('cette organisation est déjà suspendue.');
    expect(cmp.deciding()).toBe('ORG-A');
  });

  it('ne propose pas de suspendre la plateforme', () => {
    const { el } = create([org({ orgId: 'PLATFORM', name: 'Atlas', type: 'PLATFORM' })]);
    expect(el.querySelector('button[aria-label="Suspendre Atlas"]')).toBeNull();
  });

  it('cherche et filtre les suspendues', () => {
    const { cmp } = create([org({})]);
    cmp.q = 'rif';
    cmp.onlySuspended = true;
    cmp.search();
    const req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('q')).toBe('rif');
    expect(req.request.params.get('suspended')).toBe('true');
    req.flush(page([]));
  });

  it('montre un état vide et un état d’erreur avec « Réessayer »', () => {
    const { el } = create([]);
    expect(text(el)).toContain('Aucune organisation');

    const fixture = TestBed.createComponent(OrganisationsComponent);
    fixture.detectChanges();
    http.expectOne((r) => r.url === URL).flush('', { status: 500, statusText: 'Erreur' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Réessayer');
    fixture.componentInstance.load();
    http.expectOne((r) => r.url === URL).flush(page([org({})]));
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Agence A');
  });
});
