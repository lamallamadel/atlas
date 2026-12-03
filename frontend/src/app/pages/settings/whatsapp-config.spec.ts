import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { WhatsAppConfigComponent, appSecretError, metaIdError, qualityLabel, tokenError } from './whatsapp-config.component';
import { WhatsAppConfig } from '../../services/integrations-api.service';
import { SILENT_HTTP_ERRORS } from '../../interceptors/correlation-id.interceptor';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
const URL_CONFIG = '/api/v1/integrations/whatsapp/config';

const EMPTY: WhatsAppConfig = {
  configured: false, enabled: false, phoneNumberId: null, businessAccountId: null, displayPhoneNumber: null,
  verifiedName: null, qualityRating: null, verifiedAt: null, hasAccessToken: false, hasAppSecret: false,
  webhookUrl: 'https://afroware.app/api/v1/webhooks/whatsapp/inbound', verifyToken: null, updatedAt: null,
};

const CONNECTED: WhatsAppConfig = {
  ...EMPTY, configured: true, enabled: true, phoneNumberId: '106540352242922', businessAccountId: '102290129340398',
  displayPhoneNumber: '+212 6 61 23 45 67', verifiedName: 'Agence du Port', qualityRating: 'GREEN',
  verifiedAt: new Date(Date.now() - 3 * 60_000).toISOString(), hasAccessToken: true, hasAppSecret: true,
  verifyToken: 'Vt3_qY8n-verify-token-abcdefghijklmnopqrstu',
};

const TOKEN = 'EAAGm0PX4ZCpsBAJZBexample1234567890abcdef';
const SECRET = '0123456789abcdef0123456789abcdef';

describe('Paramètres — configuration WhatsApp', () => {
  let http: HttpTestingController;

  function create(config: WhatsAppConfig = EMPTY) {
    TestBed.configureTestingModule({
      imports: [WhatsAppConfigComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(WhatsAppConfigComponent);
    fixture.detectChanges();
    http.expectOne(URL_CONFIG).flush(config);
    fixture.detectChanges();
    return fixture;
  }

  it('exige les quatre éléments de Meta pour une première connexion', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Vérifier et connecter');
    expect(el.querySelector('#wa-webhook')).toBeNull();
    cmp.form.phoneNumberId = '106540352242922';
    cmp.form.accessToken = TOKEN;
    cmp.touch();
    expect(cmp.canSave()).toBe(false);
    cmp.form.appSecret = SECRET;
    cmp.touch();
    expect(cmp.canSave()).toBe(true);
  });

  it('protège les champs secrets contre le remplissage automatique', () => {
    const el = create().nativeElement as HTMLElement;
    const secrets = Array.from(el.querySelectorAll('input[type="password"]')) as HTMLInputElement[];
    expect(secrets.length).toBe(2);
    secrets.forEach((i) => expect(i.getAttribute('autocomplete')).toBe('new-password'));
  });

  it('envoie la saisie nettoyée, puis vide les secrets et montre le webhook', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;
    cmp.form = { phoneNumberId: ' 1065 4035 2242 922 ', businessAccountId: '', accessToken: ` ${TOKEN}\n`, appSecret: SECRET };
    cmp.touch();
    cmp.save();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === URL_CONFIG);
    expect(req.request.body).toEqual({ phoneNumberId: '106540352242922', businessAccountId: null, accessToken: TOKEN, appSecret: SECRET });
    // L'erreur s'affiche sous le formulaire : pas de seconde notification globale.
    expect(req.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
    req.flush(CONNECTED);
    fixture.detectChanges();
    expect(cmp.form.accessToken).toBe('');
    expect(cmp.form.appSecret).toBe('');
    const el = fixture.nativeElement as HTMLElement;
    expect((el.querySelector('#wa-verify') as HTMLInputElement).value).toBe(CONNECTED.verifyToken);
    expect((el.querySelector('#wa-url') as HTMLInputElement).value).toBe(CONNECTED.webhookUrl);
    expect(text(el)).toContain('+212 6 61 23 45 67');
    expect(text(el)).toContain('Qualité bonne');
    http.verify();
  });

  it('garde à l’écran la raison du refus de Meta, deux-points compris', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;
    cmp.form = { phoneNumberId: '106540352242922', businessAccountId: '', accessToken: TOKEN, appSecret: SECRET };
    cmp.touch();
    cmp.save();
    http.expectOne(URL_CONFIG).flush(
      { detail: 'Meta refuse le jeton d\'accès : il est invalide ou expiré.' },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Meta refuse le jeton d\'accès : il est invalide ou expiré.');
    expect(cmp.form.accessToken).toBe(TOKEN);
  });

  it('modifie sans ressaisir les clés enregistrées', () => {
    const fixture = create(CONNECTED);
    const cmp = fixture.componentInstance;
    expect(cmp.form.phoneNumberId).toBe('106540352242922');
    expect(cmp.canSave()).toBe(true);
    const el = fixture.nativeElement as HTMLElement;
    expect((el.querySelector('input[name="accessToken"], input[type="password"]') as HTMLInputElement).placeholder)
      .toContain('laissez vide');
    cmp.save();
    const req = http.expectOne(URL_CONFIG);
    expect(req.request.body.accessToken).toBeNull();
    expect(req.request.body.appSecret).toBeNull();
    req.flush(CONNECTED);
  });

  it('teste, suspend et supprime avec confirmation', () => {
    const fixture = create(CONNECTED);
    const cmp = fixture.componentInstance;
    cmp.test();
    http.expectOne((r) => r.method === 'POST' && r.url === `${URL_CONFIG}/test`).flush(CONNECTED);
    cmp.toggle(false);
    const toggle = http.expectOne((r) => r.method === 'PUT' && r.url === `${URL_CONFIG}/enabled`);
    expect(toggle.request.body).toEqual({ enabled: false });
    toggle.flush({ ...CONNECTED, enabled: false });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Suspendue');
    cmp.confirmDelete.set(true);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('ses clés seront effacées');
    cmp.remove();
    http.expectOne((r) => r.method === 'DELETE' && r.url === URL_CONFIG).flush(EMPTY);
    expect(cmp.config()!.configured).toBe(false);
    http.verify();
  });

  it('explique un refus d’accès à un non-administrateur', () => {
    TestBed.configureTestingModule({
      imports: [WhatsAppConfigComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const fixture = TestBed.createComponent(WhatsAppConfigComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne(URL_CONFIG).flush({}, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Seul l’administrateur de l’agence configure WhatsApp.');
  });

  it('valide les identifiants comme le serveur', () => {
    expect(metaIdError('', true)).toBe('Obligatoire.');
    expect(metaIdError('', false)).toBeNull();
    expect(metaIdError('+212 661', true)).not.toBeNull();
    expect(metaIdError('1065 4035', true)).toBeNull();
    expect(appSecretError('pas-une-cle', true)).not.toBeNull();
    expect(appSecretError(SECRET.toUpperCase(), true)).toBeNull();
    expect(tokenError('', false)).toBeNull();
    expect(tokenError('EAA123', true)).not.toBeNull();
    expect(qualityLabel('RED')!.label).toBe('Qualité faible');
    expect(qualityLabel(null)).toBeNull();
  });
});
