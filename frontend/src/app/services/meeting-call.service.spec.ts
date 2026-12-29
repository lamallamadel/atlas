import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { ACCESS, FakePerson, FakeRoom, FakeTrack, browserMedia, fakeLiveKit, flush } from './meeting-call.fixture';
import { LIVEKIT, MeetingCallService } from './meeting-call.service';

const media = (kinds: string[]) => {
  const tracks = kinds.map((kind) => ({ kind, stop: vi.fn() }));
  return { getTracks: () => tracks, tracks };
};

describe('MeetingCallService', () => {
  let call: MeetingCallService;
  const load = vi.fn(async () => fakeLiveKit);
  const getUserMedia = vi.fn();
  const connect = async (choice = { mic: false, camera: false }) => {
    await call.connect(ACCESS, choice);
    return FakeRoom.last;
  };

  beforeEach(() => {
    vi.clearAllMocks();
    getUserMedia.mockReset();
    FakeRoom.refuse = null;
    FakeRoom.refuseMic = null;
    browserMedia({ getUserMedia });
    TestBed.configureTestingModule({ providers: [{ provide: LIVEKIT, useValue: load }] });
    call = TestBed.inject(MeetingCallService);
  });
  afterEach(() => { call.leave(); browserMedia(null); });

  it('l’aperçu ouvre la caméra seule, sans charger la visio, et s’arrête', async () => {
    const m = media(['video']);
    getUserMedia.mockResolvedValue(m);
    expect(getUserMedia).not.toHaveBeenCalled();
    await call.preview('camera', true);
    expect(getUserMedia).toHaveBeenCalledExactlyOnceWith({ video: true });
    expect(call.wanted()).toEqual({ mic: false, camera: true });
    expect(call.previewStream()).toBe(m);
    expect(load).not.toHaveBeenCalled();
    call.stopPreview();
    expect(m.tracks[0].stop).toHaveBeenCalled();
    expect(call.previewStream()).toBeNull();
  });

  it('caméra accordée après le départ : elle est rendue aussitôt', async () => {
    const m = media(['video']);
    let grant!: (v: unknown) => void;
    getUserMedia.mockReturnValue(new Promise((r) => (grant = r)));
    const asked = call.preview('camera', true);
    call.stopPreview();
    grant(m);
    await asked;
    expect(m.tracks[0].stop).toHaveBeenCalled();
    expect(call.previewStream()).toBeNull();
  });

  it.each([['NotAllowedError', 'denied'], ['NotFoundError', 'missing']])('%s : %s, et rien n’est demandé en entrant', async (name, problem) => {
    getUserMedia.mockRejectedValue(new DOMException('x', name));
    await call.preview('mic', true);
    expect(call.deviceProblem()).toBe(problem);
    expect(call.wanted()).toEqual({ mic: false, camera: false });
  });

  it('se connecte avec le choix fait et nomme chacun par son numéro, jamais par la visio', async () => {
    const room = await connect({ mic: true, camera: false });
    expect(room.connect).toHaveBeenCalledWith('wss://visio.test', 'jeton');
    expect(room.localParticipant.setMicrophoneEnabled).toHaveBeenCalledWith(true);
    expect(room.localParticipant.createTracks).not.toHaveBeenCalled();
    expect(call.state()).toBe('connected');
    Object.assign(room.join('p2'), { name: 'Pirate' });
    room.join('intrus');
    room.join('p9');
    expect(call.people().map((p) => [p.id, p.name, p.me])).toEqual([[1, 'Moi', true], [2, 'Omar Bennani', false], [9, 'Participant', false]]);
    call.rename([{ id: 9, name: 'Nadia' }]);
    expect(call.people()[2].name).toBe('Nadia');
    room.leaves('p2');
    expect(call.people()).toHaveLength(2);
  });

  it('micro refusé en entrant : on est dedans quand même', async () => {
    FakeRoom.refuseMic = new DOMException('x', 'NotAllowedError');
    await connect({ mic: true, camera: true });
    expect(call.state()).toBe('connected');
    expect(call.deviceProblem()).toBe('denied');
    expect(FakeRoom.last.localParticipant.createTracks).toHaveBeenCalledWith({ video: true });
  });

  it('parole, micro, caméra et main suivent la salle', async () => {
    const room = await connect();
    const omar = room.join('p2');
    Object.assign(omar, { isSpeaking: true, isMicrophoneEnabled: true, isCameraEnabled: true, attributes: { hand: '1' } });
    room.emit('activeSpeakersChanged');
    expect(call.people()[1]).toMatchObject({ speaking: true, micOn: true, cameraOn: true, handRaised: true });
    await call.raiseHand(true);
    expect(room.localParticipant.setAttributes).toHaveBeenCalledWith({ hand: '1' });
    expect(call.people()[0].handRaised).toBe(true);
    await call.raiseHand(false);
    expect(room.localParticipant.setAttributes).toHaveBeenLastCalledWith({ hand: '' });
  });

  it('micro coupé par quelqu’un d’autre : la personne l’apprend ; coupé par elle, non', async () => {
    const room = await connect({ mic: true, camera: false });
    await call.setMic(false);
    room.emit('trackMuted', {}, room.localParticipant);
    expect(call.mutedByOther()).toBe(0);
    await call.setMic(true);
    room.localParticipant.isMicrophoneEnabled = false;
    room.emit('trackMuted', { source: 'camera' }, room.localParticipant);
    expect(call.mutedByOther()).toBe(0);
    room.emit('trackMuted', { source: 'microphone' }, room.localParticipant);
    expect(call.mutedByOther()).toBe(1);
    expect(call.people()[0].micOn).toBe(false);
  });

  it('présenter n’envoie que la sorte et le numéro ; une valeur mal formée est ignorée', async () => {
    const room = await connect();
    await call.present('ANNONCE', 12);
    expect(room.localParticipant.setAttributes).toHaveBeenCalledWith({ present: 'ANNONCE:12' });
    expect(call.presented()).toEqual({ by: 1, kind: 'ANNONCE', id: 12 });
    await call.stopPresenting();
    expect(call.presented()).toBeNull();
    const omar = room.join('p2');
    for (const bad of ['ANNONCE:', 'CONTACT:3', 'ANNONCE:1/../2', 'DOSSIER:-4', '{"kind":"ANNONCE"}']) {
      omar.attributes = { present: bad };
      room.emit('participantAttributesChanged');
      expect(call.presented()).toBeNull();
    }
    omar.attributes = { present: 'DOSSIER:4' };
    room.emit('participantAttributesChanged');
    expect(call.presented()).toEqual({ by: 2, kind: 'DOSSIER', id: 4 });
    room.leaves('p2');
    expect(call.presented()).toBeNull();
  });

  it('un seul partage ou une seule présentation à la fois : l’autre est nommé', async () => {
    const room = await connect();
    const omar = room.join('p2');
    omar.isScreenShareEnabled = true;
    room.emit('trackPublished');
    expect(call.sharedBy()).toBe(2);
    expect(call.busyWith()).toBe('Omar Bennani');
    expect(await call.shareScreen(true)).toBe(false);
    expect(await call.present('ANNONCE', 12)).toBe(false);
    expect(room.localParticipant.createScreenTracks).not.toHaveBeenCalled();
    omar.isScreenShareEnabled = false;
    room.emit('trackUnpublished');
    expect(await call.shareScreen(true)).toBe(true);
    expect(call.sharedBy()).toBe(1);
    expect(call.busyWith()).toBeNull();
  });

  it('partage et présentation lancés en même temps par deux personnes : le plus petit numéro reste', async () => {
    await call.connect({ ...ACCESS, participants: ACCESS.participants }, { mic: false, camera: false });
    const room = FakeRoom.last;
    Object.assign(room.localParticipant, { identity: 'p3' });
    await call.shareScreen(true);
    const omar = room.join('p2');
    omar.attributes = { present: 'ANNONCE:12' };
    room.emit('participantAttributesChanged');
    await flush();
    expect(room.localParticipant.setScreenShareEnabled).toHaveBeenLastCalledWith(false);
    expect(call.presented()?.by).toBe(2);
    expect(call.sharedBy()).toBeNull();
    expect(call.displaced()).toBe(1);
  });

  it('écran choisi après que quelqu’un d’autre a commencé : rendu, et l’autre partage reste', async () => {
    const room = await connect();
    let choose!: (t: FakeTrack[]) => void;
    room.localParticipant.createScreenTracks.mockReturnValueOnce(new Promise((r) => (choose = r)));
    const asked = call.shareScreen(true);
    const omar = room.join('p2');
    omar.isScreenShareEnabled = true;
    room.emit('trackPublished');
    const screen = new FakeTrack('video', 'screen_share');
    choose([screen]);
    expect(await asked).toBe(false);
    expect(screen.stop).toHaveBeenCalled();
    expect(room.localParticipant.publishTrack).not.toHaveBeenCalled();
    expect(call.sharedBy()).toBe(2);
  });

  it.each(['camera', 'screen'] as const)('%s accordé après le départ : rendu aussitôt, jamais envoyé', async (what) => {
    const room = await connect();
    let grant!: (t: FakeTrack[]) => void;
    const asks = what === 'camera' ? room.localParticipant.createTracks : room.localParticipant.createScreenTracks;
    asks.mockReturnValueOnce(new Promise((r) => (grant = r)));
    const asked = what === 'camera' ? call.setCamera(true) : call.shareScreen(true);
    await flush();
    room.emit('disconnected', 5);
    const track = new FakeTrack('video', what);
    grant([track]);
    await asked;
    expect(track.stop).toHaveBeenCalled();
    expect(room.localParticipant.publishTrack).not.toHaveBeenCalled();
  });

  it('quitter arrête tout ce qui était capté, même si la visio l’a perdu de vue', async () => {
    const room = await connect({ mic: true, camera: true });
    const mic = new FakeTrack('audio', 'microphone');
    room.emit('localTrackPublished', { track: mic });
    await call.shareScreen(true);
    const { camera, screen_share: screen } = room.localParticipant.tracks;
    call.leave();
    [mic, camera.track, screen.track].forEach((t) => expect(t.stop).toHaveBeenCalled());
  });

  it('deux clics sur Caméra pendant la question du navigateur : une seule demande', async () => {
    const room = await connect();
    await Promise.all([call.setCamera(true), call.setCamera(true)]);
    expect(room.localParticipant.createTracks).toHaveBeenCalledTimes(1);
  });

  it('fenêtre du partage fermée sans choisir : rien ne se passe', async () => {
    const room = await connect();
    room.localParticipant.createScreenTracks.mockRejectedValueOnce(new DOMException('x', 'NotAllowedError'));
    expect(await call.shareScreen(true)).toBe(false);
    expect(call.deviceProblem()).toBeNull();
    expect(call.sharedBy()).toBeNull();
  });

  it('la discussion passe par la salle seulement, coupée à 1 000 caractères, sans auteur inventé', async () => {
    const http = vi.spyOn(globalThis, 'fetch');
    const room = await connect();
    const omar = room.join('p2');
    await call.say('  Bonjour ');
    const [bytes, options] = room.localParticipant.publishData.mock.calls[0] as unknown as [Uint8Array, unknown];
    expect(new TextDecoder().decode(bytes)).toBe('Bonjour');
    expect(options).toEqual({ reliable: true, topic: 'chat' });
    await call.say('   ');
    expect(room.localParticipant.publishData).toHaveBeenCalledTimes(1);
    room.receive('chat', '<b>x</b>' + 'a'.repeat(2000), omar);
    room.receive('chat', 'anonyme');
    room.receive('chat', 'inconnu', new FakePerson('x'));
    expect(call.chat().map((l) => [l.name, l.mine, l.text.length])).toEqual([['Moi', true, 7], ['Omar Bennani', false, 1000]]);
    expect(http).not.toHaveBeenCalled();
  });

  it('message arrivé avant que la salle ait présenté son auteur : gardé, avec son nom', async () => {
    const room = await connect();
    room.receiveEarly('notes', '', 'p2');
    room.receiveEarly('chat', 'Bonjour', 'p2');
    expect(call.notesChanged()).toBe(1);
    expect(call.chat()).toMatchObject([{ name: 'Omar Bennani', text: 'Bonjour' }]);
  });

  it('message non parti : il n’apparaît pas comme envoyé', async () => {
    const room = await connect();
    room.localParticipant.publishData.mockRejectedValueOnce(new Error('x'));
    expect(await call.say('Bonjour')).toBe(false);
    expect(call.chat()).toEqual([]);
  });

  it('« notes » ne porte rien et demande aux autres de relire', async () => {
    const room = await connect();
    await call.announceNotes();
    const [bytes, options] = room.localParticipant.publishData.mock.calls[0] as unknown as [Uint8Array, unknown];
    expect(bytes).toHaveLength(0);
    expect(options).toEqual({ reliable: true, topic: 'notes' });
    room.receive('notes', '', room.join('p2'));
    expect(call.notesChanged()).toBe(1);
  });

  it('coupure : le dit, puis revient et fait relire', async () => {
    const room = await connect();
    room.emit('signalReconnecting');
    expect(call.state()).toBe('reconnecting');
    room.emit('reconnected');
    expect(call.state()).toBe('connected');
    expect(call.notesChanged()).toBe(1);
  });

  it.each([[1, 'lost'], [2, 'elsewhere'], [4, 'removed'], [5, 'ended'], [10, 'ended'], [3, 'lost'], [undefined, 'lost']])('fin de connexion %s : %s', async (reason, expected) => {
    const room = await connect();
    room.emit('disconnected', reason);
    expect(call.state()).toBe('closed');
    expect(call.closedReason()).toBe(expected);
    expect(call.people()).toEqual([]);
  });

  it('salle injoignable : fermée, perdue, sans rien garder ouvert', async () => {
    FakeRoom.refuse = new Error('x');
    const room = await connect({ mic: true, camera: true });
    expect(call.closedReason()).toBe('lost');
    expect(room.localParticipant.createTracks).not.toHaveBeenCalled();
    expect(room.disconnect).toHaveBeenCalled();
  });

  it('partie pendant le chargement de la visio : aucune connexion', async () => {
    const before = FakeRoom.last;
    const entering = call.connect(ACCESS, { mic: true, camera: true });
    call.leave();
    await entering;
    expect(FakeRoom.last).toBe(before);
    expect(call.state()).toBe('idle');
  });

  it('partie pendant la connexion : la salle est quittée et la caméra ne s’ouvre pas', async () => {
    let ok!: () => void;
    load.mockResolvedValueOnce({ ...fakeLiveKit, Room: class extends FakeRoom { override connect = vi.fn(() => new Promise<void>((r) => (ok = r))); } } as typeof fakeLiveKit);
    const slow = call.connect(ACCESS, { mic: true, camera: true });
    await vi.waitFor(() => expect(ok).toBeTruthy());
    const room = FakeRoom.last;
    call.leave();
    ok();
    await slow;
    expect(room.disconnect).toHaveBeenCalled();
    expect(room.localParticipant.createTracks).not.toHaveBeenCalled();
    expect(call.state()).toBe('idle');
  });

  it('le son des autres joue, puis s’enlève ; bloqué par le navigateur, on le dit', async () => {
    const room = await connect();
    const omar = room.join('p2');
    const sound = new FakeTrack('audio');
    room.emit('trackSubscribed', sound, {}, omar);
    expect(sound.attached[0].isConnected).toBe(true);
    room.emit('trackUnsubscribed', sound, {}, omar);
    expect(sound.attached[0].isConnected).toBe(false);
    room.canPlaybackAudio = false;
    room.emit('audioPlaybackChanged');
    expect(call.soundBlocked()).toBe(true);
    await call.startSound();
    expect(call.soundBlocked()).toBe(false);
  });

  it('donne l’image de chacun, et la même tant qu’elle ne change pas', async () => {
    const room = await connect();
    const omar = room.join('p2');
    const image = new FakeTrack('video');
    omar.tracks['camera'] = { track: image };
    room.emit('trackSubscribed', image, {}, omar);
    expect(call.track(2, 'camera')).toBe(image);
    expect(call.track(2, 'screen')).toBeNull();
    expect(call.track(1, 'camera')).toBeNull();
  });

  it('quitter ferme la salle et oublie la discussion', async () => {
    const room = await connect();
    await call.say('Bonjour');
    call.leave();
    expect(room.disconnect).toHaveBeenCalled();
    expect(call.chat()).toEqual([]);
    expect(call.state()).toBe('idle');
    // Une réponse tardive de l'ancienne salle ne change plus rien.
    room.emit('disconnected', 5);
    expect(call.state()).toBe('idle');
  });

  it('l’accès préparé à l’entrée ne sert qu’une fois, et à cette réunion', () => {
    call.prepare(7, ACCESS);
    expect(call.take(8)).toBeNull();
    call.prepare(7, ACCESS);
    expect(call.take(7)).toBe(ACCESS);
    expect(call.take(7)).toBeNull();
  });
});
