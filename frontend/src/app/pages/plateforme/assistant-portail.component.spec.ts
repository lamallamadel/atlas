import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { DsDialogService, DsToastService } from '../../design-system';
import {
  JournalEntry, NeutralityRow, PortalAssistantNeutrality, PortalAssistantSettings, PortalAssistantVolumes,
} from '../../services/platform-api.service';
import { AssistantPortailComponent, gapLabel, wholeNumber } from './assistant-portail.component';

const settings = (o: Partial<PortalAssistantSettings> = {}): PortalAssistantSettings => ({
  enabled: true, serverEnabled: true, running: true, dailyCap: 1500, monthlyBudget: null, openedToday: 312,
  saved: false, changedBy: null, changedAt: null, ...o,
});

const line = (o: Partial<JournalEntry> = {}): JournalEntry => ({
  id: 1, occurredAt: '2027-01-02T09:30:00', actorId: 'super-1', actorName: 'Adel Lamallam',
  action: 'PORTAL_ASSISTANT_SET', orgId: 'PLATFORM', target: 'Éteint', reason: null, ...o,
});

const adv = (o: Partial<NeutralityRow> = {}): NeutralityRow => ({
  advertiser: 'AG-A', name: 'Agence Détroit', owners: false, cited: 50, handoffs: 10, refused: 0,
  citedShare: 50, handoffShare: 50, gap: 0, beyond: false, ...o,
});

const neutral = (o: Partial<PortalAssistantNeutrality> = {}): PortalAssistantNeutrality => ({
  days: 30, threshold: 20, minHandoffs: 20, cited: 0, handoffs: 0, refused: 0, measured: false, beyond: false, rows: [], ...o,
});

const vols = (o: Partial<PortalAssistantVolumes> = {}): PortalAssistantVolumes => ({
  days: 30, common: { conversations: 0, handoffs: 0, refused: 0 }, agencies: [], total: 0, ...o,
});

describe('AssistantPortailComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<AssistantPortailComponent>;
  const URL = '/api/v1/admin/portal-assistant';
  const JOURNAL = '/api/v1/admin/journal';
  const NEUTRALITY = '/api/v1/admin/portal-assistant/neutrality';
  const VOLUMES = '/api/v1/admin/portal-assistant/volumes';
  const dialog = { open: vi.fn() };
  const toasts = { success: vi.fn(), error: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  /** Les cellules d'un bloc, séparées par une espace : `textContent` les colle. */
  const cells = (root: Element, selector: string) =>
    [...root.querySelectorAll(selector)].map((c) => c.textContent!.replace(/\s+/g, ' ').trim()).join(' ');
  const lines = (root: Element) => [...root.querySelectorAll('tbody tr')].map((r) => cells(r, 'th, td'));
  const toggle = () => el().querySelector<HTMLInputElement>('ds-switch input')!;
  const journal = (lines: JournalEntry[] = []) => {
    const req = http.expectOne((r) => r.url === JOURNAL);
    expect(req.request.params.get('action')).toBe('PORTAL_ASSISTANT_SET');
    req.flush({ content: lines, totalElements: lines.length, totalPages: 1, number: 0 });
    f.detectChanges();
  };

  function open(
    s: PortalAssistantSettings | null = settings(), lines: JournalEntry[] = [],
    n: PortalAssistantNeutrality | null = neutral(), v: PortalAssistantVolumes | null = vols(),
  ) {
    vi.clearAllMocks();
    dialog.open.mockReturnValue({ closed: of(true) });
    TestBed.configureTestingModule({
      imports: [AssistantPortailComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toasts },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(AssistantPortailComponent);
    f.detectChanges();
    if (s) {
      http.expectOne({ method: 'GET', url: URL }).flush(s);
      f.detectChanges();
      journal(lines);
      const nr = http.expectOne({ method: 'GET', url: NEUTRALITY });
      const vr = http.expectOne({ method: 'GET', url: VOLUMES });
      if (n) nr.flush(n); else nr.flush({}, { status: 500, statusText: 'KO' });
      if (v) vr.flush(v); else vr.flush({}, { status: 500, statusText: 'KO' });
      f.detectChanges();
    }
  }

  afterEach(() => http.verify());

  it('rien d’enregistré : allumé, réglages du serveur, conversations du jour et aucun changement au journal', () => {
    open();
    expect(text()).toContain('Allumé');
    expect(text()).toContain('Aucun changement enregistré : les réglages du serveur s’appliquent');
    expect(text()).toContain('312 sur 1 500');
    expect(text()).toContain('Aucun changement n’a encore été enregistré depuis cette page.');
    expect(el().querySelector('[data-testid=portal-assistant-off]')).toBeNull();
    expect(el().querySelector('[data-testid=portal-assistant-server-off]')).toBeNull();
    expect(toggle().checked).toBe(true);
  });

  it('éteint : le bandeau dit ce qui reste, et le dernier changement nomme son auteur', () => {
    open(settings({ enabled: false, running: false, saved: true, changedBy: 'Adel Lamallam', changedAt: '2027-01-02T09:30:00' }), [line()]);
    expect(text()).toContain('L’assistant du portail commun est éteint.');
    expect(text()).toContain('elle reste sur le domaine des agences qui l’ont allumée');
    expect(text()).toContain('Dernier changement : 02/01/2027 à 09:30, par Adel Lamallam');
    const row = el().querySelector('tbody tr')!.textContent!.replace(/\s+/g, ' ');
    expect(row).toContain('Adel Lamallam');
    expect(row).toContain('Éteint');
    expect(toggle().checked).toBe(false);
  });

  it('coupe-circuit du serveur coupé : l’écran dit que la fenêtre n’est proposée nulle part', () => {
    open(settings({ serverEnabled: false, running: false }));
    expect(el().querySelector('[data-testid=portal-assistant-server-off]')!.textContent).toContain('coupé sur ce serveur');
  });

  it('éteindre se confirme, envoie le seul interrupteur et relit le journal', () => {
    open();
    f.componentInstance.toggle(false, { checked: false } as never);
    const data = dialog.open.mock.calls[0][1].data;
    expect(data.title).toContain('Éteindre l’assistant du portail commun');
    expect(data.message).toContain('Les agences gardent leur assistant sur leur domaine');
    expect(data.confirmLabel).toBe('Éteindre');
    expect(data.cancelLabel).toBe('Laisser allumé');
    const req = http.expectOne({ method: 'PUT', url: URL });
    expect(req.request.body).toEqual({ enabled: false });
    req.flush(settings({ enabled: false, running: false, saved: true }));
    f.detectChanges();
    journal([line()]);
    expect(toasts.success).toHaveBeenCalledWith('L’assistant du portail commun est éteint. Le changement est au journal de la plateforme.');
    expect(el().querySelector('[data-testid=portal-assistant-off]')).not.toBeNull();
  });

  it('renoncer à éteindre n’envoie rien et laisse l’interrupteur allumé', () => {
    open();
    dialog.open.mockReturnValue({ closed: of(false) });
    const sw = { checked: false };
    f.componentInstance.toggle(false, sw as never);
    http.expectNone({ method: 'PUT', url: URL });
    expect(sw.checked).toBe(true);
  });

  it('allumer est immédiat, sans confirmation', () => {
    open(settings({ enabled: false, running: false, saved: true }));
    f.componentInstance.toggle(true, { checked: true } as never);
    expect(dialog.open).not.toHaveBeenCalled();
    const req = http.expectOne({ method: 'PUT', url: URL });
    expect(req.request.body).toEqual({ enabled: true });
    req.flush(settings({ saved: true }));
    f.detectChanges();
    journal();
    expect(toasts.success).toHaveBeenCalledWith('L’assistant du portail commun est allumé. Le changement est au journal de la plateforme.');
  });

  it('un refus du serveur remet l’interrupteur comme il était', () => {
    open();
    const sw = { checked: false };
    f.componentInstance.toggle(false, sw as never);
    http.expectOne({ method: 'PUT', url: URL }).flush({ detail: 'x' }, { status: 500, statusText: 'KO' });
    expect(toasts.error).toHaveBeenCalled();
    expect(sw.checked).toBe(true);
  });

  it('n’enregistre que ce qui a changé : le plafond seul, puis le budget seul', () => {
    open();
    const cmp = f.componentInstance;
    expect(cmp.changed()).toBe(false);
    cmp.capDraft.set(2000);
    expect(cmp.changed()).toBe(true);
    cmp.save();
    let req = http.expectOne({ method: 'PUT', url: URL });
    expect(req.request.body).toEqual({ dailyCap: 2000 });
    req.flush(settings({ dailyCap: 2000, saved: true }));
    f.detectChanges();
    journal();
    expect(toasts.success).toHaveBeenCalledWith('Réglages enregistrés. Le changement est au journal de la plateforme.');
    expect(cmp.changed()).toBe(false);

    cmp.budgetDraft.set('4000');
    cmp.save();
    req = http.expectOne({ method: 'PUT', url: URL });
    expect(req.request.body).toEqual({ monthlyBudget: 4000 });
    req.flush(settings({ dailyCap: 2000, monthlyBudget: 4000, saved: true }));
    f.detectChanges();
    journal();
  });

  it('refuse un plafond sous 100 ou un budget hors bornes, sans rien envoyer', () => {
    open(settings({ monthlyBudget: 4000, saved: true }));
    const cmp = f.componentInstance;
    cmp.capDraft.set(99);
    expect(cmp.capError()).toBe('Indiquez un plafond d’au moins 100 conversations par jour.');
    cmp.capDraft.set(20001);
    expect(cmp.capError()).toBe('Le plafond ne dépasse pas 20 000 conversations par jour.');
    cmp.save();
    cmp.capDraft.set(undefined);
    cmp.budgetDraft.set('');
    expect(cmp.budgetError()).toBe('Indiquez un budget en DH.');
    cmp.budgetDraft.set(100001);
    expect(cmp.budgetError()).toBe('Le budget ne dépasse pas 100 000 DH.');
    cmp.save();
    http.expectNone({ method: 'PUT', url: URL });
  });

  it('budget jamais réglé : le champ vide n’est ni une erreur ni un changement', () => {
    open();
    const cmp = f.componentInstance;
    cmp.budgetDraft.set('');
    expect(cmp.budgetError()).toBeNull();
    expect(cmp.changed()).toBe(false);
  });

  it('dit l’échec de l’enregistrement et garde la saisie', () => {
    open();
    const cmp = f.componentInstance;
    cmp.capDraft.set(2000);
    cmp.save();
    http.expectOne({ method: 'PUT', url: URL }).flush({ detail: 'x' }, { status: 400, statusText: 'KO' });
    f.detectChanges();
    expect(text()).toContain('Les réglages n’ont pas été enregistrés.');
    expect(cmp.cap()).toBe(2000);
  });

  it('30 derniers jours : conversations, visiteurs transmis et échecs du portail commun, sans coût d’IA', () => {
    open(settings(), [], neutral(), vols({ common: { conversations: 4210, handoffs: 318, refused: 7 } }));
    const period = cells(el().querySelector('[data-testid=portal-assistant-period]')!, 'dd, dt');
    expect(period).toContain('4 210 Conversations ouvertes');
    expect(period).toContain('318 Visiteurs transmis');
    expect(period).toContain('7 Échecs');
    expect(text()).toContain('Un échec est un passage de main refusé.');
    expect(text()).toContain('il n’a pas de coût d’IA à afficher');
  });

  it('neutralité dans le seuil : le badge le dit, la table donne les parts et l’écart signé, sans alerte', () => {
    open(settings(), [], neutral({
      measured: true, handoffs: 60, cited: 200,
      rows: [adv({ citedShare: 45, handoffShare: 52, gap: 7 }), adv({ advertiser: 'OWNERS', name: 'Particuliers', owners: true, citedShare: 55, handoffShare: 48, gap: -7 })],
    }));
    expect(el().querySelector('[data-testid=portal-assistant-neutrality-state]')!.textContent).toContain('Dans le seuil');
    expect(text()).toContain('Seuil : 20 points d’écart, sur 30 jours. Cette mesure n’est lue que par l’équipe Atlas.');
    const rows = lines(el().querySelector('section[aria-labelledby=pa-neutrality]')!);
    expect(rows[0]).toBe('Agence Détroit 45 % 52 % +7 points');
    expect(rows[1]).toBe('Particuliers 55 % 48 % −7 points');
    expect(el().querySelector('[data-testid=portal-assistant-neutrality-gap]')).toBeNull();
  });

  it('écart au-delà du seuil : la note nomme l’annonceur, ses deux parts, et renvoie vers « À traiter »', () => {
    open(settings(), [], neutral({
      measured: true, beyond: true, handoffs: 100, cited: 500,
      rows: [adv({ citedShare: 18, handoffShare: 41, gap: 23, beyond: true }), adv({ advertiser: 'AG-B', name: 'Agence Cap', citedShare: 82, handoffShare: 59, gap: -23, beyond: true })],
    }));
    expect(el().querySelector('[data-testid=portal-assistant-neutrality-state]')!.textContent).toContain('Écart au-delà du seuil');
    const notes = [...el().querySelectorAll('[data-testid=portal-assistant-neutrality-gap]')];
    expect(notes).toHaveLength(2);
    const note = notes[0].textContent!.replace(/\s+/g, ' ');
    expect(note).toContain('Agence Détroit reçoit 41 % des visiteurs transmis pour 18 % des annonces : 23 points d’écart.');
    expect(note).toContain('Une entrée « À traiter » est ouverte. L’ordre de la recherche est à vérifier ; rien n’est corrigé de lui-même.');
    expect(notes[1].textContent!.replace(/\s+/g, ' ')).toContain('Agence Cap reçoit 59 % des visiteurs transmis pour 82 % des annonces : 23 points d’écart.');
    expect(notes[0].querySelector('a')!.getAttribute('href')).toBe('/plateforme');
    expect(el().querySelector('section[aria-labelledby=pa-neutrality] tbody tr')!.textContent).toContain('Au-delà du seuil');
  });

  it('trop peu de visiteurs transmis : ni verdict ni alerte, et l’écran dit combien il en faut', () => {
    open(settings(), [], neutral({ handoffs: 4, cited: 60, rows: [adv({ citedShare: 100, handoffShare: 100 })] }));
    expect(el().querySelector('[data-testid=portal-assistant-neutrality-state]')!.textContent).toContain('Pas assez de visiteurs transmis pour mesurer');
    expect(text()).toContain('4 visiteurs transmis sur la période : il en faut au moins 20 pour que les parts se comparent.');
    expect(el().querySelector('[data-testid=portal-assistant-neutrality-gap]')).toBeNull();
  });

  it('agences : des volumes et des requêtes d’IA, un lien vers la fiche, aucun interrupteur', () => {
    open(settings(), [], neutral(), vols({
      total: 2,
      agencies: [
        { orgId: 'AG-A', name: 'Agence Détroit', assistant: 'ON', conversations: 1204, handoffs: 96, refused: 2, aiRequests: 3310, aiFailures: 12 },
        { orgId: 'AG-B', name: 'Agence Cap', assistant: 'ON_NO_AI', conversations: 40, handoffs: 3, refused: 0, aiRequests: 0, aiFailures: 0 },
      ],
    }));
    const table = el().querySelector('[data-testid=portal-assistant-agencies]')!;
    const rows = lines(table);
    expect(rows[0]).toBe('Agence Détroit Allumé 1 204 96 2 3 310 dont 12 en échec');
    expect(rows[1]).toBe('Agence Cap Allumé sans IA 40 3 0 0');
    expect(table.querySelector('a')!.getAttribute('href')).toBe('/plateforme/organisations/AG-A');
    expect(table.querySelector('ds-switch, input, button')).toBeNull();
    expect(text()).toContain('jamais le contenu d’une conversation, d’un dossier ou d’un plan');
    expect(text()).toContain('cette table ne porte aucun interrupteur');
    expect(text()).toContain('aucun tarif en dirhams n’est encore arrêté');
  });

  it('aucune agence concernée, et une lecture qui échoue se dit et se relance, sans toucher aux réglages', () => {
    open(settings(), [], null, null);
    expect(text()).toContain('La mesure de neutralité n’a pas pu être lue.');
    expect(text()).toContain('Les volumes n’ont pas pu être lus.');
    expect(text()).toContain('312 sur 1 500');
    f.componentInstance.loadNeutrality();
    http.expectOne({ method: 'GET', url: NEUTRALITY }).flush(neutral());
    f.componentInstance.loadVolumes();
    http.expectOne({ method: 'GET', url: VOLUMES }).flush(vols());
    f.detectChanges();
    expect(text()).toContain('Aucune annonce n’a encore été citée');
    expect(text()).toContain('Aucune agence n’a d’assistant allumé ni de chiffre sur la période.');
  });

  it('écrit l’écart avec son signe et son pluriel', () => {
    expect(gapLabel(23)).toBe('+23 points');
    expect(gapLabel(-1)).toBe('−1 point');
    expect(gapLabel(0)).toBe('0 point');
  });

  it('dit quand les réglages n’ont pas pu être chargés', () => {
    open(null);
    http.expectOne({ method: 'GET', url: URL }).flush({}, { status: 500, statusText: 'KO' });
    f.detectChanges();
    expect(text()).toContain('Les réglages de l’assistant n’ont pas pu être chargés');
  });

  it('wholeNumber ne garde qu’un entier dans les bornes', () => {
    expect(wholeNumber('2000', 100, 20000)).toBe(2000);
    expect(wholeNumber(' 150 ', 100, 20000)).toBe(150);
    expect(wholeNumber(12.5, 0, 100)).toBeNull();
    expect(wholeNumber('', 0, 100)).toBeNull();
    expect(wholeNumber(null, 0, 100)).toBeNull();
    expect(wholeNumber(99, 100, 20000)).toBeNull();
  });
});
