import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { ApiAccessSettingsComponent, webhookUrlError } from './acces-api-settings.component';
import { DeveloperPortalApiService } from '../../services/developer-portal-api.service';
import { FeatureService } from '../../services/feature.service';
import { ApiKey, ApiKeyStatus, ApiTier, WebhookStatus, WebhookSubscription } from '../../models/api-marketplace.models';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

function key(id: number, status: ApiKeyStatus = ApiKeyStatus.ACTIVE): ApiKey {
  return { id, name: `Clé ${id}`, keyPrefix: 'atlas_ab12cd', status, tier: ApiTier.FREE, createdAt: '2026-12-01T10:00:00' };
}
function hook(id: number, status = WebhookStatus.ACTIVE): WebhookSubscription {
  return { id, name: 'ERP', url: 'https://erp.example.ma/hooks', eventType: 'dossier.created', status, failureCount: 1, successCount: 9, createdAt: '2026-12-01T10:00:00' };
}

function setup(over: Partial<Record<keyof DeveloperPortalApiService, unknown>> = {}, publicApi = true) {
  const api = {
    listApiKeys: vi.fn(() => of([key(1), key(2, ApiKeyStatus.REVOKED)])),
    createApiKey: vi.fn(() => of({ ...key(3), plainTextKey: 'atlas_secret_value_1234567890' })),
    revokeApiKey: vi.fn(() => of(undefined)),
    getKeyLimits: vi.fn(() => of({ ceiling: 60 })),
    updateApiKey: vi.fn(() => of(key(1))),
    getApiKeyUsage: vi.fn(() => of([])),
    getUsageStats: vi.fn(() => of({ days: 30, from: '2026-11-10', to: '2026-12-09', totals: { requests: 0, errors: 0, rateLimited: 0, avgResponseMs: null }, daily: [], endpoints: [], keys: [] })),
    listWebhooks: vi.fn(() => of([hook(7)])),
    createWebhook: vi.fn(() => of(hook(8))),
    updateWebhookStatus: vi.fn(() => of(undefined)),
    deleteWebhook: vi.fn(() => of(undefined)),
    getWebhook: vi.fn(() => of({ ...hook(7), secret: 'whsec_abcdef' })),
    getWebhookDeliveries: vi.fn(() => of({ content: [{ id: 1, eventType: 'dossier.created', status: 'FAILED', attemptCount: 3, lastAttemptAt: '2026-12-08T09:00:00', responseStatusCode: 500 }] })),
    ...over,
  };
  TestBed.configureTestingModule({
    imports: [ApiAccessSettingsComponent],
    providers: [
      provideRouter([]),
      { provide: DeveloperPortalApiService, useValue: api },
      { provide: FeatureService, useValue: { isEnabled: (k: string) => k !== 'addon.public_api' || publicApi } },
    ],
  });
  const fixture = TestBed.createComponent(ApiAccessSettingsComponent);
  fixture.detectChanges();
  return { fixture, api, el: fixture.nativeElement as HTMLElement, cmp: fixture.componentInstance };
}

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`bouton « ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}

describe('Paramètres → Accès API', () => {
  it('keeps the keys (Mubawab and Avito feeds) but hides dossiers and webhooks without the public API module', () => {
    const { el, api } = setup({}, false);
    expect(el.querySelectorAll('[data-testid="api-key"]').length).toBe(2);
    expect(text(el)).toContain('/syndication/mubawab');
    expect(text(el)).not.toContain('/api/public/v1/dossiers');
    expect(text(el)).not.toContain('Webhooks');
    expect(api.listWebhooks).not.toHaveBeenCalled();
  });

  it('lists the keys in French and explains how to call the API', () => {
    const { el } = setup();
    const keys = Array.from(el.querySelectorAll('[data-testid="api-key"]')).map((e) => text(e));
    expect(keys[0]).toContain('Clé 1');
    expect(keys[0]).toContain('Active');
    expect(keys[0]).toContain('atlas_ab12cd…');
    expect(keys[1]).toContain('Révoquée');
    expect(text(el)).toContain('X-API-Key');
    expect(text(el)).toContain('/api/public/v1/dossiers');
    expect(text(el)).not.toMatch(/Failed|successfully|Gratuit \(Free\)|Entreprise/);
  });

  it('creates a key without choosing a tier and shows it only once', async () => {
    const { el, fixture, api } = setup();
    button(el, 'Créer une clé').click();
    fixture.detectChanges();
    await fixture.whenStable();
    const name = el.querySelector('input[name="keyName"]') as HTMLInputElement;
    name.value = 'Logiciel comptable';
    name.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(el, 'Créer la clé').click();
    fixture.detectChanges();

    // Par défaut : lecture seule, à la limite la plus haute de l'offre.
    expect(api.createApiKey).toHaveBeenCalledWith({ name: 'Logiciel comptable', scopes: 'READ', requestsPerMinute: 60 });
    const shown = el.querySelector('[data-testid="new-key"]');
    expect(text(shown)).toContain('atlas_secret_value_1234567890');
    expect(text(shown)).toContain('ne sera plus affichée');

    button(el, 'J’ai copié la clé').click();
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="new-key"]')).toBeNull();
    expect(text(el)).not.toContain('atlas_secret_value_1234567890');
  });

  it('creates a key that can write, with its own limit, and refuses a limit above the plan', async () => {
    const { el, fixture, api } = setup();
    button(el, 'Créer une clé').click();
    fixture.detectChanges();
    await fixture.whenStable();
    const name = el.querySelector('input[name="keyName"]') as HTMLInputElement;
    name.value = 'Zapier';
    name.dispatchEvent(new Event('input'));
    (el.querySelector('input[name="keyScope"][value="WRITE"]') as HTMLInputElement).click();
    const limit = el.querySelector('input[name="keyLimit"]') as HTMLInputElement;
    expect(text(el)).toContain('Au plus 60 par minute');
    limit.value = '61';
    limit.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(el, 'Créer la clé').click();
    fixture.detectChanges();
    expect(api.createApiKey).not.toHaveBeenCalled();
    expect(text(el.querySelector('#key-error'))).toBe('Choisissez une limite entre 1 et 60 requêtes par minute.');

    limit.value = '30';
    limit.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(el, 'Créer la clé').click();
    fixture.detectChanges();
    expect(api.createApiKey).toHaveBeenCalledWith({ name: 'Zapier', scopes: 'READ,WRITE', requestsPerMinute: 30 });
  });

  it('shows what each key may do and changes its scope and limit', async () => {
    const { el, fixture, api } = setup({
      listApiKeys: vi.fn(() => of([{ ...key(1), canWrite: true, requestsPerMinute: 60 }])),
    });
    const first = el.querySelector('[data-testid="api-key"]') as HTMLElement;
    expect(text(first.querySelector('[data-testid="api-key-scope"]'))).toBe('Lecture et création · 60 requêtes par minute');

    button(first, 'Modifier').click();
    fixture.detectChanges();
    await fixture.whenStable();
    (first.querySelector('input[name="editScope"][value="READ"]') as HTMLInputElement).click();
    const limit = first.querySelector('input[name="editLimit"]') as HTMLInputElement;
    expect(limit.value).toBe('60');
    limit.value = '10';
    limit.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(first, 'Enregistrer').click();
    fixture.detectChanges();
    expect(api.updateApiKey).toHaveBeenCalledWith(1, { scopes: 'READ', requestsPerMinute: 10 });
    expect(first.querySelector('input[name="editLimit"]')).toBeNull();
  });

  it('asks before revoking a key', () => {
    const { el, fixture, api } = setup();
    const first = el.querySelector('[data-testid="api-key"]') as HTMLElement;
    button(first, 'Révoquer').click();
    fixture.detectChanges();
    expect(api.revokeApiKey).not.toHaveBeenCalled();
    expect(text(first)).toContain('Les outils qui l’utilisent perdront l’accès');
    button(first, 'Révoquer définitivement').click();
    fixture.detectChanges();
    expect(api.revokeApiKey).toHaveBeenCalledWith(1);
    expect(api.listApiKeys).toHaveBeenCalledTimes(2);
  });

  it('checks the webhook URL before sending and shows the server refusal', async () => {
    expect(webhookUrlError('')).toBe('Obligatoire.');
    expect(webhookUrlError('http://erp.example.ma')).toBe('Adresse en https:// obligatoire.');
    expect(webhookUrlError('https://erp.example.ma/hooks')).toBeNull();

    const refusal = new HttpErrorResponse({ status: 400, error: { detail: 'WEBHOOK_TARGET_REFUSED: adresse du réseau interne refusée.' } });
    const { el, fixture, api } = setup({ createWebhook: vi.fn(() => throwError(() => refusal)) });
    button(el, 'Ajouter un webhook').click();
    fixture.detectChanges();
    await fixture.whenStable();
    const set = (n: string, v: string) => {
      const i = el.querySelector(`input[name="${n}"]`) as HTMLInputElement;
      i.value = v;
      i.dispatchEvent(new Event('input'));
    };
    set('hookName', 'ERP');
    set('hookUrl', 'http://interne');
    fixture.detectChanges();
    button(el, 'Enregistrer le webhook').click();
    fixture.detectChanges();
    expect(api.createWebhook).not.toHaveBeenCalled();
    expect(text(el)).toContain('Adresse en https:// obligatoire.');

    set('hookUrl', 'https://10.0.0.5/hooks');
    fixture.detectChanges();
    button(el, 'Enregistrer le webhook').click();
    fixture.detectChanges();
    expect(api.createWebhook).toHaveBeenCalledWith({ name: 'ERP', url: 'https://10.0.0.5/hooks', eventType: 'dossier.created' });
    expect(text(el)).toContain('adresse du réseau interne refusée.');
  });

  it('pauses a webhook and shows its last deliveries', () => {
    const { el, fixture, api } = setup();
    const card = el.querySelector('[data-testid="webhook"]') as HTMLElement;
    expect(text(card)).toContain('Dossier créé');
    expect(text(card)).toContain('Actif');
    button(card, 'Suspendre').click();
    expect(api.updateWebhookStatus).toHaveBeenCalledWith(7, WebhookStatus.PAUSED);

    button(card, 'Voir les envois').click();
    fixture.detectChanges();
    const deliveries = text(el.querySelector('[data-testid="deliveries"]'));
    expect(deliveries).toContain('Échec');
    expect(deliveries).toContain('500');
    expect(deliveries).toContain('3 tentatives');
    expect(text(el)).toContain('whsec_abcdef');
  });

  it('says which webhooks a tool made and why one was paused, and offers only events Atlas sends', () => {
    const paused = { ...hook(9), createdVia: 'API' as const, status: WebhookStatus.PAUSED, consecutiveFailures: 50 };
    const { el, fixture } = setup({ listWebhooks: vi.fn(() => of([hook(7), paused])) });
    const cards = Array.from(el.querySelectorAll('[data-testid="webhook"]')) as HTMLElement[];
    expect(cards[0].querySelector('[data-testid="webhook-via-api"]')).toBeNull();
    expect(text(cards[1].querySelector('[data-testid="webhook-via-api"]'))).toContain("clé d'API");
    expect(text(cards[1].querySelector('[data-testid="webhook-paused-reason"]'))).toContain('50 échecs à la suite');

    button(el, 'Ajouter un webhook').click();
    fixture.detectChanges();
    const options = Array.from(el.querySelectorAll('option')).map((o) => o.value);
    expect(options).toContain('annonce.published');
    expect(options).not.toContain('dossier.updated');
    expect(options).not.toContain('message.sent');
  });
});
