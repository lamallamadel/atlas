import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { AgenceNouvelleComponent } from './agence-nouvelle.component';

const REQUEST = {
  id: 7, agencyName: 'Agence du Port', city: 'Tanger', firstName: 'Imane', lastName: 'Zerouali', email: 'i@port.ma',
  phone: '+212662000222', teamSize: null, message: null, status: 'PENDING', decisionNote: null, decidedAt: null, orgId: null, createdAt: '2026-12-14T10:00:00',
};

const DEMO = {
  dossierId: 41, statusCode: 'B2B_WON', won: true, name: null, city: 'Tanger', phone: '+212600700004', email: 'k@detroit.ma',
  adminFirstName: 'Karim', adminLastName: 'Alaoui', profile: { city: 'Tanger', actorType: 'agence' }, agencyOrgId: null, agencyName: null,
};

describe('AgenceNouvelleComponent', () => {
  let http: HttpTestingController;
  function create(query: Record<string, string> = {}) {
    TestBed.configureTestingModule({
      imports: [AgenceNouvelleComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AgenceNouvelleComponent);
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, text: () => { fixture.detectChanges(); return fixture.nativeElement.textContent.replace(/\s+/g, ' '); } };
  }
  afterEach(() => http.verify());

  it('signale les champs manquants sans appeler le serveur', () => {
    const { cmp, text } = create();
    cmp.save();
    expect(text()).toContain('Indiquez le nom de l’agence.');
    expect(text()).toContain('Indiquez une adresse e-mail valide.');
  });

  it('reprend la demande reçue et crée l’agence avec elle', () => {
    const { cmp, text } = create({ demande: '7' });
    http.expectOne('/api/v1/admin/agency-requests/7').flush(REQUEST);
    expect(cmp.form.adminEmail).toBe('i@port.ma');
    cmp.save();
    const req = http.expectOne('/api/v1/admin/agencies');
    expect(req.request.body).toMatchObject({ name: 'Agence du Port', requestId: 7, adminFirstName: 'Imane' });
    req.flush({ orgId: 'AG-P', name: 'Agence du Port', adminUserId: 'u', invitationSent: true });
    expect(text()).toContain('i@port.ma');
    expect(text()).toContain('choisir son mot de passe');
  });

  it('reprend une démo gagnée, laisse le nom de l’agence à saisir et la lie à l’agence créée', () => {
    const { cmp, text } = create({ demo: '41' });
    http.expectOne('/api/v1/admin/agencies/from-demo/41').flush(DEMO);
    expect(cmp.form).toMatchObject({ name: '', city: 'Tanger', adminFirstName: 'Karim', adminLastName: 'Alaoui', adminEmail: 'k@detroit.ma' });
    expect(text()).toContain('Indiquez le nom de l’agence, que la demande ne donne pas');
    cmp.save();
    expect(text()).toContain('Indiquez le nom de l’agence.');
    cmp.form.name = 'Agence du Détroit';
    cmp.save();
    const req = http.expectOne('/api/v1/admin/agencies');
    expect(req.request.body).toMatchObject({ name: 'Agence du Détroit', demoDossierId: 41, requestId: null });
    req.flush({ orgId: 'AG-D', name: 'Agence du Détroit', adminUserId: 'u', invitationSent: true });
    expect(text()).toContain('Agence du Détroit est créée');
  });

  it('une démo dont l’agence existe déjà, ou pas gagnée, ne se reprend pas', () => {
    const first = create({ demo: '41' });
    http.expectOne('/api/v1/admin/agencies/from-demo/41').flush({ ...DEMO, agencyOrgId: 'AG-D', agencyName: 'Agence du Détroit' });
    expect(first.text()).toContain('existe déjà (Agence du Détroit)');
    expect(first.cmp.demoId()).toBeNull();
    expect(first.cmp.form.adminEmail).toBe('');
    TestBed.resetTestingModule();
    const second = create({ demo: '41' });
    http.expectOne('/api/v1/admin/agencies/from-demo/41').flush({ ...DEMO, won: false, statusCode: 'B2B_DONE' });
    expect(second.text()).toContain('n’est pas gagnée');
    expect(second.cmp.demoId()).toBeNull();
  });

  it('une demande déjà traitée ne se reprend pas', () => {
    const { text, cmp } = create({ demande: '7' });
    http.expectOne('/api/v1/admin/agency-requests/7').flush({ ...REQUEST, status: 'ACCEPTED', orgId: 'AG-P' });
    expect(text()).toContain('déjà été traitée');
    expect(cmp.requestId()).toBeNull();
  });

  it('dit quand l’e-mail n’est pas parti et permet de le renvoyer', () => {
    const { cmp, text } = create();
    Object.assign(cmp.form, { name: 'A', city: 'T', adminFirstName: 'S', adminLastName: 'B', adminEmail: 's@a.ma' });
    cmp.save();
    http.expectOne('/api/v1/admin/agencies').flush({ orgId: 'AG-A', name: 'A', adminUserId: 'u1', invitationSent: false });
    expect(text()).toContain('n’est pas parti');
    cmp.resend();
    http.expectOne('/api/v1/admin/agencies/AG-A/members/u1/invitation').flush({ invitationSent: true });
    expect(text()).toContain('choisir son mot de passe');
  });

  it('montre le refus du serveur et garde la saisie', () => {
    const { cmp, text } = create();
    Object.assign(cmp.form, { name: 'A', city: 'T', adminFirstName: 'S', adminLastName: 'B', adminEmail: 's@a.ma' });
    cmp.save();
    http.expectOne('/api/v1/admin/agencies').flush({ detail: 'ACCOUNT_EXISTS: un compte existe déjà pour cette adresse e-mail.' }, { status: 409, statusText: 'x' });
    expect(text()).toContain('un compte existe déjà');
    expect(cmp.form.name).toBe('A');
  });
});
