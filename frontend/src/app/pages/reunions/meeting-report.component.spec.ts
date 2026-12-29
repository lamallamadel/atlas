import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { MeetingReportComponent } from './meeting-report.component';

const action = (id: number, sent = false) => ({ id, title: `Action ${id}`, assigneeId: 'omar', assigneeName: 'Omar', dueDate: '2030-01-09', sent, taskId: sent ? 5 : null });
const view = (p = {}, summary = {}) => ({
  meeting: {
    id: 7, title: 'Revue des mandats', startTime: '2026-01-07T09:30:00', endTime: '2026-01-07T10:15:00', status: 'ENDED',
    hostId: 'moi', hostName: 'Moi', participantCount: 2, myReply: 'ACCEPTED', canEdit: false, canEnter: false, ...summary,
  },
  joinCode: null,
  participants: [{ id: 1, userId: 'moi', name: 'Moi', reply: 'ACCEPTED', attendance: null }, { id: 2, userId: 'omar', name: 'Omar', reply: 'DECLINED', attendance: null }],
  agenda: [{ id: 3, title: 'Mandats à renouveler', done: false }], decisions: [], actions: [], link: null, canNote: true, videoReady: false, ...p,
});

describe('MeetingReportComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<MeetingReportComponent>;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  const dialog = { open: vi.fn() };
  const url = '/api/v1/meetings/7';
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const button = (name: string) => [...el().querySelectorAll('button')].find((b) => (b.getAttribute('aria-label') ?? b.textContent!).trim() === name);
  const input = (label: string) => {
    const l = [...el().querySelectorAll('label')].find((x) => x.textContent!.trim() === label)!;
    return el().querySelector<HTMLInputElement>(`#${l.getAttribute('for')}`)!;
  };
  const type = async (label: string, value: string) => {
    const field = input(label);
    field.value = value;
    field.dispatchEvent(new Event('input'));
    field.dispatchEvent(new Event('change'));
    f.detectChanges();
    await f.whenStable();
  };

  async function open(body: unknown, enabled = true) {
    vi.clearAllMocks();
    dialog.open.mockReturnValue({ closed: of(true) });
    params = new BehaviorSubject(convertToParamMap({ id: '7' }));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: () => false } },
        { provide: ActivatedRoute, useValue: { paramMap: params } },
        { provide: DsDialogService, useValue: dialog },
        { provide: FeatureService, useValue: { load: () => undefined, ready: () => true, isEnabled: () => enabled } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(MeetingReportComponent);
    document.body.appendChild(f.nativeElement);
    f.detectChanges();
    if (enabled) http.expectOne(url).flush(body as object);
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
  }
  afterEach(() => http.verify());

  it('rien de noté, sans visio : les phrases vides et aucune présence inventée', async () => {
    await open(view());
    expect(text()).toContain('Aucune décision notée.');
    expect(text()).toContain('Aucune action notée.');
    expect(text()).toContain('Présences non relevées');
    expect(text()).not.toContain('Absents');
    expect(button('Actions dans les tâches')!.disabled).toBe(true);
    expect(text()).toContain('Aucune action à ajouter.');
  });

  it('un participant lit tout sans aucun champ ni bouton', async () => {
    await open(view({ canNote: false, decisions: [{ id: 1, text: '<b>On garde</b>' }], actions: [action(1, true)], agenda: [{ id: 3, title: 'A', done: true }, { id: 4, title: 'B', done: false }] }));
    expect(el().querySelectorAll('input, select, textarea, button')).toHaveLength(0);
    expect(text()).toContain('<b>On garde</b>');
    expect(text()).toContain('Dans les tâches');
    expect(text()).toContain('Traité');
    expect(text()).toContain('Non traité');
  });

  it('range les présences en trois groupes', async () => {
    const people = [['A', 'PRESENT'], ['B', 'EXCUSED'], ['C', 'ABSENT'], ['D', 'PRESENT']].map(([name, attendance], i) => ({ id: i, userId: name, name, reply: 'ACCEPTED', attendance }));
    await open(view({ participants: people }));
    expect(text()).toContain('Présents (2)');
    expect(text()).toContain('Excusés (1)');
    expect(text()).toContain('Absents (1)');
  });

  it('note une décision, garde la saisie après un refus, puis la retire', async () => {
    await open(view());
    await type('Nouvelle décision', 'On garde le samedi');
    button('Noter')!.click();
    http.expectOne(`${url}/decisions`).flush({ detail: 'MEETING_NOTE: 500 caractères au plus.' }, { status: 400, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('500 caractères au plus.');
    expect(input('Nouvelle décision').value).toBe('On garde le samedi');
    button('Noter')!.click();
    const r = http.expectOne(`${url}/decisions`);
    expect(r.request.body).toEqual({ text: 'On garde le samedi' });
    r.flush({ id: 4, text: 'On garde le samedi' });
    f.detectChanges();
    expect(document.activeElement).toBe(input('Nouvelle décision'));
    // Champ dans le champ : deux tours pour que la valeur descende.
    for (let i = 0; i < 2; i++) { f.detectChanges(); await f.whenStable(); }
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')).toBeNull();
    expect(input('Nouvelle décision').value).toBe('');
    button('Retirer la décision : On garde le samedi')!.click();
    http.expectOne({ method: 'DELETE', url: `${url}/decisions/4` }).flush(null);
    f.detectChanges();
    expect(text()).toContain('Aucune décision notée.');
  });

  it('une action demande un responsable et une échéance, sans appel tant qu’ils manquent', async () => {
    await open(view());
    await type('Nouvelle action', 'Rappeler');
    button('Ajouter l’action')!.click();
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Choisissez un responsable et une échéance.');
    await type('Responsable', 'omar');
    await type('Échéance', '2030-01-09');
    button('Ajouter l’action')!.click();
    const r = http.expectOne(`${url}/actions`);
    expect(r.request.body).toEqual({ title: 'Rappeler', assigneeId: 'omar', dueDate: '2030-01-09' });
    r.flush(action(1));
    f.detectChanges();
    expect(text()).toContain('Omar · pour le 9 janvier 2030');
    expect(button('Ajouter 1 action aux tâches')).toBeTruthy();
  });

  it('envoie les actions restantes, puis le bouton dit que tout y est', async () => {
    await open(view({ actions: [action(1, true), action(2), action(3)] }));
    expect(button('Retirer l’action : Action 1')).toBeUndefined();
    expect(button('Retirer l’action : Action 2')).toBeTruthy();
    button('Ajouter 2 actions aux tâches')!.click();
    f.detectChanges();
    // Double clic : le bouton est arrêté pendant l'envoi.
    expect(button('Ajouter 2 actions aux tâches')!.disabled).toBe(true);
    http.expectOne(`${url}/actions/tasks`).flush({ created: 2 });
    http.expectOne(url).flush(view({ actions: [action(1, true), action(2, true), action(3, true)] }));
    f.detectChanges();
    expect(button('Actions dans les tâches')!.disabled).toBe(true);
    expect(text()).toContain('Toutes les actions sont déjà dans les tâches.');
  });

  it('coche un point, et le décoche si le serveur refuse', async () => {
    await open(view());
    const box = () => el().querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    box().click();
    f.detectChanges();
    expect(box().checked).toBe(true);
    const r = http.expectOne(`${url}/agenda/3`);
    expect(r.request.body).toEqual({ done: true });
    // Le clavier garde sa place : la case ne se désactive pas pendant l'envoi.
    expect(box().disabled).toBe(false);
    r.flush({ detail: 'MEETING_CLOSED: cette réunion est annulée.' }, { status: 409, statusText: 'x' });
    http.expectOne(url).flush(view({ canNote: true }));
    f.detectChanges();
    expect(box().checked).toBe(false);
    expect(text()).toContain('Cette réunion est annulée.');
  });

  it('après un refus, relit la réunion en gardant la raison et la saisie', async () => {
    await open(view({ actions: [action(1)] }));
    await type('Nouvelle décision', 'En cours');
    button('Retirer l’action : Action 1')!.click();
    http.expectOne(`${url}/actions/1`).flush({ detail: 'MEETING_ACTION_SENT: cette action est déjà dans les tâches.' }, { status: 409, statusText: 'x' });
    http.expectOne(url).flush(view({ actions: [action(1, true)] }));
    f.detectChanges();
    expect(text()).toContain('Cette action est déjà dans les tâches.');
    expect(button('Retirer l’action : Action 1')).toBeUndefined();
    expect(input('Nouvelle décision').value).toBe('En cours');
  });

  it('pendant la relecture qui suit l’envoi, rien ne se note', async () => {
    await open(view({ actions: [action(1)] }));
    await type('Nouvelle décision', 'Trop tôt');
    button('Ajouter 1 action aux tâches')!.click();
    http.expectOne(`${url}/actions/tasks`).flush({ created: 1 });
    f.detectChanges();
    expect(button('Noter')!.disabled).toBe(true);
    http.expectOne(url).flush(view({ actions: [action(1, true)] }));
    f.detectChanges();
    expect(button('Noter')!.disabled).toBe(false);
  });

  it('pendant la réunion, un présent note mais n’envoie pas', async () => {
    await open(view({ actions: [action(1)] }, { status: 'LIVE', hostId: 'omar', canEdit: false }));
    expect(button('Noter')).toBeTruthy();
    expect(button('Ajouter 1 action aux tâches')).toBeUndefined();
  });

  it('autre réunion : la réponse tardive de la première n’y entre pas', async () => {
    await open(view());
    await type('Nouvelle décision', 'Tardive');
    button('Noter')!.click();
    const late = http.expectOne(`${url}/decisions`);
    params.next(convertToParamMap({ id: '8' }));
    http.expectOne('/api/v1/meetings/8').flush(view({}, { id: 8, title: 'Autre' }));
    late.flush({ id: 9, text: 'Tardive' });
    f.detectChanges();
    expect(text()).toContain('Autre');
    expect(text()).not.toContain('Tardive');
    params.next(convertToParamMap({ id: '9' }));
    http.expectOne('/api/v1/meetings/9').flush({ detail: 'x' }, { status: 404, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Compte rendu introuvable');
  });

  it('module coupé : un message, aucun appel', async () => {
    await open(null, false);
    expect(text()).toContain('Atlas Meeting n’est pas activé');
  });
});
