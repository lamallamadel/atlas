import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService, DsToastService } from '../../design-system';
import { AgentCard, AgentKey, AgentsView } from '../../services/agents-api.service';
import { AgentsIaComponent } from './agents-ia.component';

const NAMES: Record<AgentKey, string> = { PORTAL: 'Assistant du portail', FOLLOW_UP: 'Suivi des leads', VALUATION: 'Estimation du bien', SYNDICATION: 'Diffusion des annonces' };
const FIGURES: Record<AgentKey, string[]> = {
  PORTAL: ['CONVERSATIONS', 'HANDOFFS', 'HANDOFF_VISITS'],
  FOLLOW_UP: ['PLANS_PROPOSED', 'PLANS_VALIDATED', 'PLANS_STOPPED_BY_REPLY'],
  VALUATION: ['VALUATIONS', 'VALUATIONS_WITHOUT_FIGURE', 'VALUATION_PDFS'],
  SYNDICATION: ['LISTINGS_CHECKED', 'ALERTS_OPEN', 'ALERTS_FIXED'],
};
const card = (key: AgentKey, p: Partial<AgentCard> = {}): AgentCard => ({
  key, name: NAMES[key], state: 'OFF', enabled: false, ai: false, blockers: [], planRequired: null,
  figures: FIGURES[key].map((code) => ({ code, value: null })), todo: null, changedAt: null, changedByName: null, preview: key === 'PORTAL',
  settings: key === 'PORTAL' ? { dailyCap: 200 } : {}, ...p,
});
const view = (p: Partial<AgentsView> = {}): AgentsView => ({
  editable: true, support: false, suspended: false, readOnly: false, aiQuotaReached: false, atlasIa: true,
  consumption: { period: '2026-12', plan: null, seats: 3, aiRequests: { used: 1240, limit: 1500 }, messages: { used: 31, limit: 300 }, messagesCounted: true },
  agents: [card('PORTAL'), card('FOLLOW_UP', { blockers: ['WHATSAPP_NOT_LINKED'] }), card('VALUATION'), card('SYNDICATION')],
  ...p,
});

describe('AgentsIaComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<AgentsIaComponent>;
  const dialog = { open: vi.fn() };
  const toasts = { success: vi.fn(), error: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const cards = () => [...el().querySelectorAll<HTMLElement>('article.ag-card')];
  const cardText = (i: number) => cards()[i].textContent!.replace(/\s+/g, ' ');
  const switches = () => [...el().querySelectorAll<HTMLInputElement>('ds-switch input')];
  const load = () => http.expectOne({ method: 'GET', url: '/api/v1/agents' });

  function open(v: AgentsView | null = view()) {
    vi.clearAllMocks();
    dialog.open.mockReturnValue({ closed: of(true) });
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toasts },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(AgentsIaComponent);
    f.detectChanges();
    if (v) { load().flush(v); f.detectChanges(); }
  }
  function flip(i: number) {
    const input = switches()[i];
    input.checked = !input.checked;
    input.dispatchEvent(new Event('change'));
    f.detectChanges();
  }
  afterEach(() => http.verify());

  it('montre quatre agents IA éteints, la consommation du mois et Atlas IA à une agence sans réglage (CA-AGT-001)', () => {
    open();
    expect([...el().querySelectorAll('article.ag-card h2')].map((h) => h.textContent!.trim())).toEqual(Object.values(NAMES));
    expect(cards().map((c) => c.querySelector('ds-badge')!.textContent!.trim())).toEqual(['Éteint', 'Éteint', 'Éteint', 'Éteint']);
    expect(switches().map((s) => s.checked)).toEqual([false, false, false, false]);
    expect(switches()[0].getAttribute('aria-label')).toBe('Allumer Assistant du portail');
    expect(text()).toContain('Consommation de décembre');
    expect(text()).toContain('Essai · 3 utilisateurs');
    expect(text()).toContain('Requêtes d’IA1 240 sur 1 500');
    expect(text()).toContain('Messages envoyés31 sur 300');
    expect(cardText(0)).toContain('Ne donne jamais l’adresse exacte');
    expect(cardText(1)).toContain('Cet agent IA attend : WhatsApp relié à l’agence.');
    expect(cards()[1].querySelector('a[href="/pro/parametres/integrations/whatsapp"]')!.textContent).toBe('Relier WhatsApp');
    expect(el().querySelector('a[href="/pro/parametres/agence"]')!.textContent).toBe('Ouvrir les réglages d’Atlas IA');
  });

  it('mène à la page de chaque agent IA, et à l’essai de ceux qui en ont un', () => {
    open();
    const links = (i: number) => [...cards()[i].querySelectorAll<HTMLAnchorElement>('.ag-actions a')].map((a) => [a.textContent!.trim(), a.getAttribute('href')]);
    expect(links(0)).toEqual([['Essayer', '/pro/agents-ia/portal?onglet=essai'], ['Régler', '/pro/agents-ia/portal']]);
    // Le suivi des leads n'a pas encore d'essai : il arrive avec son lot.
    expect(links(1)).toEqual([['Régler', '/pro/agents-ia/follow_up']]);
    expect(cards()[0].querySelector('.ag-actions a')!.getAttribute('aria-label')).toBe('Essayer Assistant du portail');
  });

  it('laisse le manager essayer et lire les réglages ; l’accès support ne lance pas l’essai', () => {
    open(view({ editable: false }));
    const labels = () => [...cards()[0].querySelectorAll('.ag-actions a')].map((a) => a.textContent!.trim());
    expect(labels()).toEqual(['Essayer', 'Voir les réglages']);
    expect(text()).toContain('vous pouvez lancer l’essai d’un agent IA');
    TestBed.resetTestingModule();
    open(view({ editable: false, support: true }));
    expect(labels()).toEqual(['Voir les réglages']);
  });

  it('ne montre ni zéro ni « Rien à traiter » tant que le serveur ne compte pas', () => {
    open();
    expect([...cards()[0].querySelectorAll('dd')].map((d) => d.textContent)).toEqual(['—', '—', '—']);
    expect(cardText(0)).toContain('Pas encore de chiffres pour cet agent IA.');
    expect(text()).not.toContain('Rien à traiter');
    expect(text()).not.toContain('Dernier changement');
  });

  it('montre les chiffres, ce qui attend et le dernier changement quand le serveur les rend', () => {
    open(view({
      agents: [card('FOLLOW_UP', {
        state: 'ON', enabled: true, ai: true, todo: 3, changedAt: '2026-12-30T10:15:00', changedByName: 'Yasmine Alaoui',
        figures: [{ code: 'PLANS_PROPOSED', value: 12 }, { code: 'PLANS_VALIDATED', value: 9 }, { code: 'PLANS_STOPPED_BY_REPLY', value: 0 }],
      }), card('SYNDICATION', { state: 'ON_NO_AI', enabled: true, todo: 0 })],
    }));
    expect([...cards()[0].querySelectorAll('dd')].map((d) => d.textContent)).toEqual(['12', '9', '0']);
    expect(cardText(0)).toContain('Plans proposés');
    expect(cardText(0)).toContain('3 À traiter : plans de suivi à valider');
    expect(cardText(0)).toContain('Dernier changement : Yasmine Alaoui, 30 décembre 2026');
    expect(cardText(0)).not.toContain('Pas encore de chiffres');
    expect(cardText(1)).toContain('Rien à traiter');
  });

  it('mène aux alertes de diffusion quand il en reste à traiter, et à rien quand il n’en reste pas (EX-AGT-105)', () => {
    open(view({
      agents: [card('FOLLOW_UP', { state: 'ON', enabled: true, ai: true, todo: 3 }), card('SYNDICATION', {
        state: 'ON_NO_AI', enabled: true, todo: 2,
        figures: [{ code: 'LISTINGS_CHECKED', value: 14 }, { code: 'ALERTS_OPEN', value: 2 }, { code: 'ALERTS_FIXED', value: 5 }],
      })],
    }));
    expect([...cards()[1].querySelectorAll('dt')].map((d) => d.textContent)).toEqual(['Annonces contrôlées', 'Alertes ouvertes', 'Alertes corrigées']);
    expect([...cards()[1].querySelectorAll('dd')].map((d) => d.textContent)).toEqual(['14', '2', '5']);
    expect(cardText(1)).toContain('2 À traiter : alertes de diffusion');
    const link = [...cards()[1].querySelectorAll('a')].find((a) => a.textContent!.trim() === 'Voir les alertes')!;
    expect(link.getAttribute('href')).toBe('/pro/annonces?onglet=alertes');
    expect(link.getAttribute('aria-label')).toBe('Voir les alertes : Diffusion des annonces');
    // Le suivi des leads mène à « Relances et visites », où ses plans attendent (lot 5.1).
    const plans = [...cards()[0].querySelectorAll('a')].find((a) => a.textContent!.trim() === 'Voir les plans')!;
    expect(plans.getAttribute('href')).toBe('/pro/relances');
    expect(plans.getAttribute('aria-label')).toBe('Voir les plans : Suivi des leads');
    expect([...cards()[0].querySelectorAll('a')].map((a) => a.textContent!.trim())).not.toContain('Voir les alertes');
  });

  it('ne propose pas « Voir les alertes » quand rien n’attend', () => {
    open(view({ agents: [card('SYNDICATION', { state: 'ON_NO_AI', enabled: true, todo: 0 })] }));
    expect(cardText(0)).toContain('Rien à traiter');
    expect(cardText(0)).not.toContain('Voir les alertes');
  });

  it('allume sans demander, dit « en attente » quand un prérequis manque, et relit l’écran (CA-AGT-002)', () => {
    open();
    flip(1);
    expect(dialog.open).not.toHaveBeenCalled();
    const put = http.expectOne({ method: 'PUT', url: '/api/v1/agents/follow_up' });
    expect(put.request.body).toEqual({ enabled: true });
    put.flush(card('FOLLOW_UP', { state: 'WAITING', enabled: true, blockers: ['WHATSAPP_NOT_LINKED'] }));
    expect(toasts.success).toHaveBeenCalledWith('Suivi des leads est en attente : il démarrera dès que ses prérequis seront levés.');
    load().flush(view({ agents: [card('PORTAL'), card('FOLLOW_UP', { state: 'WAITING', enabled: true, blockers: ['WHATSAPP_NOT_LINKED'] })] }));
    f.detectChanges();
    expect(cards()[1].querySelector('ds-badge')!.textContent!.trim()).toBe('En attente');
    expect(switches()[1].checked).toBe(true);
  });

  it('demande confirmation avant d’éteindre, et ne change rien si l’on renonce', () => {
    open(view({ agents: [card('PORTAL', { state: 'ON_NO_AI', enabled: true })] }));
    expect(cards()[0].querySelector('ds-badge')!.textContent!.trim()).toBe('Allumé sans IA');
    dialog.open.mockReturnValue({ closed: of(false) });
    flip(0);
    const data = dialog.open.mock.calls[0][1].data;
    expect(data.title.replace(/\u00a0/g, ' ')).toBe('Éteindre l’agent IA « Assistant du portail » ?');
    expect(data.message).toContain('rien n’est supprimé');
    expect(data.confirmLabel).toBe('Éteindre');
    f.detectChanges();
    expect(switches()[0].checked).toBe(true);

    dialog.open.mockReturnValue({ closed: of(true) });
    flip(0);
    http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' }).flush(card('PORTAL'));
    expect(toasts.success).toHaveBeenCalledWith('Assistant du portail est éteint. Ses envois à venir sont arrêtés.');
    load().flush(view({ agents: [card('PORTAL')] }));
  });

  it('remet l’interrupteur et dit le refus quand le serveur refuse', () => {
    open();
    flip(0);
    http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' }).flush({ detail: 'AGENT_BLOCKED: PLAN' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges();
    expect(toasts.error).toHaveBeenCalledWith('Cet agent IA est bloqué : il ne peut pas être allumé pour le moment.');
    expect(switches()[0].checked).toBe(false);
  });

  it('fige l’interrupteur d’un agent IA hors du forfait et nomme le forfait attendu', () => {
    open(view({ consumption: { ...view().consumption, plan: 'Essentiel' }, agents: [card('FOLLOW_UP', { state: 'BLOCKED', blockers: ['PLAN'], planRequired: 'Agence' })] }));
    expect(switches()[0].disabled).toBe(true);
    expect(cards()[0].querySelector('ds-badge')!.textContent!.trim()).toBe('Bloqué');
    expect(cardText(0)).toContain('Cet agent IA attend : forfait Agence.');
    expect(cards()[0].querySelector('a[href="/pro/parametres/abonnement"]')!.textContent).toBe('Voir les forfaits');
    expect(text()).toContain('Forfait Essentiel · 3 utilisateurs');
  });

  it('laisse le manager lire, sans interrupteur ni lien vers un réglage à lever (CA-AGT-003)', () => {
    open(view({ editable: false }));
    expect(switches()).toEqual([]);
    expect(text()).toContain('Seul l’administrateur allume, éteint et règle un agent IA.');
    expect(cardText(1)).toContain('Cet agent IA attend : WhatsApp relié à l’agence.');
    // Restent les liens de lecture : l'essai de l'assistant du portail et les réglages de chaque agent IA.
    expect([...el().querySelectorAll('a.ag-link')].map((a) => a.textContent!.trim())).toEqual(['Essayer', 'Voir les réglages', 'Voir les réglages', 'Voir les réglages', 'Voir les réglages']);
  });

  it('dit à l’accès support qu’il lit sans rien changer (CA-AGT-055)', () => {
    open(view({ editable: false, support: true, suspended: true, agents: [card('PORTAL', { state: 'BLOCKED', enabled: true, blockers: ['SUSPENDED'] })] }));
    expect(switches()).toEqual([]);
    expect(text()).toContain('Accès support : vous lisez cet écran sans rien pouvoir y changer.');
    expect(text()).toContain('Votre agence est suspendue : aucun agent IA n’envoie de message.');
    expect(cardText(0)).toContain('Cet agent IA attend : agence rétablie.');
  });

  it('annonce la lecture seule et le quota d’IA atteint', () => {
    open(view({ readOnly: true, agents: [card('PORTAL', { state: 'BLOCKED', enabled: true, blockers: ['READ_ONLY'] })] }));
    expect(text()).toContain('Votre abonnement est en lecture seule : les agents IA sont à l’arrêt.');
    expect(switches()[0].disabled).toBe(true);

    TestBed.resetTestingModule();
    open(view({ aiQuotaReached: true, agents: [card('PORTAL', { state: 'ON_NO_AI', enabled: true, ai: true, blockers: ['AI_QUOTA'] })] }));
    expect(text()).toContain('Quota d’IA du mois atteint.');
    expect(cardText(0)).toContain('Quota d’IA du mois atteint : cet agent IA continue sans IA.');
  });

  it('dit que l’IA attend l’annexe quand l’agent IA marche sans elle', () => {
    open(view({ agents: [card('VALUATION', { state: 'ON_NO_AI', enabled: true, ai: true, blockers: ['AI_ANNEX'] })] }));
    expect(cardText(0)).toContain('L’IA de cet agent attend : annexe IA acceptée par l’administrateur. En attendant, il marche sans IA.');
    expect(cards()[0].querySelector('a[href="/pro/parametres/agence"]')!.textContent).toBe('Lire l’annexe IA');
  });

  it('dit qu’une agence en essai estime sans IA, avec le lien vers les forfaits pour l’administrateur seulement', () => {
    open(view({ agents: [card('VALUATION', { state: 'ON_NO_AI', enabled: true, ai: true, blockers: ['AI_TRIAL'] })] }));
    expect(cardText(0)).toContain('Allumé sans IA');
    expect(cardText(0)).toContain('Pendant l’essai, cet agent IA marche sans IA : l’argumentaire est le texte d’Atlas.');
    expect(cardText(0)).not.toContain('Cet agent IA attend');
    expect(cards()[0].querySelector('a[href="/pro/parametres/abonnement"]')!.textContent).toBe('Voir les forfaits');
    expect(switches()[0].disabled).toBe(false);

    TestBed.resetTestingModule();
    open(view({ editable: false, agents: [card('VALUATION', { state: 'ON_NO_AI', enabled: true, ai: true, blockers: ['AI_TRIAL'] })] }));
    expect(cardText(0)).toContain('Pendant l’essai, cet agent IA marche sans IA');
    expect(cards()[0].querySelector('a[href="/pro/parametres/abonnement"]')).toBeNull();
  });

  it('dit l’échec du chargement et recommence', () => {
    open(null);
    expect(el().querySelector('[aria-busy="true"]')).not.toBeNull();
    load().flush('', { status: 500, statusText: 'Erreur' });
    f.detectChanges();
    expect(text()).toContain('Impossible de charger les agents IA');
    [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === 'Réessayer')!.click();
    load().flush(view());
    f.detectChanges();
    expect(cards().length).toBe(4);
  });

  it('dit que le module n’est pas ouvert quand le serveur répond 403 (CA-AGT-057)', () => {
    open(null);
    load().flush({ detail: 'FEATURE_DISABLED: module' }, { status: 403, statusText: 'Forbidden' });
    f.detectChanges();
    expect(text()).toContain('Les agents IA ne sont pas ouverts pour votre agence');
    expect(cards().length).toBe(0);
  });
});
