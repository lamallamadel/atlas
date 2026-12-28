import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { LOCALE_ID } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { MandateSignaturePanelComponent } from './mandate-signature-panel.component';
import { AuthService } from '../services/auth.service';
import { MandateSignatureView } from '../services/mandate-api.service';

const SHA = 'a'.repeat(64);

function status(over: Partial<MandateSignatureView> = {}): MandateSignatureView {
  return {
    mode: 'ONLINE', canSignOnline: true, blockedReason: null, templateVersion: 'MANDAT-2026-12-v1', templateValidated: false,
    documentSha256: SHA, ownerSignedAt: null, agencySignedAt: null, agencySignerName: null, completed: false,
    signedDocumentSha256: null, level: 'SIMPLE', provider: null, ...over,
  };
}

describe('MandateSignaturePanelComponent', () => {
  let http: HttpTestingController;
  let role = 'MANAGER';

  beforeAll(() => registerLocaleData(localeFr));

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MandateSignaturePanelComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: LOCALE_ID, useValue: 'fr' }, { provide: AuthService, useValue: { hasRole: (r: string) => r === role } }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function create(side: 'owner' | 'agency', s: MandateSignatureView) {
    const fixture = TestBed.createComponent(MandateSignaturePanelComponent);
    fixture.componentRef.setInput('mandateId', 7);
    fixture.componentRef.setInput('side', side);
    fixture.detectChanges();
    const base = side === 'owner' ? '/api/v1/owner' : '/api/v1/marketplace';
    http.expectOne(`${base}/mandates/7/signature`).flush(s);
    http.expectOne(`${base}/mandates/7/document`).flush({ html: '<p>Mandat</p>', documentSha256: SHA, templateVersion: 'MANDAT-2026-12-v1', signed: false });
    fixture.detectChanges();
    return fixture;
  }

  it('owner: gets a code, then signs the document it read', () => {
    const fixture = create('owner', status());
    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).toContain('Modèle en attente de validation');
    expect(el.textContent).toContain('Signature électronique simple');

    fixture.componentInstance.sendCode();
    http.expectOne('/api/v1/owner/mandates/7/signature/start').flush({ channel: 'WHATSAPP' });
    fixture.detectChanges();
    expect(el.textContent).toContain('Code reçu par WhatsApp');

    fixture.componentInstance.code = '123456';
    fixture.componentInstance.signOwner();
    const req = http.expectOne('/api/v1/owner/mandates/7/signature');
    expect(req.request.body).toEqual({ code: '123456', documentSha256: SHA });
    req.flush(status({ ownerSignedAt: '2026-12-13T10:00:00' }));
    fixture.detectChanges();
    expect(el.textContent).toContain('L’agence doit encore signer');
  });

  it('agency: sends consent with the document fingerprint and reports completion', () => {
    const fixture = create('agency', status({ ownerSignedAt: '2026-12-13T10:00:00' }));
    let done = false;
    fixture.componentInstance.completed.subscribe(() => (done = true));
    fixture.componentInstance.consent = true;
    fixture.componentInstance.signAgency();
    const req = http.expectOne('/api/v1/marketplace/mandates/7/signature');
    expect(req.request.body).toEqual({ consent: true, documentSha256: SHA });
    req.flush(status({ ownerSignedAt: '2026-12-13T10:00:00', agencySignedAt: '2026-12-13T11:00:00', completed: true }));
    expect(done).toBe(true);
    // Rechargement après la seconde signature.
    http.expectOne('/api/v1/marketplace/mandates/7/signature').flush(status({ completed: true }));
    http.expectOne('/api/v1/marketplace/mandates/7/document').flush({ html: '<p>Signé</p>', documentSha256: SHA, templateVersion: 'MANDAT-2026-12-v1', signed: true });
  });

  it('RC et ICE manquants : personne ne signe, le manager les indique et le mandat est relu', () => {
    const blocked = status({ canSignOnline: false, blockedReason: 'AGENCY_IDENTITY_MISSING' });
    const owner = create('owner', blocked).nativeElement as HTMLElement;
    expect(owner.textContent).toContain('dès que l\'agence les aura indiqués');
    expect(owner.textContent).not.toContain('Recevoir le code');

    role = 'AGENT';
    expect((create('agency', blocked).nativeElement as HTMLElement).textContent).toContain('Demandez à votre administrateur');

    role = 'MANAGER';
    const fixture = create('agency', blocked);
    fixture.componentInstance.rc = ' RC 1 ';
    fixture.componentInstance.ice = '001122334000055';
    fixture.componentInstance.saveIdentity();
    const req = http.expectOne('/api/v1/agency/marketplace-profile/verification');
    expect(req.request.body).toEqual({ rc: 'RC 1', ice: '001122334000055' });
    req.flush({});
    http.expectOne('/api/v1/marketplace/mandates/7/signature').flush(status());
    http.expectOne('/api/v1/marketplace/mandates/7/document').flush({ html: '<p>Mandat</p>', documentSha256: SHA, templateVersion: 'MANDAT-2026-12-v1', signed: false });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Signer pour l\'agence');
  });

  it('paper mode: no online signing, agency is told to declare the paper signature', () => {
    const fixture = create('agency', status({ mode: 'PAPER', canSignOnline: false, blockedReason: 'ESIGN_DISABLED' }));
    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).toContain('déclarez-le signé');
    expect(el.textContent).not.toContain('Signer pour l\'agence');
  });
});
