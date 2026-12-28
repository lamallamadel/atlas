import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { DemoAgencyCardComponent } from './demo-agency-card.component';
import { AuthService } from '../../services/auth.service';
import { DossierResponse } from '../../services/dossier-api.service';

const WON = { id: 41, caseType: 'CRM_LEAD_B2B_DEMO', statusCode: 'B2B_WON', leadName: 'Karim Alaoui' } as DossierResponse;
const DRAFT = {
  dossierId: 41, statusCode: 'B2B_WON', won: true, name: null, city: 'Tanger', phone: null, email: 'k@detroit.ma',
  adminFirstName: 'Karim', adminLastName: 'Alaoui', profile: {}, agencyOrgId: null, agencyName: null,
};

describe('DemoAgencyCardComponent', () => {
  let http: HttpTestingController;

  function create(dossier: DossierResponse, roles: string[]) {
    TestBed.configureTestingModule({
      imports: [DemoAgencyCardComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DemoAgencyCardComponent);
    fixture.componentRef.setInput('dossier', dossier);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, text: () => { fixture.detectChanges(); return el.textContent!.replace(/\s+/g, ' '); } };
  }
  afterEach(() => http.verify());

  it('ne propose rien tant que la démo n’est pas gagnée, ni sur un autre dossier', () => {
    expect(create({ ...WON, statusCode: 'B2B_DONE' }, ['SUPER_ADMIN']).text().trim()).toBe('');
    TestBed.resetTestingModule();
    expect(create({ ...WON, caseType: 'CRM_LEAD_BUY', statusCode: 'CRM_CLOSED_WON' }, ['SUPER_ADMIN']).text().trim()).toBe('');
  });

  it('propose au super-administrateur le formulaire prérempli, sans rien créer', () => {
    const { text, el } = create(WON, ['SUPER_ADMIN']);
    http.expectOne('/api/v1/admin/agencies/from-demo/41').flush(DRAFT);
    expect(text()).toContain('Rien n’est créé avant que vous confirmiez');
    const button = el.querySelector('ds-button');
    expect(button?.textContent).toContain('Créer l’agence');
  });

  it('montre l’agence déjà créée au lieu de la proposer', () => {
    const { text, el } = create(WON, ['SUPER_ADMIN']);
    http.expectOne('/api/v1/admin/agencies/from-demo/41').flush({ ...DRAFT, agencyOrgId: 'AG-D', agencyName: 'Agence du Détroit' });
    expect(text()).toContain('L’agence est créée : Agence du Détroit.');
    expect(el.querySelector('a[href="/plateforme/organisations/AG-D"]')).not.toBeNull();
    expect(el.querySelector('ds-button')).toBeNull();
  });

  it('dit au reste de l’équipe qu’un super-administrateur crée l’agence, sans appeler la console', () => {
    const { text } = create(WON, ['ADMIN']);
    expect(text()).toContain('Un super-administrateur peut créer l’agence');
  });
});
