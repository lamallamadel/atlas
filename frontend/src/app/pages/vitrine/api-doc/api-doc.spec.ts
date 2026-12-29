import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ApiDocComponent } from './api-doc.component';
import { API_EVENTS, API_ROUTES, OAUTH_SCOPES } from './api-doc.content';
import { VITRINE_ROUTES } from '../vitrine.routes';

/** Les événements que le backend envoie vraiment (`publicapi/ApiEvent.TYPES`). */
/** Les portées d'application du backend (`oauthapps/OAuthScope`, SF-28). */
const OAUTH_SCOPE_VALUES = [
  'dossiers.read', 'dossiers.write', 'annonces.read', 'appointments.read', 'webhooks.manage', 'offline_access',
];

const SENT_EVENTS = [
  'dossier.created', 'dossier.status_changed', 'appointment.scheduled', 'appointment.updated',
  'appointment.cancelled', 'message.received', 'annonce.published',
];

describe('Vitrine — documentation de l’API (SF-20, EX-API-016)', () => {
  afterEach(() => TestBed.resetTestingModule());

  function render() {
    TestBed.configureTestingModule({ imports: [ApiDocComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(ApiDocComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('est servie sur /biz/api', () => {
    expect(VITRINE_ROUTES.find(r => r.path === 'api')?.component).toBe(ApiDocComponent);
  });

  it('donne un exemple de réponse pour chaque route, et le format de chaque événement envoyé', () => {
    const el = render();
    expect(el.querySelectorAll('.ad-route').length).toBe(API_ROUTES.length);
    for (const r of API_ROUTES) expect(r.response.trim().length).toBeGreaterThan(0);
    expect(API_EVENTS.map(e => e.name).sort()).toEqual([...SENT_EVENTS].sort());
    expect(el.querySelectorAll('[data-testid="api-event"]').length).toBe(SENT_EVENTS.length);
    const text = el.textContent ?? '';
    expect(text).toContain('X-API-Key');
    expect(text).toContain('Idempotency-Key');
    expect(text).toContain('X-Webhook-Signature');
    expect(text).toContain('Paramètres → Accès API');
    // Les événements qu'Atlas n'envoie pas ne sont pas promis.
    expect(text).not.toMatch(/dossier\.updated|message\.sent|Zapier/);
  });

  it('documente les applications OAuth : portées du backend, une portée par route', () => {
    const el = render();
    expect(OAUTH_SCOPES.map((x) => x.value)).toEqual(OAUTH_SCOPE_VALUES);
    for (const r of API_ROUTES) expect(OAUTH_SCOPE_VALUES).toContain(r.oauth);
    expect(el.querySelectorAll('[data-testid="oauth-scope"]').length).toBe(OAUTH_SCOPE_VALUES.length);
    const text = el.textContent ?? '';
    expect(text).toContain('Paramètres → Applications');
    expect(text).toContain('PKCE');
    expect(text).toContain('client_credentials');
  });

  it('donne le pas à pas d’une application privée (EX-OAU-021) : PKCE, échange, renouvellement, agence', () => {
    const el = render();
    const steps = el.querySelectorAll('[data-testid="oauth-step"]');
    expect(steps.length).toBe(4);
    const text = el.textContent ?? '';
    expect(text).toContain('code_challenge_method=S256');
    expect(text).toContain('grant_type=authorization_code');
    expect(text).toContain('grant_type=refresh_token');
    expect(text).toContain('OAUTH_APP_NOT_ALLOWED');
    expect(text).toContain('24 heures');
  });
});
