import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { DsDialogService, DsToastService } from '../../design-system';
import { JournalEntry, PortalAssistantSettings } from '../../services/platform-api.service';
import { AssistantPortailComponent, wholeNumber } from './assistant-portail.component';

const settings = (o: Partial<PortalAssistantSettings> = {}): PortalAssistantSettings => ({
  enabled: true, serverEnabled: true, running: true, dailyCap: 1500, monthlyBudget: null, openedToday: 312,
  saved: false, changedBy: null, changedAt: null, ...o,
});

const line = (o: Partial<JournalEntry> = {}): JournalEntry => ({
  id: 1, occurredAt: '2027-01-02T09:30:00', actorId: 'super-1', actorName: 'Adel Lamallam',
  action: 'PORTAL_ASSISTANT_SET', orgId: 'PLATFORM', target: 'Éteint', reason: null, ...o,
});

describe('AssistantPortailComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<AssistantPortailComponent>;
  const URL = '/api/v1/admin/portal-assistant';
  const JOURNAL = '/api/v1/admin/journal';
  const dialog = { open: vi.fn() };
  const toasts = { success: vi.fn(), error: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const toggle = () => el().querySelector<HTMLInputElement>('ds-switch input')!;
  const journal = (lines: JournalEntry[] = []) => {
    const req = http.expectOne((r) => r.url === JOURNAL);
    expect(req.request.params.get('action')).toBe('PORTAL_ASSISTANT_SET');
    req.flush({ content: lines, totalElements: lines.length, totalPages: 1, number: 0 });
    f.detectChanges();
  };

  function open(s: PortalAssistantSettings | null = settings(), lines: JournalEntry[] = []) {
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
