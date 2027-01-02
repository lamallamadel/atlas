import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';

import { RelancesComponent, waitingLabel } from './relances.component';
import { BuyerInboxApiService, BuyerInboxItem, BuyerInboxResponse, toBuyerMatch } from '../../services/buyer-inbox-api.service';
import { AnnonceBuyerMatchesApiService } from '../../services/annonce-buyer-matches-api.service';
import { TaskApiService } from '../../services/task-api.service';
import { DsToastService } from '../../design-system';
import { FollowUpPlanDismissService } from '../../components/follow-up-plan/follow-up-plan-dismiss.service';
import { FollowUpInbox, FollowUpPlansApiService } from '../../services/follow-up-plans-api.service';
import { plan } from '../../testing/follow-up-plan.fixtures';

function item(p: Partial<BuyerInboxItem> = {}): BuyerInboxItem {
  return {
    matchId: 1, section: 'FOLLOW_UP', annonceId: 5, annonceTitle: 'Villa Achakar', annonceCity: 'Tanger',
    dossierId: 10, leadName: 'Youssef', score: 88, replyIntent: 'VISITE', replyExcerpt: 'samedi 10h ?',
    replyAt: '2026-11-18T20:00:00', followUpKind: 'AGENT_REPLY_DUE', followUpSince: '2026-11-19T21:00:00',
    proposedStart: '2099-11-21T10:00:00', visitAppointmentId: null, visitStart: null,
    pitchedAt: '2026-11-17T10:00:00', pitchChannel: 'WHATSAPP', answered: false,
    ...p,
  };
}

function response(items: BuyerInboxItem[]): BuyerInboxResponse {
  const counts = { FOLLOW_UP: 0, VISIT_TO_PLAN: 0, RECENT_REPLY: 0, UPCOMING_VISIT: 0 };
  items.forEach((i) => counts[i.section]++);
  return { items, counts };
}

describe('utilitaires', () => {
  it('temps d’attente', () => {
    const now = new Date('2026-11-20T10:00:00');
    expect(waitingLabel(null, now)).toBeNull();
    expect(waitingLabel('2026-11-20T09:30:00', now)).toBe("depuis moins d'une heure");
    expect(waitingLabel('2026-11-19T08:00:00', now)).toBe('depuis 26 h');
    expect(waitingLabel('2026-11-17T10:00:00', now)).toBe('depuis 3 j');
  });

  it('ligne → correspondance (créneau de 45 min)', () => {
    const m = toBuyerMatch(item());
    expect(m.id).toBe(1);
    expect(m.proposedEnd).toBe('2099-11-21T10:45:00');
    expect(m.followUpKind).toBe('AGENT_REPLY_DUE');
    expect(toBuyerMatch(item({ proposedStart: null })).proposedEnd).toBeNull();
  });
});

describe('RelancesComponent', () => {
  let fixture: ComponentFixture<RelancesComponent>;
  let api: { inbox: ReturnType<typeof vi.fn> };
  let matchesApi: { followUpDone: ReturnType<typeof vi.fn> };
  const tasksApi = { complete: vi.fn(() => of({})) };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn>; info: ReturnType<typeof vi.fn> };
  const plansApi = { toValidate: vi.fn() };
  const dismissal = { dismiss: vi.fn() };

  function create(items: BuyerInboxItem[]) {
    api.inbox.mockReturnValue(of(response(items)));
    fixture = TestBed.createComponent(RelancesComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(() => {
    api = { inbox: vi.fn() };
    matchesApi = { followUpDone: vi.fn() };
    toast = { success: vi.fn(), error: vi.fn(), info: vi.fn() };
    // Par défaut : module fermé pour l'agence, la lecture des plans est refusée.
    plansApi.toValidate.mockReset().mockReturnValue(throwError(() => ({ status: 403 })));
    dismissal.dismiss.mockReset().mockReturnValue(of('dismissed'));
    TestBed.configureTestingModule({
      imports: [RelancesComponent],
      providers: [
        provideRouter([]),
        { provide: BuyerInboxApiService, useValue: api },
        { provide: AnnonceBuyerMatchesApiService, useValue: matchesApi },
        { provide: TaskApiService, useValue: tasksApi },
        { provide: DsToastService, useValue: toast },
        { provide: FollowUpPlansApiService, useValue: plansApi },
        { provide: FollowUpPlanDismissService, useValue: dismissal },
      ],
    });
  });

  it('sections dans l’ordre, compteurs et liens', () => {
    const el = create([
      item(),
      item({ matchId: 2, section: 'VISIT_TO_PLAN', followUpKind: null, leadName: 'Salma' }),
      item({ matchId: 3, section: 'UPCOMING_VISIT', followUpKind: null, visitAppointmentId: 9, visitStart: '2099-11-22T11:00:00', leadName: 'Karim' }),
    ]);
    expect(api.inbox).toHaveBeenCalledWith(true); // « Mes clients » par défaut
    const sections = Array.from(el.querySelectorAll('[data-testid^="section-"]')).map((s) => s.getAttribute('data-testid'));
    expect(sections).toEqual(['section-FOLLOW_UP', 'section-VISIT_TO_PLAN']);
    expect(el.querySelector('[data-testid="relances-summary"]')?.textContent).toContain('2 actions vous attendent');
    const first = el.querySelector('[data-testid="item-1"]')!;
    expect(first.textContent).toContain('Veut visiter');
    expect(first.textContent).toContain('samedi 10h ?');
    expect(first.querySelector('a')?.getAttribute('href')).toBe('/dossiers/10');
    expect(first.querySelector('[data-testid="reply-1"]')?.textContent).toContain('Répondre');
    expect(first.querySelector('[data-testid="plan-1"]')).not.toBeNull(); // veut visiter : planifiable
    expect(el.querySelector('[data-testid="item-3"]')).toBeNull(); // visites prévues : dans les rendez-vous
  });

  it('client silencieux : « Relancer », pas de planification', () => {
    const el = create([item({ followUpKind: 'CLIENT_SILENT', replyIntent: null, replyAt: null, replyExcerpt: null })]);
    expect(el.querySelector('[data-testid="reply-1"]')?.textContent).toContain('Relancer');
    expect(el.querySelector('[data-testid="plan-1"]')).toBeNull();
    expect(el.textContent).toContain('sans réponse');
  });

  it('réponse récente déjà traitée : badge, pas de bouton', () => {
    const el = create([item({ section: 'RECENT_REPLY', followUpKind: null, replyIntent: 'QUESTION', answered: true })]);
    expect(el.textContent).toContain('Répondu');
    expect(el.querySelector('[data-testid="reply-1"]')).toBeNull();
  });

  it('ouvre l’éditeur de relance ou la planification, un seul panneau à la fois', () => {
    create([item()]);
    const c = fixture.componentInstance;
    const i = c.items()[0];
    c.toggle(i, 'follow-up');
    expect(c.isOpen(i, 'follow-up')).toBe(true);
    c.toggle(i, 'plan');
    expect(c.isOpen(i, 'follow-up')).toBe(false);
    expect(c.isOpen(i, 'plan')).toBe(true);
    c.done();
    expect(c.open()).toBeNull();
    expect(api.inbox).toHaveBeenCalledTimes(2); // rechargé après l’action
  });

  it("« C'est fait » puis rechargement ; toute l'agence", () => {
    create([item()]);
    matchesApi.followUpDone.mockReturnValue(of(undefined));
    const c = fixture.componentInstance;
    c.followUpDone(c.items()[0]);
    expect(matchesApi.followUpDone).toHaveBeenCalledWith(5, 1);
    expect(api.inbox).toHaveBeenCalledTimes(2);
    c.setMine(false);
    expect(api.inbox).toHaveBeenLastCalledWith(false);
    c.setMine(false); // déjà sélectionné : pas de rechargement
    expect(api.inbox).toHaveBeenCalledTimes(3);
  });

  it('vide et erreur', () => {
    let el = create([]);
    expect(el.querySelector('[data-testid="relances-empty"]')).not.toBeNull();
    api.inbox.mockReturnValue(throwError(() => new Error('x')));
    fixture.componentInstance.load();
    fixture.detectChanges();
    el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Impossible de charger les relances');
  });

  it('liste du jour : nouveaux clients, tâches et rendez-vous, même sans réponse à une proposition', () => {
    api.inbox.mockReturnValue(of({
      items: [], counts: { UNANSWERED: 1, TASK: 1, APPOINTMENT: 1 },
      unanswered: [{ dossierId: 3, name: 'Karima', phone: '06 11 22 33 44', source: null, since: '2026-11-19T10:00:00', unassigned: true }],
      tasks: [{ id: 8, title: 'Rappeler Omar', dueAt: '2026-11-19T10:00:00', late: true, dossierId: 4, name: 'Omar' }],
      silent: [], appointments: [{ id: 2, dossierId: 5, name: 'Lina', phone: null, startTime: '2099-01-05T14:00:00', location: null }],
    } as BuyerInboxResponse));
    fixture = TestBed.createComponent(RelancesComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('[data-testid="relances-empty"]')).toBeNull();
    expect(el.querySelector('[data-testid="relances-summary"]')!.textContent).toContain('2 actions vous attendent');
    expect(el.querySelector('a[href="tel:0611223344"]')).not.toBeNull();
    expect(el.textContent).toContain('personne ne s’en occupe');
    fixture.componentInstance.completeTask(fixture.componentInstance.day()!.tasks![0]);
    expect(tasksApi.complete).toHaveBeenCalledWith(8);
  });
  describe('plans de suivi à valider (SF-33, UC-AGT4)', () => {
    const inbox = (p: Partial<FollowUpInbox> = {}): FollowUpInbox => ({ enabled: true, plans: [plan()], ...p });
    const section = (el: HTMLElement) => el.querySelector('[data-testid="section-PLANS"]') as HTMLElement | null;
    const flat = (e: Element | null) => (e?.textContent ?? '').replace(/\s+/g, ' ');

    it('module fermé ou rôle sans accès : le bloc n’existe pas et la liste du jour reste', () => {
      const el = create([item()]);
      expect(section(el)).toBeNull();
      expect(el.querySelector('[data-testid="section-FOLLOW_UP"]')).not.toBeNull();
    });

    it('liste les plans proposés, avec le silence, le résumé des étapes et le lien vers le dossier', () => {
      plansApi.toValidate.mockReturnValue(of(inbox()));
      const el = create([]);
      expect(plansApi.toValidate).toHaveBeenCalledWith(true);
      expect(el.querySelector('[data-testid="relances-empty"]')).toBeNull(); // un plan attend : la page n'est pas vide
      const s = section(el)!;
      expect(flat(s)).toContain('Proposés par le suivi des leads');
      expect(flat(s.querySelector('h2'))).toContain('Plans de suivi à valider 1');
      const row = s.querySelector('[data-testid="plan-7"]')!;
      expect(flat(row)).toContain('Salma Berrada');
      expect(flat(row)).toContain('Sans réponse depuis');
      expect(flat(row)).toContain('4 messages : J+1, J+3 et J+7 par WhatsApp, J+14 par e-mail');
      expect(flat(row)).not.toContain('Suivi par'); // « Mes clients » : inutile de dire qui suit
      const link = [...row.querySelectorAll('a')].find((a) => a.textContent!.trim() === 'Voir le plan')!;
      expect(link.getAttribute('href')).toBe('/pro/dossiers/12?onglet=ia');
      expect(link.getAttribute('aria-label')).toBe('Voir le plan de suivi de Salma Berrada');
    });

    it('« Toute l’agence » : relit les plans de l’agence et nomme qui suit le dossier', () => {
      plansApi.toValidate.mockReturnValue(of(inbox()));
      const el = create([]);
      fixture.componentInstance.setMine(false);
      fixture.detectChanges();
      expect(plansApi.toValidate).toHaveBeenLastCalledWith(false);
      expect(flat(section(el))).toContain('Suivi par Nadia');
    });

    it('écarter : après confirmation, la liste est relue ; renoncer ne relit rien', () => {
      plansApi.toValidate.mockReturnValue(of(inbox()));
      const el = create([]);
      const button = () => [...section(el)!.querySelectorAll('button')].find((b) => b.textContent!.trim() === 'Écarter')!;
      expect(button().getAttribute('aria-label')).toBe('Écarter le plan de suivi de Salma Berrada');
      dismissal.dismiss.mockReturnValue(of('kept'));
      button().click();
      expect(plansApi.toValidate).toHaveBeenCalledTimes(1);

      plansApi.toValidate.mockReturnValue(of(inbox({ plans: [] })));
      dismissal.dismiss.mockReturnValue(of('dismissed'));
      button().click();
      fixture.detectChanges();
      expect(dismissal.dismiss).toHaveBeenLastCalledWith(expect.objectContaining({ id: 7 }));
      expect(plansApi.toValidate).toHaveBeenCalledTimes(2);
      expect(section(el)).toBeNull(); // plus rien n'attend nulle part : la page redevient vide
      expect(el.querySelector('[data-testid="relances-empty"]')).not.toBeNull();
    });

    it('aucun plan : le dit quand l’agent IA travaille, à côté du reste de la liste', () => {
      plansApi.toValidate.mockReturnValue(of(inbox({ plans: [] })));
      const el = create([item()]);
      expect(flat(section(el))).toContain('Aucun plan de suivi à valider');
      expect(flat(section(el))).toContain('Atlas propose un plan quand un client n’a pas répondu à votre dernier message.');
    });

    it('agent IA éteint : rien sans plan ; avec d’anciens plans, lisibles et sans « Écarter »', () => {
      plansApi.toValidate.mockReturnValue(of(inbox({ enabled: false, plans: [] })));
      expect(section(create([item()]))).toBeNull();

      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        imports: [RelancesComponent],
        providers: [
          provideRouter([]),
          { provide: BuyerInboxApiService, useValue: api },
          { provide: AnnonceBuyerMatchesApiService, useValue: matchesApi },
          { provide: TaskApiService, useValue: tasksApi },
          { provide: DsToastService, useValue: toast },
          { provide: FollowUpPlansApiService, useValue: plansApi },
          { provide: FollowUpPlanDismissService, useValue: dismissal },
        ],
      });
      plansApi.toValidate.mockReturnValue(of(inbox({ enabled: false })));
      const el = create([]);
      expect(flat(section(el))).toContain('Suivi des leads est éteint pour votre agence.');
      expect(flat(section(el))).toContain('La file de l’IA propose de nouveau un brouillon de relance par client, comme avant.');
      expect(flat(section(el))).toContain('Voir le plan');
      expect([...section(el)!.querySelectorAll('button')].map((b) => b.textContent!.trim())).not.toContain('Écarter');
    });
  });
});
