import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { DemandesComponent } from './demandes.component';

const ROW = {
  id: 7, agencyName: 'Agence du Port', city: 'Tanger', firstName: 'Imane', lastName: 'Zerouali', email: 'i@port.ma',
  phone: '+212662000222', teamSize: '3-10', message: 'En janvier', status: 'PENDING', decisionNote: null, decidedAt: null, orgId: null, createdAt: '2026-12-14T10:00:00',
};
const URL = '/api/v1/admin/agency-requests';

describe('DemandesComponent', () => {
  let http: HttpTestingController;
  function create(rows: unknown[]) {
    const fixture = TestBed.createComponent(DemandesComponent);
    fixture.detectChanges();
    const req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('status')).toBe('PENDING');
    req.flush({ content: rows, totalElements: rows.length, totalPages: 1, number: 0 });
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [DemandesComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('montre les demandes en attente, avec un lien de création préremplie', () => {
    const { el } = create([ROW]);
    expect(el.textContent).toContain('Agence du Port');
    expect(el.querySelector('a[href="/plateforme/agences/nouvelle?demande=7"]')).not.toBeNull();
  });

  it('refuse avec un motif, puis retire la ligne des demandes en attente', () => {
    const { fixture, cmp, el } = create([ROW]);
    cmp.start(cmp.rows()[0]);
    cmp.reject(cmp.rows()[0]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Indiquez un motif de 3 caractères au moins.');
    cmp.reason = 'Doublon';
    cmp.reject(cmp.rows()[0]);
    http.expectOne(`${URL}/7/reject`).flush({ ...ROW, status: 'REJECTED', decisionNote: 'Doublon' });
    expect(cmp.rows()).toEqual([]);
  });

  it('dit quand il n’y a rien à traiter', () => {
    expect(create([]).el.textContent).toContain('Aucune demande');
  });
});
