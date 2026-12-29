import { vi } from 'vitest';

type Handler = (...args: unknown[]) => void;

/** Participant LiveKit réduit à ce que lit `MeetingCallService`. */
export class FakePerson {
  isSpeaking = false;
  isMicrophoneEnabled = false;
  isCameraEnabled = false;
  isScreenShareEnabled = false;
  attributes: Record<string, string> = {};
  readonly tracks: Record<string, { track: FakeTrack }> = {};
  constructor(readonly identity: string, readonly isLocal = false) {}
  getTrackPublication(source: string) { return this.tracks[source]; }
}

export class FakeTrack {
  readonly attached: HTMLElement[] = [];
  constructor(readonly kind: 'audio' | 'video', readonly source = '') {}
  stop = vi.fn();
  attach = vi.fn((el?: HTMLElement) => {
    const target = el ?? document.createElement(this.kind);
    this.attached.push(target);
    return target;
  });
  detach = vi.fn((el?: HTMLElement) => (el ? [el] : this.attached));
}

/** Faux `Room` : les actions locales changent l'état comme le ferait le vrai, `emit` joue le serveur. */
export class FakeRoom {
  static last: FakeRoom;
  static refuse: Error | null = null;
  static refuseMic: Error | null = null;
  readonly handlers = new Map<string, Handler[]>();
  readonly remoteParticipants = new Map<string, FakePerson>();
  canPlaybackAudio = true;
  readonly localParticipant = Object.assign(new FakePerson('p1', true), {
    setMicrophoneEnabled: vi.fn(async (on: boolean) => { if (FakeRoom.refuseMic) throw FakeRoom.refuseMic; this.localParticipant.isMicrophoneEnabled = on; }),
    setCameraEnabled: vi.fn(async (on: boolean) => { this.localParticipant.isCameraEnabled = on; }),
    createTracks: vi.fn(async () => [new FakeTrack('video', 'camera')]),
    createScreenTracks: vi.fn(async () => [new FakeTrack('video', 'screen_share')]),
    publishTrack: vi.fn(async (track: FakeTrack) => {
      this.localParticipant.tracks[track.source] = { track };
      if (track.source === 'camera') this.localParticipant.isCameraEnabled = true;
      else this.localParticipant.isScreenShareEnabled = true;
    }),
    setScreenShareEnabled: vi.fn(async (on: boolean) => { this.localParticipant.isScreenShareEnabled = on; }),
    setAttributes: vi.fn(async (a: Record<string, string>) => { Object.assign(this.localParticipant.attributes, a); }),
    publishData: vi.fn(async () => undefined),
  });
  connect = vi.fn(async () => { if (FakeRoom.refuse) throw FakeRoom.refuse; });
  disconnect = vi.fn(async () => undefined);
  startAudio = vi.fn(async () => { this.canPlaybackAudio = true; });
  constructor() { FakeRoom.last = this; }
  on(event: string, handler: Handler) {
    this.handlers.set(event, [...(this.handlers.get(event) ?? []), handler]);
    return this;
  }
  emit(event: string, ...args: unknown[]) { this.handlers.get(event)?.forEach((h) => h(...args)); }
  join(identity: string): FakePerson {
    const p = new FakePerson(identity);
    this.remoteParticipants.set(identity, p);
    this.emit('participantConnected', p);
    return p;
  }
  leaves(identity: string) {
    const p = this.remoteParticipants.get(identity);
    this.remoteParticipants.delete(identity);
    this.emit('participantDisconnected', p);
  }
  receive(topic: string, body: string, from?: FakePerson) {
    this.emit('dataReceived', new TextEncoder().encode(body), from, 0, topic, undefined, from?.identity);
  }
  /** Message d'une personne que la salle n'a pas encore présentée. */
  receiveEarly(topic: string, body: string, identity: string) {
    this.emit('dataReceived', new TextEncoder().encode(body), undefined, 0, topic, undefined, identity);
  }
}

/** Mêmes valeurs que `livekit-client` 2.26.3. */
export const fakeLiveKit = {
  Room: FakeRoom,
  RoomEvent: {
    Connected: 'connected', Reconnecting: 'reconnecting', SignalReconnecting: 'signalReconnecting', Reconnected: 'reconnected', Disconnected: 'disconnected',
    ParticipantConnected: 'participantConnected', ParticipantDisconnected: 'participantDisconnected',
    TrackSubscribed: 'trackSubscribed', TrackUnsubscribed: 'trackUnsubscribed', TrackMuted: 'trackMuted', TrackUnmuted: 'trackUnmuted',
    TrackPublished: 'trackPublished', TrackUnpublished: 'trackUnpublished', LocalTrackPublished: 'localTrackPublished', LocalTrackUnpublished: 'localTrackUnpublished',
    ActiveSpeakersChanged: 'activeSpeakersChanged', ParticipantAttributesChanged: 'participantAttributesChanged',
    AudioPlaybackStatusChanged: 'audioPlaybackChanged', DataReceived: 'dataReceived',
  },
  DisconnectReason: { UNKNOWN_REASON: 0, CLIENT_INITIATED: 1, DUPLICATE_IDENTITY: 2, SERVER_SHUTDOWN: 3, PARTICIPANT_REMOVED: 4, ROOM_DELETED: 5, ROOM_CLOSED: 10 },
  Track: { Source: { Camera: 'camera', Microphone: 'microphone', ScreenShare: 'screen_share' }, Kind: { Audio: 'audio', Video: 'video' } },
};

export const ACCESS = { url: 'wss://visio.test', token: 'jeton', participants: [{ id: 1, name: 'Moi' }, { id: 2, name: 'Omar Bennani' }, { id: 3, name: 'Salma Idrissi' }] };
/** Remplace micro, caméra et partage du navigateur ; `null` rend l'état d'origine. */
export function browserMedia(devices: object | null): void {
  if (devices) Object.defineProperty(navigator, 'mediaDevices', { configurable: true, value: devices });
  else delete (navigator as { mediaDevices?: unknown }).mediaDevices;
}
export const flush = () => new Promise<void>((r) => setTimeout(r));
