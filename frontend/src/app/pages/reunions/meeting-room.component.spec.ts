import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import { DsDialogService, DsToastService } from '../../design-system';
import { ACCESS, FakeRoom, FakeTrack, browserMedia, fakeLiveKit, flush } from '../../services/meeting-call.fixture';
import { LIVEKIT, MeetingCallService } from '../../services/meeting-call.service';
import { MeetingLeaveDialogComponent } from './meeting-leave-dialog.component';
import { MeetingRoomComponent } from './meeting-room.component';

const view = (p = {}, summary = {}) => ({
  meeting: {
    id: 7, title: 'Point du lundi', startTime: '2030-01-07T09:30:00', endTime: '2030-01-07T10:15:00', status: 'LIVE',
    hostId: 'omar', hostName: 'Omar', participantCount: 3, myReply: 'ACCEPTED', canEdit: false, canEnter: true, ...summary,
  },
  joinCode: null,
  participants: [{ id: 1, userId: 'moi', name: 'Moi' }, { id: 2, userId: 'omar', name: 'Omar Bennani' }].map((x) => ({ ...x, reply: 'ACCEPTED', attendance: null })),
  agenda: [], decisions: [], actions: [], link: null, canNote: true, videoReady: true, ...p,
});

describe('MeetingRoomComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<MeetingRoomComponent>;
  let call: MeetingCallService;
  let navigate: ReturnType<typeof vi.fn>;
  const dialog = { open: vi.fn() };
  const toast = { info: vi.fn(), error: vi.fn(), success: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const button = (name: string) => [...el().querySelectorAll('ds-call-control button, ds-button button')].find((b) => b.textContent!.trim() === name) as HTMLButtonElement | undefined;
  const press = async (name: string) => { button(name)!.click(); await flush(); f.detectChanges(); };
  const closes = (result: unknown) => dialog.open.mockReturnValue({ closed: of(result) });
  const settle = async () => { await flush(); f.detectChanges(); };

  async function open(body: unknown = view(), prepared = true, choice = { mic: false, camera: false }) {
    vi.clearAllMocks();
    browserMedia({ getDisplayMedia: () => undefined });
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: LIVEKIT, useValue: async () => fakeLiveKit },
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toast },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: '7' }) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    call = TestBed.inject(MeetingCallService);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true) as never;
    if (prepared) call.prepare(7, ACCESS);
    call.wanted.set(choice);
    f = TestBed.createComponent(MeetingRoomComponent);
    f.detectChanges();
    if (!prepared) return;
    await settle();
    http.expectOne('/api/v1/meetings/7').flush(body as object);
    await settle();
  }
  afterEach(() => { f.destroy(); http.verify(); browserMedia(null); vi.useRealTimers(); });

  it('ouverte directement : retour à l’entrée, sans rien connecter', async () => {
    const before = FakeRoom.last;
    await open(null, false);
    expect(navigate).toHaveBeenCalledWith(['/pro/reunions', 7], { replaceUrl: true });
    expect(FakeRoom.last).toBe(before);
  });

  it('seul : le dit ; quelqu’un arrive : l’avis part et la vignette porte son nom', async () => {
    await open();
    expect(text()).toContain('Vous êtes seul pour l’instant. Les invités ont été prévenus.');
    FakeRoom.last.join('p2');
    f.detectChanges();
    expect(text()).not.toContain('Vous êtes seul');
    expect(text()).toContain('2 présents');
    expect(el().querySelectorAll('ds-participant-tile')).toHaveLength(2);
    expect(text()).toContain('Omar Bennani');
  });

  it('micro, caméra et main sont des bascules qui disent leur état', async () => {
    await open();
    for (const name of ['Micro', 'Caméra', 'Main']) {
      expect(button(name)!.getAttribute('aria-pressed')).toBe('false');
      await press(name);
      expect(button(name)!.getAttribute('aria-pressed')).toBe('true');
    }
    expect(text()).toContain('Vous levez la main');
  });

  it('coupure : l’avis s’affiche puis s’en va, et les notes sont relues', async () => {
    await open();
    FakeRoom.last.emit('reconnecting');
    f.detectChanges();
    expect(el().querySelector('[slot="notice"] [role="status"]')!.textContent).toContain('Connexion perdue. Nous essayons de vous reconnecter…');
    FakeRoom.last.emit('reconnected');
    f.detectChanges();
    expect(text()).not.toContain('Connexion perdue');
    http.expectOne('/api/v1/meetings/7').flush(view());
  });

  it('partage : avertit d’abord, et n’envoie rien si on renonce', async () => {
    await open();
    closes(false);
    await press('Partager');
    expect(dialog.open.mock.calls[0][0]).toBe(ConfirmDeleteDialogComponent);
    expect(dialog.open.mock.calls[0][1].data.message).toBe('Vos collègues verront tout ce que vous partagez, même ce qu’ils n’ont pas le droit d’ouvrir dans Atlas.');
    expect(FakeRoom.last.localParticipant.createScreenTracks).not.toHaveBeenCalled();
    closes(true);
    await press('Partager');
    expect(FakeRoom.last.localParticipant.createScreenTracks).toHaveBeenCalled();
    expect(text()).toContain('Vous partagez votre écran');
    await press('Partager');
    expect(FakeRoom.last.localParticipant.setScreenShareEnabled).toHaveBeenLastCalledWith(false);
  });

  it('un autre partage déjà : refusé avec son nom, son écran est montré', async () => {
    await open();
    const omar = FakeRoom.last.join('p2');
    const screen = new FakeTrack('video');
    omar.isScreenShareEnabled = true;
    omar.tracks['screen_share'] = { track: screen };
    FakeRoom.last.emit('trackSubscribed', screen, {}, omar);
    f.detectChanges();
    expect(screen.attached[0]).toBe(el().querySelector('[slot="shared"] video'));
    await press('Partager');
    expect(dialog.open).not.toHaveBeenCalled();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Omar Bennani partage déjà');
    omar.isScreenShareEnabled = false;
    omar.tracks['screen_share'] = undefined as never;
    FakeRoom.last.emit('trackUnpublished');
    f.detectChanges();
    expect(screen.detach).toHaveBeenCalled();
  });

  it('navigateur sans partage d’écran : le bouton manque', async () => {
    await open();
    f.destroy();
    browserMedia({});
    call.prepare(7, ACCESS);
    f = TestBed.createComponent(MeetingRoomComponent);
    f.detectChanges();
    await settle();
    http.expectOne('/api/v1/meetings/7').flush(view());
    f.detectChanges();
    expect(button('Partager')).toBeUndefined();
  });

  it('élément présenté par un autre : chacun le lit avec ses droits', async () => {
    await open();
    FakeRoom.last.join('p2').attributes = { present: 'DOSSIER:4' };
    FakeRoom.last.emit('participantAttributesChanged');
    f.detectChanges();
    http.expectOne('/api/v1/dossiers/4').flush(null, { status: 404, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Élément hors de vos droits');
  });

  it('un invité quitte seul : jamais « Terminer pour tous »', async () => {
    await open();
    closes('leave');
    await press('Quitter');
    expect(dialog.open.mock.calls[0][0]).toBe(MeetingLeaveDialogComponent);
    expect(dialog.open.mock.calls[0][1].data).toEqual({ canEnd: false });
    expect(FakeRoom.last.disconnect).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith(['/pro/reunions']);
  });

  it('l’hôte termine pour tous et arrive au compte rendu ; un refus le garde dans la salle', async () => {
    await open(view({}, { canEdit: true }));
    closes('end');
    await press('Quitter');
    expect(dialog.open.mock.calls[0][1].data).toEqual({ canEnd: true });
    http.expectOne('/api/v1/meetings/7/end').flush({ detail: 'MEETING_NOT_STARTED: cette réunion n’a pas commencé.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Cette réunion n’a pas commencé.');
    expect(FakeRoom.last.disconnect).not.toHaveBeenCalled();
    await press('Quitter');
    http.expectOne('/api/v1/meetings/7/end').flush(view());
    expect(FakeRoom.last.disconnect).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith(['/pro/reunions', 7, 'compte-rendu']);
  });

  it('terminée par l’hôte pendant ma réponse à ma propre fin : une seule page s’ouvre', async () => {
    await open(view({}, { canEdit: true }));
    closes('end');
    await press('Quitter');
    // La salle se ferme avant la réponse du serveur.
    FakeRoom.last.emit('disconnected', 5);
    f.detectChanges();
    http.expectOne('/api/v1/meetings/7/end').flush(view());
    expect(navigate.mock.calls).toEqual([[['/pro/reunions', 7, 'compte-rendu']]]);
  });

  it('salle fermée par quelqu’un d’autre : retour à la réunion', async () => {
    await open();
    FakeRoom.last.emit('disconnected', 5);
    f.detectChanges();
    expect(navigate).toHaveBeenCalledWith(['/pro/reunions', 7]);
    expect(toast.info).toHaveBeenCalledWith('La salle est fermée.');
  });

  it.each([[2, 'Vous avez rejoint la réunion dans un autre onglet.'], [4, 'Vous n’êtes plus dans cette réunion.'], [0, 'La connexion à la salle est perdue.'], [1, 'La connexion à la salle est perdue.']])('sortie %s : %s', async (reason, sentence) => {
    await open();
    FakeRoom.last.emit('disconnected', reason);
    f.detectChanges();
    expect(text()).toContain(sentence);
    expect(el().querySelector('[role="alert"]')!.textContent).toContain(sentence);
    expect(navigate).not.toHaveBeenCalled();
    await press('Revenir à l’entrée');
    expect(navigate).toHaveBeenCalledWith(['/pro/reunions', 7]);
  });

  it('pas encore inscrit comme présent : relit jusqu’à pouvoir noter', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    await open(view({ canNote: false }));
    await vi.advanceTimersByTimeAsync(2100);
    http.expectOne('/api/v1/meetings/7').flush(view({ canNote: true }));
    await vi.advanceTimersByTimeAsync(5000);
    http.expectNone('/api/v1/meetings/7');
  });

  it('présence enregistrée tard, ou lecture en panne : la salle finit par se relire seule', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    await open(view({ canNote: false }));
    for (let i = 0; i < 8; i++) {
      await vi.advanceTimersByTimeAsync(2100);
      http.expectOne('/api/v1/meetings/7').flush('x', { status: 503, statusText: 'x' });
    }
    await vi.advanceTimersByTimeAsync(5000);
    http.expectNone('/api/v1/meetings/7');
    await vi.advanceTimersByTimeAsync(26_000);
    http.expectOne('/api/v1/meetings/7').flush(view());
    f.detectChanges();
    expect(text()).not.toContain('Vous pourrez noter');
  });

  it('première lecture en panne : le dit et propose de réessayer', async () => {
    await open(view());
    f.componentInstance.view.set(null);
    f.componentInstance.again.next();
    http.expectOne('/api/v1/meetings/7').flush('x', { status: 503, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Le suivi n’a pas pu être chargé.');
    await press('Réessayer');
    http.expectOne('/api/v1/meetings/7').flush(view());
    f.detectChanges();
    expect(text()).toContain('Nouvelle décision');
  });

  const write = async (id: string, value: string) => {
    const field = el().querySelector<HTMLInputElement>(`#${id}`)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    await settle();
  };

  it('une relecture partie avant ma décision ne l’efface pas', async () => {
    await open();
    await write('mr-decision', 'On garde le samedi');
    await press('Noter');
    FakeRoom.last.receive('notes', '', FakeRoom.last.join('p2'));
    f.detectChanges();
    const old = http.expectOne('/api/v1/meetings/7');
    const saved = { id: 5, text: 'On garde le samedi' };
    http.expectOne('/api/v1/meetings/7/decisions').flush(saved);
    expect(old.cancelled).toBe(true);
    f.detectChanges();
    expect(text()).toContain('On garde le samedi');
    http.expectOne('/api/v1/meetings/7').flush(view({ decisions: [saved] }));
  });

  it('changer d’onglet ou fermer le panneau garde ce qui est écrit', async () => {
    await open();
    await write('mr-action', 'Rappeler le notaire');
    el().querySelector<HTMLElement>('[data-tab="discussion"]')!.click();
    await settle();
    await write('mp-message', 'Une minute');
    await press('Suivi');
    await press('Suivi');
    expect(el().querySelector<HTMLInputElement>('#mp-message')!.value).toBe('Une minute');
    el().querySelector<HTMLElement>('[data-tab="suivi"]')!.click();
    await settle();
    expect(el().querySelector<HTMLInputElement>('#mr-action')!.value).toBe('Rappeler le notaire');
    expect(el().querySelector('#mr-action')!.closest('[hidden]')).toBeNull();
  });

  it('un autre a commencé pendant mon choix d’écran, ou en même temps : la raison s’affiche', async () => {
    await open();
    closes(true);
    FakeRoom.last.localParticipant.createScreenTracks.mockImplementationOnce(async () => {
      const omar = FakeRoom.last.join('p2');
      omar.isScreenShareEnabled = true;
      FakeRoom.last.emit('trackPublished');
      return [new FakeTrack('video', 'screen_share')];
    });
    await press('Partager');
    expect(text()).toContain('Omar Bennani partage déjà.');
    f.componentInstance.refusal.set(null);
    call.displaced.update((n) => n + 1);
    f.detectChanges();
    expect(text()).toContain('Omar Bennani partage déjà.');
  });

  it('invité ajouté après mon entrée : Atlas donne son nom', async () => {
    await open();
    FakeRoom.last.join('p9');
    f.detectChanges();
    const people = [...view().participants, { id: 9, userId: 'n', name: 'Nadia', reply: 'PENDING', attendance: null }];
    http.expectOne('/api/v1/meetings/7').flush(view({ participants: people }));
    f.detectChanges();
    expect(text()).toContain('Nadia');
  });

  it('micro coupé par l’hôte : la personne est prévenue', async () => {
    await open(view(), true, { mic: true, camera: false });
    FakeRoom.last.localParticipant.isMicrophoneEnabled = false;
    FakeRoom.last.emit('trackMuted', { source: 'microphone' }, FakeRoom.last.localParticipant);
    f.detectChanges();
    expect(toast.info).toHaveBeenCalledWith('Votre micro a été coupé. Vous pouvez le rouvrir.');
  });

  it('message reçu panneau fermé : annoncé ; panneau ouvert ailleurs : compté', async () => {
    await open();
    const omar = FakeRoom.last.join('p2');
    if (button('Suivi')!.getAttribute('aria-pressed') === 'true') await press('Suivi');
    FakeRoom.last.receive('chat', 'Bonjour', omar);
    f.detectChanges();
    expect(toast.info).toHaveBeenCalledWith('Nouveau message de Omar Bennani');
    await press('Suivi');
    expect(el().querySelector('[data-tab="discussion"] .ds-tabs__badge')!.textContent).toBe('1');
    el().querySelector<HTMLElement>('[data-tab="discussion"]')!.click();
    f.detectChanges();
    expect(el().querySelector('[data-tab="discussion"] .ds-tabs__badge')).toBeNull();
  });

  it('partir de l’écran coupe la salle', async () => {
    await open();
    f.destroy();
    expect(FakeRoom.last.disconnect).toHaveBeenCalled();
    expect(call.state()).toBe('idle');
  });
});
