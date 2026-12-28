import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AgencyEmailSenderSettingsComponent, senderEmailError } from './agency-email-sender-settings.component';

describe('Paramètres — expéditeur des e-mails', () => {
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
  // Valeur tirée au hasard : aucun identifiant réel dans le dépôt.
  const secret = `essai-${Math.random().toString(36).slice(2)}`;
  const NONE = {
    configured: false, fromName: null, fromEmail: null, replyTo: null, smtpHost: null, smtpPort: null,
    security: 'STARTTLS', username: null, passwordSet: false,
  };
  const SAVED = {
    configured: true, fromName: 'Agence du Port', fromEmail: 'contact@port.ma', replyTo: null,
    smtpHost: 'smtp.gmail.com', smtpPort: 587, security: 'STARTTLS', username: 'contact@port.ma', passwordSet: true,
  };

  function create() {
    TestBed.configureTestingModule({
      imports: [AgencyEmailSenderSettingsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AgencyEmailSenderSettingsComponent);
    return { fixture, http };
  }

  it('valide les adresses', () => {
    expect(senderEmailError('', true)).toContain('obligatoire');
    expect(senderEmailError('', false)).toBeNull();
    expect(senderEmailError('contact@mon-agence.ma', true)).toBeNull();
    expect(senderEmailError('contact@', true)).toContain('non valide');
    expect(senderEmailError('Agence <contact@port.ma>', true)).toContain('non valide');
  });

  it('enregistre l’expéditeur sans jamais réafficher le mot de passe', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/agency/email-sender').flush(NONE);
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    expect(text(fixture.nativeElement)).toContain('Aucun e-mail client ne part');
    expect(cmp.canSave()).toBe(false);

    Object.assign(cmp.draft, {
      fromName: 'Agence du Port', fromEmail: ' contact@port.ma ', smtpHost: 'smtp.gmail.com',
      username: 'contact@port.ma', password: secret,
    });
    cmp.securityChanged('SSL');
    expect(cmp.draft.smtpPort).toBe(465);
    cmp.securityChanged('STARTTLS');
    expect(cmp.draft.smtpPort).toBe(587);
    expect(cmp.canSave()).toBe(true);
    cmp.save();
    const put = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/agency/email-sender');
    expect(put.request.body).toEqual({
      fromName: 'Agence du Port', fromEmail: 'contact@port.ma', replyTo: null, smtpHost: 'smtp.gmail.com',
      smtpPort: 587, security: 'STARTTLS', username: 'contact@port.ma', password: secret,
    });
    put.flush(SAVED);
    fixture.detectChanges();
    expect(cmp.draft.password).toBe('');
    expect(text(fixture.nativeElement)).toContain('contact@port.ma');
    // Mot de passe vide après enregistrement : le serveur garde le sien.
    expect(cmp.canSave()).toBe(true);
    http.verify();
  });

  it('envoie un essai et montre la raison d’un échec', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/agency/email-sender').flush(SAVED);
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    cmp.test();
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/agency/email-sender/test')
      .flush({ sent: false, to: 'admin@port.ma', message: 'Essai non envoyé : le serveur a refusé l’identifiant ou le mot de passe.' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('refusé l’identifiant');

    cmp.remove();
    http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/agency/email-sender').flush(null);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Aucun e-mail client ne part');
    http.verify();
  });

  it('ne montre rien à un manager (réservé à l’administrateur)', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/agency/email-sender').flush({}, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement).trim()).toBe('');
    http.verify();
  });
});
