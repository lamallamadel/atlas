import { VoiceApiService } from '../../services/voice-api.service';
import { of } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { IntegrationsSettingsComponent, templateBadge } from './integrations-settings.component';
import { FeedIntegration, Integrations, sinceLabel } from '../../services/integrations-api.service';
import { Router, provideRouter } from '@angular/router';
import { AuthService } from '../../services/auth.service';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

function feed(kind: FeedIntegration['kind'], extra: Partial<FeedIntegration> = {}): FeedIntegration {
  return { kind, state: 'OFF', url: null, listings: 3, lastFetchedAt: null, fetchCount: 0, canManage: true, ...extra };
}

const MANAGER: Integrations = {
  whatsapp: {
    state: 'CONNECTED', phone: '•••• 2922', sent7d: 12, failed7d: 1,
    lastSentAt: null, lastReceivedAt: new Date(Date.now() - 2 * 3600_000).toISOString(),
    templates: [
      { name: 'lead_acknowledgement', label: 'Accusé de réception d’un contact', language: 'fr', status: 'APPROVED', id: 1 },
      { name: 'visit_booking_confirmation', label: 'Confirmation de visite réservée', language: 'fr', status: 'PENDING', id: 2 },
      { name: 'closing_condition_reminder', label: 'Rappel avant une échéance de signature', language: 'fr', status: 'MISSING', id: null },
    ],
  },
  mubawab: feed('MUBAWAB', { state: 'ACTIVE', url: 'https://afroware.app/api/v1/portal/feeds/abc.xml', lastFetchedAt: new Date(Date.now() - 5 * 60_000).toISOString(), fetchCount: 9 }),
  avito: feed('AVITO'),
  calendar: feed('ICAL', { listings: 4 }),
};

const W = '/?integration=whatsapp';

describe('Paramètres — intégrations', () => {
  let http: HttpTestingController;

  function create(data: Integrations = MANAGER, role = 'MANAGER', url = '/') {
    TestBed.configureTestingModule({
      imports: [IntegrationsSettingsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
        { provide: VoiceApiService, useValue: { availability: () => of({ enabled: false, agentPhone: false, callerNumber: null }), config: () => of({ configured: false, enabled: false, accountSid: null, callerNumber: null, friendlyName: null, verifiedAt: null }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    return TestBed.inject(Router).navigateByUrl(url).then(() => {
      const fixture = TestBed.createComponent(IntegrationsSettingsComponent);
      fixture.detectChanges();
      http.match('/api/v1/integrations/catalog').forEach((r) => r.flush([]));
      http.match('/api/v1/integrations/settings').forEach((r) => r.flush([]));
      http.match('/api/v1/integrations/members').forEach((r) => r.flush({ members: [], agency: [], directoryComplete: true }));
      http.match('/api/v1/integrations/accounting/connection').forEach((r) => r.flush(null, { status: 404, statusText: 'Not Found' }));
      http.match('/api/v1/integrations').forEach((r) => r.flush(data));
      fixture.detectChanges();
      return fixture;
    });
  }

  it('montre l’état réel de WhatsApp et de ses modèles', async () => {
    const el = (await create(MANAGER, 'MANAGER', W)).nativeElement as HTMLElement;
    expect(text(el)).toContain('Connecté');
    expect(text(el)).toContain('Numéro •••• 2922 · 12 messages envoyés et 1 échec sur 7 jours · dernier message reçu il y a 2 h');
    expect(text(el)).toContain('Approuvé par Meta');
    expect(text(el)).toContain('En attente chez Meta');
    expect(text(el)).toContain('À créer');
  });

  it('propose à l’administrateur de connecter WhatsApp, sans afficher « Connecté »', async () => {
    const el = (await create({ ...MANAGER, whatsapp: { ...MANAGER.whatsapp!, state: 'NOT_CONFIGURED', phone: null } }, 'ADMIN', W)).nativeElement as HTMLElement;
    expect(text(el)).toContain('Non configuré');
    expect(text(el)).not.toContain('Connecté');
    const link = el.querySelector('a[href="/whatsapp"], a.in-link') as HTMLAnchorElement;
    expect(link.textContent!.trim()).toBe('Connecter WhatsApp Business');
  });

  it('prépare le brouillon d’un modèle manquant, puis propose de l’envoyer à Meta', async () => {
    const fixture = await create(MANAGER, 'ADMIN', W);
    const el = fixture.nativeElement as HTMLElement;
    const buttons = Array.from(el.querySelectorAll('.in-templates button')) as HTMLButtonElement[];
    expect(buttons.map((b) => b.getAttribute('aria-label'))).toEqual(['Préparer le brouillon : Rappel avant une échéance de signature']);
    buttons[0].click();
    const req = http.expectOne('/api/whatsapp/templates/prepare');
    expect(req.request.body).toEqual({ name: 'closing_condition_reminder' });
    req.flush([]);
    const [first, second, third] = MANAGER.whatsapp!.templates;
    http.expectOne('/api/v1/integrations').flush({
      ...MANAGER, whatsapp: { ...MANAGER.whatsapp!, templates: [first, second, { ...third, status: 'DRAFT', id: 9 }] },
    });
    fixture.detectChanges();
    expect(el.querySelector('.in-templates button')).toBeNull();
    expect(el.querySelector('.in-templates a')!.getAttribute('href')).toBe('/pro/workflow-admin/templates/9');
  });

  it('ne propose pas à un manager de préparer un modèle', async () => {
    const el = (await create(MANAGER, 'MANAGER', W)).nativeElement as HTMLElement;
    expect(el.querySelector('.in-templates button, .in-templates a')).toBeNull();
  });

  it('renvoie un manager vers l’administrateur pour les clés', async () => {
    const el = (await create(MANAGER, 'MANAGER', W)).nativeElement as HTMLElement;
    expect(el.querySelector('a.in-link')).toBeNull();
    expect(text(el)).toContain('L’administrateur de l’agence configure la connexion');
  });

  it('cache WhatsApp et les adresses des flux à un agent', async () => {
    const agent: Integrations = {
      whatsapp: null,
      mubawab: feed('MUBAWAB', { state: 'ACTIVE', canManage: false }),
      avito: feed('AVITO', { canManage: false }),
      calendar: feed('ICAL'),
    };
    const catalogue = (await create(agent, 'AGENT')).nativeElement as HTMLElement;
    expect(text(catalogue)).not.toContain('WhatsApp');
    TestBed.resetTestingModule();
    const portail = (await create(agent, 'AGENT', '/?integration=mubawab')).nativeElement as HTMLElement;
    expect(portail.querySelector('#in-url-mubawab')).toBeNull();
    expect(text(portail)).toContain('L’administrateur et les managers de l’agence gèrent cette diffusion.');
    TestBed.resetTestingModule();
    const agenda = (await create(agent, 'AGENT', '/?integration=ical')).nativeElement as HTMLElement;
    expect(text(agenda)).toContain('Créer mon adresse d’agenda');
    expect(text(agenda)).toContain('Non activé');
  });

  it('affiche l’adresse d’un flux actif et sa dernière lecture', async () => {
    const el = (await create(MANAGER, 'MANAGER', '/?integration=mubawab')).nativeElement as HTMLElement;
    const input = el.querySelector('#in-url-mubawab') as HTMLInputElement;
    expect(input.value).toBe('https://afroware.app/api/v1/portal/feeds/abc.xml');
    expect(input.readOnly).toBe(true);
    expect(text(el)).toContain('3 annonces publiées dans le flux · dernière lecture il y a 5 min');
    expect(text(el)).toContain('Actif');
  });

  it('crée une adresse d’un clic, mais demande confirmation pour la remplacer', async () => {
    const fixture = await create(MANAGER, 'MANAGER', '/?integration=avito');
    const cmp = fixture.componentInstance;
    cmp.renew('avito');
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/integrations/avito/feed')
      .flush({ ...MANAGER, avito: feed('AVITO', { state: 'WAITING', url: 'https://x/feeds/new.xml' }) });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('pas encore lue');

    cmp.confirming.set({ kind: 'avito', action: 'renew' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('L’adresse actuelle cessera de fonctionner');
    http.expectNone('/api/v1/integrations/avito/feed');
    cmp.confirm('avito');
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/integrations/avito/feed').flush(MANAGER);
    expect(cmp.confirming()).toBeNull();

    cmp.confirming.set({ kind: 'ical', action: 'disable' });
    cmp.confirm('ical');
    http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/integrations/ical/feed').flush(MANAGER);
    http.verify();
  });

  it('montre l’onglet « Agence » à un manager, pas à un agent', async () => {
    const manager = (await create()).nativeElement as HTMLElement;
    expect(text(manager)).toContain('Mes connexions');
    expect(text(manager)).toContain('Agence');
    TestBed.resetTestingModule();
    const agent = (await create(MANAGER, 'AGENT')).nativeElement as HTMLElement;
    expect(agent.querySelector('ds-tabs')).toBeNull();
  });

  it('ouvre l’onglet « Agence » depuis l’adresse', async () => {
    const el = (await create(MANAGER, 'ADMIN', '/?onglet=agence')).nativeElement as HTMLElement;
    expect(el.querySelector('app-integration-agency')).not.toBeNull();
    expect(el.querySelector('app-integration-apps')).toBeNull();
  });

  it('dit le résultat du retour de l’éditeur', async () => {
    const el = (await create(MANAGER, 'AGENT', '/?connexion=deja-relie')).nativeElement as HTMLElement;
    expect(text(el)).toContain('Ce compte est déjà relié par un autre membre de l’agence.');
  });

  it('range les intégrations en tuiles « Reliées » et « Disponibles »', async () => {
    const fixture = await create();
    const el = fixture.nativeElement as HTMLElement;
    const section = (id: string) => Array.from(el.querySelectorAll(`section[aria-labelledby="ic-${id}"] .ic-tile__name`)).map((n) => n.textContent!.trim());
    expect(section('reliees')).toEqual(['WhatsApp Business', 'Mubawab']);
    expect(section('disponibles')).toEqual(['Abonnement d’agenda (iCal)', 'Téléphonie (Twilio)', 'Avito Immobilier']);
    const tile = el.querySelector('a.ic-tile[aria-label^="Mubawab"]') as HTMLAnchorElement;
    expect(tile.getAttribute('href')).toBe('/?integration=mubawab');
    expect(text(tile)).toContain('3 annonces publiées');
  });

  it('ouvre la fiche d’une intégration avec sa bande « En bref »', async () => {
    const el = (await create(MANAGER, 'MANAGER', '/?integration=mubawab')).nativeElement as HTMLElement;
    expect(el.querySelector('ds-tabs')).toBeNull();
    expect(el.querySelector('h2')!.textContent!.trim()).toBe('Mubawab');
    const brief = el.querySelector('section[aria-label="En bref"]') as HTMLElement;
    const facts = [...brief.querySelectorAll(':scope > div')].map((d) => [...d.querySelectorAll('p')].map((x) => x.textContent!.trim()));
    expect(facts).toEqual([['Éditeur', 'Mubawab'], ['Pour qui', 'Toute l’agence'], ['État', 'Actif'], ['Activité', '3 annonces publiées']]);
    expect(el.querySelector('#in-url-avito')).toBeNull();
    expect(el.querySelector('a.in-back')!.getAttribute('href')).toBe('/');
  });

  it('ouvre au retour de l’éditeur la fiche de l’application concernée', async () => {
    const fixture = await create(MANAGER, 'AGENT', '/?connexion=incomplete&app=calendar-google');
    expect(fixture.componentInstance.focusKey()).toBe('calendar-google');
  });

  it('relit les états en revenant d’une fiche au catalogue', async () => {
    const fixture = await create(MANAGER, 'MANAGER', '/?integration=mubawab');
    http.expectNone('/api/v1/integrations/catalog');
    await TestBed.inject(Router).navigateByUrl('/');
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/catalog').flush([]);
    http.expectOne('/api/v1/integrations').flush({ ...MANAGER, mubawab: feed('MUBAWAB') });
    http.match('/api/v1/integrations/accounting/connection').forEach((r) => r.flush(null, { status: 404, statusText: 'Not Found' }));
    fixture.detectChanges();
    const tile = (fixture.nativeElement as HTMLElement).querySelector('a.ic-tile[aria-label^="Mubawab"]')!;
    expect(tile.getAttribute('aria-label')).toBe('Mubawab : Non diffusé');
  });

  it('dit qu’une fiche inconnue n’existe pas', async () => {
    const el = (await create(MANAGER, 'MANAGER', '/?integration=inconnue')).nativeElement as HTMLElement;
    expect(text(el)).toContain('Cette intégration n’existe pas ou ne vous est pas proposée.');
  });

  it('donne un libellé aux statuts de modèle et aux délais', () => {
    expect(templateBadge('REJECTED').label).toBe('Refusé par Meta');
    expect(templateBadge('DRAFT').label).toBe('Brouillon');
    const now = new Date('2026-12-03T12:00:00');
    expect(sinceLabel(null, now)).toBeNull();
    expect(sinceLabel('2026-12-03T11:59:40', now)).toBe('à l’instant');
    expect(sinceLabel('2026-12-01T12:00:00', now)).toBe('il y a 2\u00a0jours');
    expect(sinceLabel('2026-11-02T12:00:00', now)).toBe('le 2 novembre');
  });
});
