import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { MeetingFormDialogComponent } from './meeting-form-dialog.component';
import { ReunionComponent } from './reunion.component';

const view = (summary = {}, p = {}) => ({
  meeting: {
    id: 7, title: 'Revue des mandats', startTime: '2030-01-07T09:30:00', endTime: '2030-01-07T10:15:00', status: 'PLANNED',
    hostId: 'omar', hostName: 'Omar', participantCount: 2, myReply: 'PENDING', canEdit: false, canEnter: false, ...summary,
  },
  joinCode: null,
  participants: [{ id: 1, userId: 'omar', name: 'Omar', reply: 'ACCEPTED', attendance: null }, { id: 2, userId: 'moi', name: 'Moi', reply: 'PENDING', attendance: null }],
  agenda: [{ id: 1, title: 'Mandats à renouveler', done: false }], decisions: [], actions: [], link: null, canNote: false, videoReady: false, ...p,
});

describe('ReunionComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<ReunionComponent>;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  const dialog = { open: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const names = () => [...el().querySelectorAll('button')].map((b) => b.textContent!.trim());
  const click = (name: string) => [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === name)!.click();

  function open(body: unknown, enabled = true) {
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
    f = TestBed.createComponent(ReunionComponent);
    f.detectChanges();
    if (enabled) http.expectOne('/api/v1/meetings/7').flush(body as object);
    f.detectChanges();
  }
  afterEach(() => http.verify());

  it('un invité lit l’ordre du jour, les réponses, et décline', () => {
    open(view());
    expect(text()).toContain('Revue des mandats');
    expect(text()).toContain('Mandats à renouveler');
    expect(text()).toContain('En attente');
    expect(names()).toEqual(expect.arrayContaining(['Accepter', 'Décliner']));
    expect(names()).not.toContain('Modifier');
    click('Décliner');
    const r = http.expectOne('/api/v1/meetings/7/reply');
    expect(r.request.body).toEqual({ reply: 'DECLINED' });
    r.flush(view({ myReply: 'DECLINED' }));
    f.detectChanges();
    expect(names()).toContain('Accepter');
    expect(names()).not.toContain('Décliner');
  });

  it('l’hôte modifie et annule après confirmation, mais ne décline pas', () => {
    open(view({ hostId: 'moi', hostName: 'Moi', canEdit: true, myReply: 'ACCEPTED' }));
    expect(names()).not.toContain('Décliner');
    click('Modifier');
    expect(dialog.open.mock.calls[0][0]).toBe(MeetingFormDialogComponent);
    http.expectOne('/api/v1/meetings/7').flush(view({ hostId: 'moi', canEdit: true, myReply: 'ACCEPTED' }));
    f.detectChanges();
    click('Annuler la réunion');
    expect(dialog.open.mock.calls[1][1].data.message).toContain('prévenus');
    http.expectOne('/api/v1/meetings/7/cancel').flush(view({ status: 'CANCELLED', canEdit: false, myReply: 'ACCEPTED' }));
    f.detectChanges();
    expect(text()).toContain('Cette réunion est annulée.');
  });

  it.each([['ENDED', 'Cette réunion est terminée.'], ['CANCELLED', 'Cette réunion est annulée.']])('%s : lecture seule', (status, notice) => {
    open(view({ status, myReply: 'ACCEPTED' }));
    expect(text()).toContain(notice);
    expect(names()).toEqual([]);
  });

  it.each([
    ['ENDED', '2026-01-07T09:30:00', true], ['LIVE', '2026-01-07T09:30:00', true], ['PLANNED', '2026-01-07T09:30:00', true],
    ['PLANNED', '2030-01-07T09:30:00', false], ['CANCELLED', '2026-01-07T09:30:00', false],
  ])('%s du %s : lien vers le compte rendu %s', (status, startTime, shown) => {
    open(view({ status, startTime }));
    expect(!!el().querySelector('a[href="/pro/reunions/7/compte-rendu"]')).toBe(shown);
  });

  it('commencée : on la modifie encore, on ne l’annule plus', () => {
    open(view({ status: 'LIVE', hostId: 'moi', canEdit: true, myReply: 'ACCEPTED' }));
    expect(names()).toContain('Modifier');
    expect(names()).not.toContain('Annuler la réunion');
  });

  it('annuler une semaine dit que les autres restent', () => {
    open(view({ hostId: 'moi', canEdit: true, myReply: 'ACCEPTED', weekly: true }));
    click('Annuler la réunion');
    expect(dialog.open.mock.calls[0][1].data.message).toContain('Les autres semaines restent comme prévu.');
    http.expectOne('/api/v1/meetings/7/cancel').flush(view({ status: 'CANCELLED', myReply: 'ACCEPTED', weekly: true }));
  });

  it('un refus reste lisible à l’écran', () => {
    open(view());
    click('Accepter');
    http.expectOne('/api/v1/meetings/7/reply').flush({ detail: 'MEETING_CLOSED: cette réunion est terminée.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Cette réunion est terminée.');
  });

  it('créneau déjà pris : demande avant d’accepter', () => {
    open(view({ myReply: 'DECLINED' }));
    click('Accepter');
    http.expectOne('/api/v1/meetings/7/reply').flush({ detail: 'MEETING_SLOT_TAKEN: vous avez déjà un autre engagement à cette heure.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(dialog.open.mock.calls[0][1].data.message).toContain('Vous avez déjà un autre engagement à cette heure.');
    expect(el().querySelector('[role="alert"]')).toBeNull();
    const again = http.expectOne('/api/v1/meetings/7/reply');
    expect(again.request.body).toEqual({ reply: 'ACCEPTED', confirmTaken: true });
    again.flush(view({ myReply: 'ACCEPTED' }));
    f.detectChanges();
    expect(names()).not.toContain('Accepter');
  });

  it('créneau déjà pris : renoncer ne change rien', () => {
    open(view({ myReply: 'DECLINED' }));
    dialog.open.mockReturnValue({ closed: of(false) });
    click('Accepter');
    http.expectOne('/api/v1/meetings/7/reply').flush({ detail: 'MEETING_SLOT_TAKEN: vous avez une absence déclarée ce jour-là.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(names()).toContain('Accepter');
  });

  it('un élément lié hors des droits ne montre ni titre ni lien', () => {
    open(view({}, { link: { kind: 'DOSSIER', id: 12, title: null } }));
    expect(text()).toContain('Élément hors de vos droits');
    expect(el().querySelector('a[href*="dossiers"]')).toBeNull();
  });

  it('introuvable, puis une autre réunion sur la même page', () => {
    open(view());
    params.next(convertToParamMap({ id: '8' }));
    http.expectOne('/api/v1/meetings/8').flush({ detail: 'MEETING_NOT_FOUND: x' }, { status: 404, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Réunion introuvable');
    expect(text()).not.toContain('Revue des mandats');
  });

  it('module coupé : un message, aucun appel', () => {
    open(null, false);
    expect(text()).toContain('Atlas Meeting n’est pas activé');
  });

  it('visio prête et invité : l’entrée est sur la page, avec le code', () => {
    open(view({ canEnter: true, myReply: 'ACCEPTED' }, { videoReady: true, joinCode: 'K7PM-4XQD' }));
    expect(names()).toEqual(expect.arrayContaining(['Micro', 'Caméra', 'Entrer dans la réunion']));
    expect(text()).toContain('K7PM-4XQD');
  });

  it.each([[{ status: 'ENDED' }, { videoReady: true }], [{ status: 'CANCELLED' }, { videoReady: true }], [{}, { videoReady: false }]])('pas d’entrée : %o %o', (summary, p) => {
    open(view(summary, p));
    expect(names()).not.toContain('Entrer dans la réunion');
  });

  it('direction non invitée : lit et modifie, sans entrée', () => {
    open(view({ myReply: null, canEdit: true }, { videoReady: true }));
    expect(names()).not.toContain('Entrer dans la réunion');
    expect(text()).toContain('Vous n’êtes pas invité à cette réunion');
  });

  it('page ouverte trop tôt : la salle s’ouvre à l’heure sans recharger', async () => {
    vi.useFakeTimers({ now: new Date('2030-01-07T09:15:00') });
    try {
      open(view({}, { videoReady: true }));
      await vi.advanceTimersByTimeAsync(4 * 60_000);
      http.expectNone('/api/v1/meetings/7');
      await vi.advanceTimersByTimeAsync(61_000);
      http.expectOne('/api/v1/meetings/7').flush(view({ canEnter: true }, { videoReady: true }));
      f.detectChanges();
      expect(text()).not.toContain('La salle ouvre 10 minutes avant le début.');
      await vi.advanceTimersByTimeAsync(120_000);
      http.expectNone('/api/v1/meetings/7');
    } finally {
      f.destroy();
      vi.useRealTimers();
    }
  });
});
