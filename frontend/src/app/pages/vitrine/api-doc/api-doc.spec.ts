import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ApiDocComponent } from './api-doc.component';
import { API_EVENTS, API_ROUTES } from './api-doc.content';
import { VITRINE_ROUTES } from '../vitrine.routes';

/** Les événements que le backend envoie vraiment (`publicapi/ApiEvent.TYPES`). */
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
});
