import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { vi } from 'vitest';
import { DsToastService } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { TemplatesOverview, WhatsAppTemplateView } from '../../services/whatsapp-template-api.service';
import { WhatsappTemplatesSettingsComponent } from './whatsapp-templates-settings.component';

const URL = '/api/whatsapp/templates';
const view = (p: Partial<WhatsAppTemplateView>): WhatsAppTemplateView => ({
  id: 1, name: 'papiers', title: 'Papiers à fournir', source: 'AGENCY', language: 'fr', category: 'UTILITY', status: 'DRAFT',
  text: 'Bonjour {{CLIENT_FIRST_NAME}}, il manque vos papiers.', draft: null, automatic: false, sentToMeta: false, rejectionReason: null,
  submittedAt: null, checkedAt: null, updatedAt: null, ...p,
});
const overview = (p: Partial<TemplatesOverview> = {}): TemplatesOverview => ({
  connection: 'READY',
  templates: [view({}), view({ id: 2, name: 'relance', title: 'Relance', status: 'REJECTED', rejectionReason: 'PROMOTIONAL', sentToMeta: true })],
  library: [{ name: 'documents_request', title: 'Demande de documents', category: 'UTILITY', languages: ['fr', 'ar'], text: 'Bonjour {{CLIENT_FIRST_NAME}}, merci.', automatic: false }],
  fields: [
    { code: 'CLIENT_FIRST_NAME', label: 'Prénom du client', exampleFr: 'Yasmine', exampleAr: 'ياسمين', offered: true },
    { code: 'BOOKING_LINK', label: 'Lien d’annulation de la visite', exampleFr: 'x', exampleAr: 'x', offered: false },
  ],
  ...p,
});

describe('Paramètres → Modèles WhatsApp', () => {
  const toast = { success: vi.fn(), error: vi.fn() };
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  async function open(address: string, data = overview(), role = 'MANAGER') {
    vi.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'm', component: WhatsappTemplatesSettingsComponent }]),
        provideHttpClient(), provideHttpClientTesting(),
        { provide: DsToastService, useValue: toast },
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create(address);
    http.expectOne(URL).flush(data);
    harness.detectChanges();
    return harness.routeNativeElement as HTMLElement;
  }

  const click = (el: HTMLElement, label: string) => {
    const b = Array.from(el.querySelectorAll('button')).find((x) => x.textContent!.trim() === label);
    expect(b, label).toBeTruthy();
    b!.click();
    harness.detectChanges();
  };

  it('ouvre le modèle de l’adresse et explique le refus de Meta', async () => {
    const el = await open('/m?modele=2');
    expect(el.querySelector('#wt-title')!.textContent).toBe('Relance');
    expect(el.querySelector('[data-testid="wt-rejection"]')!.textContent).toContain('Ce texte fait de la promotion');
    expect(el.querySelector('[data-testid="wa-template-text"]')!.textContent).toBe('Bonjour Yasmine, il manque vos papiers.');
  });

  it('filtre par état', async () => {
    const el = await open('/m');
    click(el, 'Brouillons 1');
    expect(Array.from(el.querySelectorAll('[aria-labelledby="wt-mine"] strong')).map((s) => s.textContent)).toEqual(['Papiers à fournir']);
  });

  it('écrit un modèle avec une partie choisie, puis l’envoie à Meta', async () => {
    const el = await open('/m');
    click(el, 'Nouveau modèle');
    expect(el.textContent).not.toContain('+ Lien d’annulation');
    const c = harness.routeDebugElement!.query((d) => d.name === 'app-whatsapp-template-editor').componentInstance;
    c.title.set('Clés à rendre');
    c.text.set('Bonjour ');
    harness.detectChanges();
    await harness.fixture.whenStable();
    c.insert('Prénom du client');
    harness.detectChanges();
    expect(c.problem()).toContain('commence ou finit');
    c.text.update((t: string) => `${t}, rendez les clés.`);
    harness.detectChanges();
    expect(c.problem()).toBe('');
    click(el, 'Envoyer à Meta');
    const create = http.expectOne((r) => r.method === 'POST' && r.url === URL);
    expect(create.request.body).toEqual({
      title: 'Clés à rendre', category: 'UTILITY', language: 'fr', text: 'Bonjour {{CLIENT_FIRST_NAME}}, rendez les clés.', translationOf: null,
    });
    create.flush(view({ id: 9 }));
    http.expectOne(`${URL}/9/submit`).flush(view({ id: 9, status: 'PENDING' }));
    http.expectOne(URL).flush(overview());
    await harness.fixture.whenStable();
    expect(toast.success).toHaveBeenCalledWith('Envoyé à Meta : réponse en 24 h au plus.');
    expect(TestBed.inject(Router).url).toBe('/m?modele=9');
  });

  it('WhatsApp non relié : on prépare, on n’envoie pas', async () => {
    const el = await open('/m?modele=1', overview({ connection: 'NOT_CONNECTED' }));
    expect(el.querySelector('[data-testid="wt-connection"]')!.textContent).toContain('L’administrateur de l’agence le relie');
    const send = Array.from(el.querySelectorAll('button')).find((b) => b.textContent!.includes('Envoyer à Meta'))!;
    expect(send.disabled).toBe(true);
    click(el, 'Modifier');
    expect(el.textContent).toContain('L’envoi à Meta s’ouvrira quand');
  });

  it('dit le refus du serveur', async () => {
    const el = await open('/m?modele=1');
    click(el, 'Envoyer à Meta');
    http.expectOne(`${URL}/1/submit`).flush({ detail: 'Un modèle porte déjà ce nom.' }, { status: 409, statusText: 'x' });
    expect(toast.error).toHaveBeenCalledWith('Un modèle porte déjà ce nom.');
  });
});
