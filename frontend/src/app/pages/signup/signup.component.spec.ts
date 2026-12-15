import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { SignupComponent } from './signup.component';

describe('SignupComponent', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [SignupComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  const create = () => {
    const fixture = TestBed.createComponent(SignupComponent);
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, text: () => { fixture.detectChanges(); return fixture.nativeElement.textContent.replace(/\s+/g, ' '); } };
  };
  const fill = (cmp: SignupComponent) => Object.assign(cmp.form, {
    agencyName: ' Agence du Port ', city: 'Tanger', firstName: 'Imane', lastName: 'Zerouali', email: 'i@port.ma', phone: '0662000222', consent: true,
  });

  it('ne demande aucun mot de passe', () => {
    expect(create().fixture.nativeElement.querySelector('input[type="password"]')).toBeNull();
  });

  it('montre ce qui manque, accord compris', () => {
    const { cmp, text } = create();
    cmp.submit();
    expect(text()).toContain('Indiquez le nom de l’agence.');
    expect(text()).toContain('Cochez la case pour que nous puissions vous répondre.');
  });

  it('envoie la demande et dit la suite', () => {
    const { cmp, text } = create();
    fill(cmp);
    cmp.submit();
    const req = http.expectOne('/api/v1/portal/agency-requests');
    expect(req.request.body).toMatchObject({ agencyName: 'Agence du Port', consent: true });
    req.flush(null, { status: 202, statusText: 'Accepted' });
    expect(text()).toContain('Votre demande est envoyée');
    expect(text()).toContain('choisir votre mot de passe');
  });

  it('garde la saisie quand l’envoi échoue', () => {
    const { cmp, text } = create();
    fill(cmp);
    cmp.submit();
    http.expectOne('/api/v1/portal/agency-requests').flush({ detail: 'PHONE_INVALID: indiquez un numéro de téléphone valide.' }, { status: 400, statusText: 'x' });
    expect(text()).toContain('indiquez un numéro de téléphone valide.');
    expect(cmp.form.city).toBe('Tanger');
  });
});
