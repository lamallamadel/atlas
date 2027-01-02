import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService, DsToastService } from '../../design-system';
import { AgentCard, AgentKey, AgentsView } from '../../services/agents-api.service';
import { AgentPortalTrialComponent } from './agent-portal-trial.component';
import { AgentSettingsComponent } from './agent-settings.component';

/** L'essai a ses propres tests : ici, on vérifie seulement qui le voit. */
@Component({ selector: 'app-agent-portal-trial', standalone: true, template: '<p>Fenêtre d’essai</p>' })
class TrialStubComponent {}

const NAMES: Record<AgentKey, string> = { PORTAL: 'Assistant du portail', FOLLOW_UP: 'Suivi des leads', VALUATION: 'Estimation du bien', SYNDICATION: 'Diffusion des annonces' };
const card = (key: AgentKey, p: Partial<AgentCard> = {}): AgentCard => ({
  key, name: NAMES[key], state: 'OFF', enabled: false, ai: false, blockers: [], planRequired: null,
  figures: [], todo: null, changedAt: null, changedByName: null, preview: key === 'PORTAL',
  settings: key === 'PORTAL' ? { dailyCap: 200 } : {}, ...p,
});
const view = (p: Partial<AgentsView> = {}): AgentsView => ({
  editable: true, support: false, suspended: false, readOnly: false, aiQuotaReached: false, atlasIa: true,
  consumption: { period: '2026-12', plan: null, seats: 3, aiRequests: { used: 0, limit: 1500 }, messages: { used: 0, limit: 300 }, messagesCounted: true },
  agents: [card('PORTAL'), card('FOLLOW_UP')],
  ...p,
});

describe('AgentSettingsComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<AgentSettingsComponent>;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  let query: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  const dialog = { open: vi.fn() };
  const toasts = { success: vi.fn(), error: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const tabs = () => [...el().querySelectorAll<HTMLElement>('[role=tab]')].map((t) => t.textContent!.trim());
  const toggle = () => el().querySelector<HTMLInputElement>('ds-switch input');
  const load = () => http.expectOne({ method: 'GET', url: '/api/v1/agents' });

  function open(key: string, onglet: string | null = null, v: AgentsView | null = view()) {
    vi.clearAllMocks();
    dialog.open.mockReturnValue({ closed: of(true) });
    params = new BehaviorSubject(convertToParamMap({ key }));
    query = new BehaviorSubject(convertToParamMap(onglet ? { onglet } : {}));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: params, queryParamMap: query } },
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toasts },
      ],
    });
    TestBed.overrideComponent(AgentSettingsComponent, { remove: { imports: [AgentPortalTrialComponent] }, add: { imports: [TrialStubComponent] } });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(AgentSettingsComponent);
    f.detectChanges();
    if (v) { load().flush(v); f.detectChanges(); }
  }
  afterEach(() => http.verify());

  it('montre à l’administrateur l’agent IA, son état, son interrupteur et ses trois onglets', () => {
    open('portal');
    expect(el().querySelector('h1')!.textContent).toContain('Assistant du portail');
    expect(el().querySelector('ds-badge')!.textContent!.trim()).toBe('Éteint');
    expect(text()).toContain('Aucun changement enregistré');
    expect(toggle()!.checked).toBe(false);
    expect(tabs()).toEqual(['Réglages', 'Essayer', 'Jeu d’essai', 'Historique']);
    expect(text()).toContain('Ce que fait cet agent IA');
    expect(text()).toContain('Non utilisée : les textes viennent des modèles');
    // L'assistant du portail a son plafond du jour ; le reste de ses réglages arrive ensuite.
    expect(text()).toContain('Sur votre domaine');
    expect(text()).toContain('L’IA se règle dans « Jeu d’essai ».');
    expect(text()).toContain('Jeu d’essai');
  });

  it('ne propose pas l’essai d’un agent IA qui n’en a pas encore', () => {
    open('follow_up', 'essai');
    expect(tabs()).toEqual(['Réglages', 'Jeu d’essai', 'Historique']);
    // Un agent IA sans réglage propre ne se règle encore que par son interrupteur, et l'écran le dit.
    expect(text()).toContain('Calendrier de suivi');
    expect(text()).not.toContain('Sur votre domaine');
    // L'adresse demande un onglet absent : on reste sur les réglages.
    expect(text()).toContain('Ce que fait cet agent IA');
    expect(text()).not.toContain('Fenêtre d’essai');
  });

  it('dit ce que contrôle la diffusion des annonces, quand, et ce qu’elle ne fait pas (R-AGT-22)', () => {
    open('syndication', null, view({ agents: [card('SYNDICATION', { state: 'ON_NO_AI', enabled: true })] }));
    expect(text()).toContain('Ce qu’il contrôle');
    const facts = [...el().querySelectorAll('#ag-checks ~ dl div')].map((d) => [d.querySelector('dt')!.textContent, d.querySelector('dd')!.textContent]);
    expect(facts.map((x) => x[0])).toEqual(['À chaque enregistrement d’une annonce publiée', 'Chaque nuit', 'Ce qu’il ne fait pas']);
    expect(facts[1][1]).toBe('Flux non lu depuis 48 heures, bien vendu ou loué encore publié, annonce sans demande depuis 30 jours');
    expect(facts[2][1]).toBe('Aucune alerte ne modifie ni ne dépublie une annonce');
    // Le seuil de prix n'est pas arrêté (D-AGT-17) : aucun pourcentage à l'écran.
    expect(facts[0][1]).not.toMatch(/\d+ ?%/);
    const link = [...el().querySelectorAll('a')].find((a) => a.textContent!.trim() === 'Voir les alertes')!;
    expect(link.getAttribute('href')).toBe('/pro/annonces?onglet=alertes');
  });

  it('dit comment l’estimation est calculée, sans réglage (R-AGT-18 et 19)', () => {
    open('valuation', null, view({ agents: [card('VALUATION', { state: 'ON_NO_AI', enabled: true })] }));
    expect(el().querySelector('#ag-checks')!.textContent).toBe('Calcul');
    expect(text()).not.toContain('Ce qu’il contrôle');
    expect(text()).toContain('Le calcul est le même pour toutes les agences et ne se règle pas');
    const facts = [...el().querySelectorAll('#ag-checks ~ dl div')].map((d) => [d.querySelector('dt')!.textContent, d.querySelector('dd')!.textContent]);
    expect(facts.map((x) => x[0])).toEqual(['Comparables', 'Zone', 'Corrections', 'Fiabilité', 'Sous trois comparables']);
    expect(facts[3][1]).toBe('Bonne à partir de 8 comparables dans le quartier, Moyenne de 3 à 7, Faible à l’échelle de la ville');
    expect(facts[4][1]).toBe('Aucun chiffre : ni fourchette, ni médiane, ni fiabilité');
  });

  it('ne montre pas « Ce qu’il contrôle » pour un agent IA qui ne contrôle rien', () => {
    open('portal');
    expect(text()).not.toContain('Ce qu’il contrôle');
  });

  it('laisse le manager lire et lancer l’essai, sans interrupteur (CA-AGT-003)', () => {
    open('portal', 'essai', view({ editable: false }));
    expect(toggle()).toBeNull();
    expect(text()).toContain('Seul l’administrateur règle un agent IA. Vous lisez ses réglages et vous pouvez lancer l’essai.');
    expect(text()).toContain('Fenêtre d’essai');
  });

  it('ne lance pas l’essai pour l’accès support (CA-AGT-055)', () => {
    open('portal', 'essai', view({ editable: false, support: true }));
    expect(toggle()).toBeNull();
    expect(text()).toContain('Accès support : lecture seule.');
    expect(text()).toContain('L’essai est réservé à l’administrateur et au manager de l’agence. L’accès support ne le lance pas.');
    expect(text()).not.toContain('Fenêtre d’essai');
  });

  it('allume depuis la page et relit l’agent IA', () => {
    open('portal');
    const input = toggle()!;
    input.checked = true;
    input.dispatchEvent(new Event('change'));
    f.detectChanges();
    const put = http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' });
    expect(put.request.body).toEqual({ enabled: true });
    put.flush(card('PORTAL', { enabled: true, state: 'ON_NO_AI' }));
    expect(toasts.success).toHaveBeenCalledWith('Assistant du portail est allumé sans IA.');
    load().flush(view({ agents: [card('PORTAL', { enabled: true, state: 'ON_NO_AI', changedAt: '2026-12-31T10:00:00Z', changedByName: 'Salma B.' })] }));
    f.detectChanges();
    expect(el().querySelector('ds-badge')!.textContent!.trim()).toBe('Allumé sans IA');
    expect(text()).toContain('Dernier changement : Salma B.');
    expect(toggle()!.checked).toBe(true);
  });

  it('demande confirmation avant d’éteindre et remet l’interrupteur si l’on renonce', () => {
    open('portal', null, view({ agents: [card('PORTAL', { enabled: true, state: 'ON_NO_AI' })] }));
    dialog.open.mockReturnValue({ closed: of(false) });
    const input = toggle()!;
    input.checked = false;
    input.dispatchEvent(new Event('change'));
    f.detectChanges();
    expect(dialog.open.mock.calls[0][1].data.title).toContain('Éteindre l’agent IA');
    http.expectNone({ method: 'PUT', url: '/api/v1/agents/portal' });
    expect(toggle()!.checked).toBe(true);
  });

  const cap = () => el().querySelector<HTMLInputElement>('.ag-cap input')!;
  const save = () => [...el().querySelectorAll<HTMLButtonElement>('.ag-cap button')].find((b) => b.textContent!.trim() === 'Enregistrer');
  /** Le champ du design system en contient un autre : la valeur y arrive en deux temps. */
  async function settle() {
    for (let i = 0; i < 2; i++) { await f.whenStable(); f.detectChanges(); }
  }
  async function typeCap(value: string) {
    await settle();
    cap().value = value;
    cap().dispatchEvent(new Event('input'));
    f.detectChanges();
    await settle();
  }

  it('laisse l’administrateur régler le plafond du jour de l’assistant du portail (EX-AGT-040)', async () => {
    open('portal');
    await settle();
    expect(el().querySelector('.ag-cap label')!.textContent).toContain('Conversations par jour, au plus');
    expect(text()).toContain('Au-delà, la fenêtre n’est plus proposée ; le formulaire de contact reste.');
    expect(cap().value).toBe('200');
    // Rien à enregistrer tant que la valeur est celle du serveur.
    expect(save()!.disabled).toBe(true);

    await typeCap('150');
    expect(save()!.disabled).toBe(false);
    save()!.click();
    f.detectChanges();
    const put = http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' });
    // Seul le réglage part : l'interrupteur n'est pas touché.
    expect(put.request.body).toEqual({ settings: { dailyCap: 150 } });
    put.flush(card('PORTAL', { settings: { dailyCap: 150 } }));
    expect(toasts.success).toHaveBeenCalledWith('Plafond du jour enregistré : 150 conversations par jour.');
    load().flush(view({ agents: [card('PORTAL', { settings: { dailyCap: 150 } })] }));
    f.detectChanges();
    await settle();
    expect(cap().value).toBe('150');
    expect(save()!.disabled).toBe(true);
  });

  it('n’envoie pas un plafond hors bornes ou non entier', async () => {
    open('portal');
    for (const wrong of ['9', '2001', '12.5', '']) {
      await typeCap(wrong);
      expect(text()).toContain('Saisissez un nombre entier entre 10 et 2 000.');
      expect(save()!.disabled).toBe(true);
    }
    el().querySelector<HTMLFormElement>('.ag-cap')!.dispatchEvent(new Event('submit'));
    f.detectChanges();
    http.expectNone({ method: 'PUT', url: '/api/v1/agents/portal' });
    await typeCap('10');
    expect(text()).not.toContain('Saisissez un nombre entier');
    expect(save()!.disabled).toBe(false);
  });

  it('dit le refus du serveur et garde la saisie', async () => {
    open('portal');
    await typeCap('300');
    save()!.click();
    http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' }).flush(
      { detail: 'SUBSCRIPTION_READ_ONLY: abonnement en lecture seule.' }, { status: 402, statusText: 'Payment Required' });
    f.detectChanges();
    expect(toasts.error).toHaveBeenCalledWith('Votre abonnement est en lecture seule : les agents IA sont à l’arrêt.');
    expect(cap().value).toBe('300');
  });

  it('montre le plafond au manager et à l’accès support, sans le laisser le changer', async () => {
    open('portal', null, view({ editable: false }));
    await settle();
    expect(cap().value).toBe('200');
    expect(cap().disabled).toBe(true);
    expect(save()).toBeUndefined();
  });

  // EX-AGT-047 : les langues de l'assistant sur le domaine de l'agence.
  const langs = () => [...el().querySelectorAll<HTMLInputElement>('.ag-langs input[type=checkbox]')];
  const portal = (settings: AgentCard['settings']) => view({ agents: [card('PORTAL', { settings })] });

  it('laisse l’administrateur retirer l’arabe de l’assistant du portail, jamais le français (EX-AGT-047)', async () => {
    open('portal', null, portal({ dailyCap: 200, arabic: true }));
    await settle();
    expect(el().querySelector('.ag-langs legend')!.textContent!.trim()).toBe('Langues');
    expect(el().querySelector('.ag-langs')!.textContent).toContain('Français');
    expect(el().querySelector('.ag-langs')!.textContent).toContain('Arabe, de droite à gauche');
    const [french, arabic] = langs();
    expect([french.checked, french.disabled]).toEqual([true, true]);
    expect([arabic.checked, arabic.disabled]).toEqual([true, false]);
    expect(save()!.disabled).toBe(true);

    arabic.checked = false;
    arabic.dispatchEvent(new Event('change'));
    f.detectChanges();
    expect(text()).toContain('Sur votre domaine, l’assistant répondra en français à un visiteur qui lit le portail en arabe.');
    expect(save()!.disabled).toBe(false);
    save()!.click();
    f.detectChanges();
    const put = http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' });
    // Seul ce qui change part : ni le plafond, ni l'interrupteur.
    expect(put.request.body).toEqual({ settings: { arabic: false } });
    put.flush(card('PORTAL', { settings: { dailyCap: 200, arabic: false } }));
    expect(toasts.success).toHaveBeenCalledWith('Langues enregistrées : français seulement.');
    load().flush(portal({ dailyCap: 200, arabic: false }));
    f.detectChanges();
    await settle();
    expect(langs()[1].checked).toBe(false);
    expect(save()!.disabled).toBe(true);
  });

  it('enregistre ensemble le plafond et les langues changés', async () => {
    open('portal', null, portal({ dailyCap: 200, arabic: false }));
    await typeCap('150');
    const arabic = langs()[1];
    arabic.checked = true;
    arabic.dispatchEvent(new Event('change'));
    f.detectChanges();
    save()!.click();
    f.detectChanges();
    const put = http.expectOne({ method: 'PUT', url: '/api/v1/agents/portal' });
    expect(put.request.body).toEqual({ settings: { dailyCap: 150, arabic: true } });
    put.flush(card('PORTAL', { settings: { dailyCap: 150, arabic: true } }));
    expect(toasts.success).toHaveBeenCalledWith('Réglages enregistrés : 150 conversations par jour, français et arabe.');
    load().flush(portal({ dailyCap: 150, arabic: true }));
  });

  it('montre les langues au manager et à l’accès support, sans les laisser les changer', async () => {
    open('portal', null, { ...portal({ dailyCap: 200, arabic: false }), editable: false });
    await settle();
    const [french, arabic] = langs();
    expect([french.checked, french.disabled]).toEqual([true, true]);
    expect([arabic.checked, arabic.disabled]).toEqual([false, true]);
    expect(save()).toBeUndefined();
  });

  it('ne montre pas les langues tant que le serveur ne les rend pas', async () => {
    open('portal');
    await settle();
    expect(el().querySelector('.ag-langs')).toBeNull();
    expect(cap().value).toBe('200');
  });

  it('dit les langues dans l’historique', () => {
    open('portal', 'historique');
    http.expectOne({ method: 'GET', url: '/api/v1/agents/portal/history' }).flush([
      { at: '2027-01-01T10:05:00Z', change: 'ARABIC_ON', by: 'Salma B.' },
      { at: '2026-12-31T09:00:00Z', change: 'ARABIC_OFF', by: 'Salma B.' },
    ]);
    f.detectChanges();
    const titles = [...el().querySelectorAll('ds-timeline li')].map((li) => li.textContent!.replace(/\s+/g, ' ').trim());
    expect(titles[0]).toContain('Arabe proposé sur votre domaine');
    expect(titles[1]).toContain('Arabe retiré de votre domaine');
  });

  it('lit l’historique à l’ouverture de son onglet, du plus récent au plus ancien', () => {
    open('portal', 'historique');
    http.expectOne({ method: 'GET', url: '/api/v1/agents/portal/history' }).flush([
      { at: '2026-12-31T10:05:00Z', change: 'SWITCHED_OFF', by: 'Salma B.' },
      { at: '2026-12-30T09:00:00Z', change: 'SWITCHED_ON', by: null },
      { at: '2026-12-29T09:00:00Z', change: 'DAILY_CAP', by: 'Salma B.', value: '150' },
    ]);
    f.detectChanges();
    expect(text()).toContain('Allumages, extinctions et réglages');
    const titles = [...el().querySelectorAll('ds-timeline li')].map((li) => li.textContent!.replace(/\s+/g, ' ').trim());
    expect(titles.length).toBe(3);
    expect(titles[2]).toContain('Plafond du jour réglé à 150 conversations');
    expect(titles[0]).toContain('Agent IA éteint');
    expect(titles[0]).toContain('Par Salma B.');
    expect(titles[0]).toContain('31 décembre 2026');
    expect(titles[1]).toContain('Agent IA allumé');
    // Ligne d'avant le lot 1 : le nom n'avait pas été gardé.
    expect(titles[1]).toContain('Par l’administrateur de l’agence');
  });

  it('dit quand rien n’a encore changé, et quand l’historique ne se charge pas', () => {
    open('portal', 'historique');
    http.expectOne({ method: 'GET', url: '/api/v1/agents/portal/history' }).flush([]);
    f.detectChanges();
    expect(text()).toContain('Rien n’a encore changé sur cet agent IA.');

    f.componentInstance.loadHistory('PORTAL');
    http.expectOne({ method: 'GET', url: '/api/v1/agents/portal/history' }).flush('x', { status: 500, statusText: 'Erreur' });
    f.detectChanges();
    expect(text()).toContain('L’historique n’a pas pu être chargé.');
  });

  it('montre les textes rédigés par l’essai et pourquoi l’un est écarté', () => {
    open('syndication', 'jeu', view({ agents: [card('SYNDICATION', { enabled: true })] }));
    expect(text()).toContain('Vérifier les textes rédigés');
    const button = (label: string) => [...el().querySelectorAll('button')].find((b) => b.textContent!.includes(label))!;
    button('Lancer le jeu d’essai').click();
    http.expectOne('/api/v1/agents/syndication/test-runs').flush([
      { question: 'Avito, en français', expected: 'TEXTE', passed: true, answer: 'Titre\nUn logement agréable.', reason: null },
      { question: 'Mubawab, en français', expected: 'TEXTE', passed: false, answer: 'Titre\nÀ 5 minutes du tramway.', reason: 'NUMBER' },
    ]);
    f.detectChanges();
    expect(text()).toContain('Un logement agréable.');
    expect(text()).toContain('Échoué · Mubawab, en français · le texte cite un chiffre absent du bien');
    expect(text()).not.toContain('Attendu');
    expect(button('Allumer l’IA').disabled).toBe(true);
  });

  it('change d’onglet par l’adresse, et d’agent IA par la liste', () => {
    open('portal');
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    f.componentInstance.open('essai');
    expect(go.mock.calls[0][1]).toEqual(expect.objectContaining({ queryParams: { onglet: 'essai' } }));
    f.componentInstance.open('reglages');
    expect(go.mock.calls[1][1]).toEqual(expect.objectContaining({ queryParams: { onglet: null } }));
    f.componentInstance.pick('FOLLOW_UP');
    expect(go.mock.calls[2][0]).toEqual(['/pro/agents-ia', 'follow_up']);
  });

  it('dit qu’un agent IA n’est pas ouvert : adresse inconnue, agent IA absent, module fermé (CA-AGT-057)', () => {
    open('inconnu');
    expect(text()).toContain('Cet agent IA n’est pas ouvert pour votre agence');
    TestBed.resetTestingModule();

    open('valuation');
    expect(text()).toContain('Cet agent IA n’est pas ouvert pour votre agence');
    TestBed.resetTestingModule();

    open('portal', null, null);
    load().flush({ detail: 'FEATURE_DISABLED' }, { status: 403, statusText: 'Forbidden' });
    f.detectChanges();
    expect(text()).toContain('Cet agent IA n’est pas ouvert pour votre agence');
  });

  it('dit l’échec du chargement et recommence', () => {
    open('portal', null, null);
    load().flush('x', { status: 500, statusText: 'Erreur' });
    f.detectChanges();
    expect(text()).toContain('Impossible de charger cet agent IA');
    f.componentInstance.reload();
    load().flush(view());
    f.detectChanges();
    expect(el().querySelector('h1')!.textContent).toContain('Assistant du portail');
  });
});
