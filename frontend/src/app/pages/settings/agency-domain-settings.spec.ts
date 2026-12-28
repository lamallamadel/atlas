import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AgencyDomainSettingsComponent, domainError } from './agency-domain-settings.component';

describe('Paramètres — domaine propre', () => {
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create() {
    TestBed.configureTestingModule({
      imports: [AgencyDomainSettingsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AgencyDomainSettingsComponent);
    return { fixture, http };
  }

  it('valide le nom de domaine', () => {
    expect(domainError('')).toBeNull();
    expect(domainError('immo.mon-agence.ma')).toBeNull();
    expect(domainError('Immo.Mon-Agence.MA.')).toBeNull();
    expect(domainError('mon agence')).toContain('non valide');
    expect(domainError('localhost')).toContain('non valide');
  });

  it('ajoute le domaine puis le vérifie', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/custom-domains').flush([]);
    http.expectOne('/api/v1/custom-domains/availability').flush({ available: true, cnameTarget: 'domaines.atlas.example', certificates: true });
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    expect(text(fixture.nativeElement)).toContain('Votre domaine');
    cmp.draft = 'immo.port.ma';
    cmp.add();
    const add = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/custom-domains');
    expect(add.request.body).toEqual({ domain: 'immo.port.ma', isPrimary: true });
    add.flush({ domain: 'immo.port.ma', isPrimary: true, dnsConfigured: false, cnameTarget: 'domaines.atlas.example', txtVerificationCode: 'atlas-verify-1', status: 'pending_verification' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('immo.port.ma → atlas-verify-1');

    cmp.verify(cmp.domains()[0]);
    http.expectOne('/api/v1/custom-domains/immo.port.ma/verify').flush({ verified: true });
    http.expectOne('/api/v1/custom-domains').flush([{ domain: 'immo.port.ma', isPrimary: true, dnsConfigured: true, cnameTarget: 'domaines.atlas.example', txtVerificationCode: 'atlas-verify-1', status: 'ssl_pending' }]);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Vérifié, certificat en attente');
    expect(text(fixture.nativeElement)).toContain('certificat https est en cours d\'émission');
    http.verify();
  });

  it('montre le domaine ouvert en https une fois le certificat vu', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/custom-domains').flush([{ domain: 'immo.port.ma', isPrimary: true, dnsConfigured: true, cnameTarget: 'domaines.atlas.example', txtVerificationCode: 'atlas-verify-1', status: 'active', sslEnabled: true, sslExpiresAt: '2027-03-01T00:00:00' }]);
    http.expectOne('/api/v1/custom-domains/availability').flush({ available: true, cnameTarget: 'domaines.atlas.example', certificates: true });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Actif en https');
    expect(el.querySelector('a[href="https://immo.port.ma"]')).not.toBeNull();
    expect(text(el)).not.toContain('Vérifier');
    http.verify();
  });

  it('ne propose pas l’ajout tant que le domaine propre n’est pas ouvert sur Atlas', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/custom-domains').flush([]);
    http.expectOne('/api/v1/custom-domains/availability').flush({ available: false, cnameTarget: null, certificates: false });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('pas encore ouvert sur Atlas');
    expect(el.querySelector('form')).toBeNull();
    http.verify();
  });

  it('ne montre rien à un manager (réservé à l’administrateur)', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/custom-domains').flush({}, { status: 403, statusText: 'Forbidden' });
    http.expectNone('/api/v1/custom-domains/availability');
    fixture.detectChanges();
    expect(text(fixture.nativeElement).trim()).toBe('');
    http.verify();
  });
});
