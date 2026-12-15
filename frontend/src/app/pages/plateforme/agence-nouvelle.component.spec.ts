import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { AgenceNouvelleComponent } from './agence-nouvelle.component';

const REQUEST = {
  id: 7, agencyName: 'Agence du Port', city: 'Tanger', firstName: 'Imane', lastName: 'Zerouali', email: 'i@port.ma',
  phone: '+212662000222', teamSize: null, message: null, status: 'PENDING', decisionNote: null, decidedAt: null, orgId: null, createdAt: '2026-12-14T10:00:00',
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
