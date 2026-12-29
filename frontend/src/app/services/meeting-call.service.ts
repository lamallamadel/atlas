import { Injectable, InjectionToken, inject, signal } from '@angular/core';
import type { DisconnectReason, LocalTrack, Participant, Room, Track } from 'livekit-client';
import type { MeetingLinkKind, RoomAccess } from './meetings-api.service';

type LiveKit = typeof import('livekit-client');

/** Chargée à l'entrée dans une réunion seulement (EX-MTG-053) ; remplacée dans les tests. */
export const LIVEKIT = new InjectionToken<() => Promise<LiveKit>>('livekit-client', {
  providedIn: 'root',
  factory: () => () => import('livekit-client'),
});

export type CallState = 'idle' | 'connecting' | 'connected' | 'reconnecting' | 'closed';
export type CallClosed = 'ended' | 'elsewhere' | 'removed' | 'lost';
export type CallDevice = 'mic' | 'camera';
export type CallSource = 'camera' | 'screen';

export interface CallPerson {
  id: number;
  name: string;
  speaking: boolean;
  micOn: boolean;
  cameraOn: boolean;
  handRaised: boolean;
  me: boolean;
}

export interface Presented {
  by: number;
  kind: MeetingLinkKind;
  id: number;
}

export interface ChatLine {
  id: number;
  name: string;
  text: string;
  at: Date;
  mine: boolean;
}

const CHAT_MAX = 1000;
const CHAT_KEPT = 300;

/**
 * La salle de visio vue par l'écran : LiveKit reste derrière ce service. Les noms viennent
 * d'Atlas (numéro de participant), jamais de la visio ; la discussion ne sort pas de la salle.
 */
@Injectable({ providedIn: 'root' })
export class MeetingCallService {
  private readonly load = inject(LIVEKIT);

  readonly state = signal<CallState>('idle');
  readonly closedReason = signal<CallClosed | null>(null);
  readonly people = signal<CallPerson[]>([]);
  readonly presented = signal<Presented | null>(null);
  readonly sharedBy = signal<number | null>(null);
  readonly chat = signal<ChatLine[]>([]);
  /** Monte quand les notes sont à relire. */
  readonly notesChanged = signal(0);
  /** Monte quand l'hôte ou la direction coupe mon micro. */
  readonly mutedByOther = signal(0);
  /** Monte quand mon partage ou ma présentation s'arrête au profit d'un autre, lancé au même instant. */
  readonly displaced = signal(0);
  readonly soundBlocked = signal(false);
  readonly deviceProblem = signal<'denied' | 'missing' | null>(null);

  /** Réglages faits à l'entrée ; coupés au départ, la caméra ne s'ouvre jamais seule. */
  readonly wanted = signal({ mic: false, camera: false });
  readonly previewStream = signal<MediaStream | null>(null);

  private lk: LiveKit | null = null;
  private room: Room | null = null;
  /** Change à chaque entrée et à chaque départ : ce qui arrive en retard est jeté. */
  private run = 0;
  private previewRun = 0;
  private names = new Map<number, string>();
  private micAsked = false;
  private lines = 0;
  /** Mon partage est en train de céder la place : à ne dire qu'une fois. */
  private yielding = false;
  private readonly sounds = new Set<HTMLElement>();
  private readonly tracks = signal<Record<string, Track>>({});
  /** Micro, caméra et écran captés par cette salle : arrêtés au départ, même si LiveKit les a perdus de vue. */
  private readonly captured = new Set<LocalTrack>();
  private readonly asking = new Set<'camera' | 'screen'>();
  private entry: { meetingId: number; access: RoomAccess } | null = null;

  // ── Entrée ─────────────────────────────────────────────────────

  prepare(meetingId: number, access: RoomAccess): void {
    this.entry = { meetingId, access };
  }

  /** Sert une fois : recharger la salle ou y revenir ramène à l'entrée. */
  take(meetingId: number): RoomAccess | null {
    const entry = this.entry;
    this.entry = null;
    return entry?.meetingId === meetingId ? entry.access : null;
  }

  async preview(device: CallDevice, on: boolean): Promise<void> {
    const run = this.previewRun;
    this.deviceProblem.set(null);
    if (!on) {
      this.wanted.update((w) => ({ ...w, [device]: false }));
      if (device === 'camera') this.closeStream();
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia(device === 'camera' ? { video: true } : { audio: true });
      if (run !== this.previewRun) return stop(stream);
      if (device === 'camera') {
        this.closeStream();
        this.previewStream.set(stream);
      } else stop(stream); // L'autorisation est donnée ; le micro s'ouvre en entrant.
      this.wanted.update((w) => ({ ...w, [device]: true }));
    } catch (e) {
      if (run === this.previewRun) this.deviceProblem.set(problemOf(e));
    }
  }

  stopPreview(): void {
    this.previewRun++;
    this.closeStream();
  }

  private closeStream(): void {
    const stream = this.previewStream();
    if (stream) stop(stream);
    this.previewStream.set(null);
  }

  // ── Salle ──────────────────────────────────────────────────────

  async connect(access: RoomAccess, choice: { mic: boolean; camera: boolean }): Promise<void> {
    this.leave();
    const run = this.run;
    this.names = new Map(access.participants.map((p) => [p.id, p.name]));
    this.closedReason.set(null);
    this.deviceProblem.set(null);
    this.state.set('connecting');
    let room: Room | null = null;
    try {
      const lk = await this.load();
      if (run !== this.run) return;
      this.lk = lk;
      room = this.room = this.listen(lk, new lk.Room({ adaptiveStream: true, dynacast: true }), run);
      await room.connect(access.url, access.token);
    } catch {
      if (run === this.run) {
        void room?.disconnect();
        this.close('lost');
      }
      return;
    }
    if (run !== this.run) return void room.disconnect();
    this.state.set('connected');
    this.refresh();
    if (choice.mic) await this.setMic(true);
    if (choice.camera && run === this.run) {
      const refused = this.deviceProblem();
      await this.setCamera(true);
      if (refused && run === this.run) this.deviceProblem.set(refused);
    }
  }

  leave(): void {
    this.run++;
    const room = this.room;
    this.forget();
    this.chat.set([]);
    this.state.set('idle');
    this.closedReason.set(null);
    this.deviceProblem.set(null);
    // Coupe aussi micro, caméra et partage.
    void room?.disconnect();
  }

  /** Noms relus dans Atlas : quelqu'un a pu être invité après mon entrée. */
  rename(participants: { id: number; name: string }[]): void {
    participants.forEach((p) => this.names.set(p.id, p.name));
    this.refresh();
  }

  async setMic(on: boolean): Promise<void> {
    this.micAsked = on;
    if (!(await this.device((room) => room.localParticipant.setMicrophoneEnabled(on)))) this.micAsked = false;
  }

  async setCamera(on: boolean): Promise<void> {
    await this.device((room) => {
      const me = room.localParticipant;
      if (!on || me.getTrackPublication(this.lk!.Track.Source.Camera)) return me.setCameraEnabled(on);
      return this.capture(room, 'camera', () => me.createTracks({ video: true }));
    });
  }

  async raiseHand(up: boolean): Promise<void> {
    await this.attribute({ hand: up ? '1' : '' });
  }

  /** Nom de la personne qui partage ou présente déjà ; `null` : la place est libre, ou à moi. */
  busyWith(): string | null {
    const by = this.sharedBy() ?? this.presented()?.by;
    return this.people().find((p) => p.id === by && !p.me)?.name ?? null;
  }

  /** `false` : quelqu'un d'autre partage déjà, ou la fenêtre du navigateur a été fermée. */
  async shareScreen(on: boolean): Promise<boolean> {
    const room = this.room;
    if (!room || (on && this.busyWith())) return false;
    try {
      if (!on) await room.localParticipant.setScreenShareEnabled(false);
      else if (!(await this.capture(room, 'screen', () => room.localParticipant.createScreenTracks()))) return false;
      if (room === this.room) this.refresh();
      return room === this.room;
    } catch {
      return false;
    }
  }

  /** N'envoie que la sorte et le numéro : chacun ouvre l'élément avec ses droits. */
  async present(kind: MeetingLinkKind, id: number): Promise<boolean> {
    if (this.busyWith()) return false;
    if (this.sharedBy() !== null) await this.shareScreen(false);
    return this.attribute({ present: `${kind}:${id}` });
  }

  async stopPresenting(): Promise<void> {
    if (this.room?.localParticipant.attributes['present']) await this.attribute({ present: '' });
  }

  /** `false` : le message n'est pas parti. */
  async say(text: string): Promise<boolean> {
    const clean = text.trim().slice(0, CHAT_MAX);
    if (!clean || !(await this.send('chat', clean))) return false;
    const me = this.people().find((p) => p.me);
    this.addLine(me?.name ?? '', clean, true);
    return true;
  }

  async announceNotes(): Promise<void> {
    await this.send('notes', '');
  }

  async startSound(): Promise<void> {
    await this.room?.startAudio().catch(() => undefined);
    this.soundBlocked.set(!!this.room && !this.room.canPlaybackAudio);
  }

  /** Image d'une personne ; à lire dans un calcul ou un effet, elle suit la salle. */
  track(personId: number, source: CallSource): Track | null {
    return this.tracks()[`${personId}/${source}`] ?? null;
  }

  // ── Interne ────────────────────────────────────────────────────

  /**
   * Capte puis envoie. Le navigateur peut répondre longtemps après : si l'on est parti, ou si
   * quelqu'un partage déjà, ce qui vient d'être capté est rendu sans être envoyé.
   */
  private async capture(room: Room, what: 'camera' | 'screen', ask: () => Promise<LocalTrack[]>): Promise<boolean> {
    if (this.asking.has(what)) return false;
    this.asking.add(what);
    let tracks: LocalTrack[] = [];
    try {
      tracks = await ask();
      const kept = () => room === this.room && !(what === 'screen' && this.busyWith());
      if (kept() && what === 'screen') await this.stopPresenting();
      if (!kept()) {
        tracks.forEach((t) => t.stop());
        return false;
      }
      tracks.forEach((t) => this.captured.add(t));
      await Promise.all(tracks.map((t) => room.localParticipant.publishTrack(t)));
      return true;
    } catch (e) {
      tracks.forEach((t) => t.stop());
      throw e;
    } finally {
      if (room === this.room) this.asking.delete(what);
    }
  }

  private listen(lk: LiveKit, room: Room, run: number): Room {
    const { RoomEvent } = lk;
    const live = <A extends unknown[]>(then: (...args: A) => void) => (...args: A) => { if (run === this.run) then(...args); };
    const refresh = live(() => this.refresh());
    const cut = live(() => { if (this.state() === 'connected') this.state.set('reconnecting'); });
    for (const event of [
      RoomEvent.ParticipantConnected, RoomEvent.ParticipantDisconnected, RoomEvent.TrackPublished, RoomEvent.TrackUnpublished, RoomEvent.TrackUnmuted,
      RoomEvent.LocalTrackUnpublished, RoomEvent.ActiveSpeakersChanged, RoomEvent.ParticipantAttributesChanged,
    ] as const) room.on(event, refresh);
    return room
      .on(RoomEvent.LocalTrackPublished, live((publication) => {
        if (publication.track) this.captured.add(publication.track);
        this.refresh();
      }))
      .on(RoomEvent.TrackMuted, live((publication, person) => {
        if (person.isLocal && publication.source === lk.Track.Source.Microphone && this.micAsked) {
          this.micAsked = false;
          this.mutedByOther.update((n) => n + 1);
        }
        this.refresh();
      }))
      .on(RoomEvent.TrackSubscribed, live((track) => {
        if (track.kind === lk.Track.Kind.Audio) {
          const sound = track.attach();
          this.sounds.add(sound);
          document.body.append(sound);
        }
        this.refresh();
      }))
      .on(RoomEvent.TrackUnsubscribed, live((track) => {
        if (track.kind === lk.Track.Kind.Audio) track.detach().forEach((sound) => { sound.remove(); this.sounds.delete(sound); });
        this.refresh();
      }))
      .on(RoomEvent.AudioPlaybackStatusChanged, live(() => this.soundBlocked.set(!room.canPlaybackAudio)))
      .on(RoomEvent.SignalReconnecting, cut)
      .on(RoomEvent.Reconnecting, cut)
      .on(RoomEvent.Reconnected, live(() => {
        this.state.set('connected');
        this.refresh();
        // Des notes ont pu passer pendant la coupure.
        this.notesChanged.update((n) => n + 1);
      }))
      .on(RoomEvent.Disconnected, live((reason) => this.close(closedBy(lk, reason))))
      .on(RoomEvent.DataReceived, live((bytes, person, _kind, topic, _encryption, identity) => {
        // `person` manque quand le message arrive avant la présentation de son auteur.
        const id = numberOf({ identity: person?.identity ?? identity ?? '' });
        if (!id) return;
        if (topic === 'notes') this.notesChanged.update((n) => n + 1);
        if (topic === 'chat') this.addLine(this.nameOf(id), new TextDecoder().decode(bytes).slice(0, CHAT_MAX), false);
      }));
  }

  /** Relit toute la salle : une seule source, quel que soit l'événement. */
  private refresh(): void {
    const room = this.room;
    const source = this.lk?.Track.Source;
    if (!room || !source || !['connected', 'reconnecting'].includes(this.state())) return;
    const people: CallPerson[] = [];
    const tracks: Record<string, Track> = {};
    const stage: { id: number; shares: boolean; presents: Presented | null; me: boolean }[] = [];
    for (const p of [room.localParticipant, ...room.remoteParticipants.values()] as Participant[]) {
      const id = numberOf(p);
      if (!id) continue;
      people.push({
        id, name: this.nameOf(id), speaking: p.isSpeaking, micOn: p.isMicrophoneEnabled, cameraOn: p.isCameraEnabled, handRaised: p.attributes['hand'] === '1', me: p.isLocal,
      });
      const camera = p.getTrackPublication(source.Camera)?.track;
      const screen = p.getTrackPublication(source.ScreenShare)?.track;
      if (camera) tracks[`${id}/camera`] = camera;
      if (screen) tracks[`${id}/screen`] = screen;
      const presents = presentedBy(id, p.attributes['present']);
      if (p.isScreenShareEnabled || presents) stage.push({ id, shares: p.isScreenShareEnabled, presents, me: p.isLocal });
    }
    // Lancés au même instant par deux personnes : tout le monde retient la même.
    const first = stage.sort((a, b) => a.id - b.id)[0];
    this.people.set(people);
    this.tracks.set(tracks);
    this.sharedBy.set(first?.shares ? first.id : null);
    this.presented.set(first && !first.shares ? first.presents : null);
    const mine = stage.find((s) => s.me);
    if (mine && mine !== first) {
      if (!this.yielding) this.displaced.update((n) => n + 1);
      this.yielding = true;
      if (mine.shares) void this.shareScreen(false);
      if (mine.presents) void this.stopPresenting();
    } else this.yielding = false;
  }

  private async device(change: (room: Room) => Promise<unknown>): Promise<boolean> {
    const room = this.room;
    if (!room) return false;
    this.deviceProblem.set(null);
    try {
      await change(room);
      return true;
    } catch (e) {
      if (room === this.room) this.deviceProblem.set(problemOf(e));
      return false;
    } finally {
      if (room === this.room) this.refresh();
    }
  }

  private async attribute(attributes: Record<string, string>): Promise<boolean> {
    const room = this.room;
    try {
      await room?.localParticipant.setAttributes(attributes);
    } catch {
      return false;
    }
    if (room === this.room) this.refresh();
    return !!room;
  }

  private async send(topic: 'chat' | 'notes', text: string): Promise<boolean> {
    try {
      await this.room?.localParticipant.publishData(new TextEncoder().encode(text), { reliable: true, topic });
      return !!this.room;
    } catch {
      return false;
    }
  }

  private addLine(name: string, text: string, mine: boolean): void {
    this.chat.update((all) => [...all, { id: ++this.lines, name, text, at: new Date(), mine }].slice(-CHAT_KEPT));
  }

  private nameOf(id: number): string {
    return this.names.get(id) ?? 'Participant';
  }

  private close(reason: CallClosed): void {
    this.run++;
    this.forget();
    this.closedReason.set(reason);
    this.state.set('closed');
  }

  private forget(): void {
    this.room = null;
    this.captured.forEach((t) => t.stop());
    this.captured.clear();
    this.asking.clear();
    this.yielding = false;
    this.micAsked = false;
    this.sounds.forEach((s) => s.remove());
    this.sounds.clear();
    this.people.set([]);
    this.tracks.set({});
    this.presented.set(null);
    this.sharedBy.set(null);
    this.soundBlocked.set(false);
  }
}

function stop(stream: MediaStream): void {
  stream.getTracks().forEach((t) => t.stop());
}

function problemOf(e: unknown): 'denied' | 'missing' {
  return ['NotAllowedError', 'SecurityError'].includes((e as Error)?.name) ? 'denied' : 'missing';
}

/** Identité donnée par le backend : `p<numéro du participant>`. */
function numberOf(p: Pick<Participant, 'identity'>): number | null {
  const n = /^p(\d+)$/.exec(p.identity)?.[1];
  return n ? Number(n) : null;
}

function presentedBy(by: number, value: string | undefined): Presented | null {
  const [, kind, id] = /^(ANNONCE|DOSSIER):(\d{1,15})$/.exec(value ?? '') ?? [];
  return kind ? { by, kind: kind as MeetingLinkKind, id: Number(id) } : null;
}

function closedBy(lk: LiveKit, reason: DisconnectReason | undefined): CallClosed {
  const { DisconnectReason: R } = lk;
  switch (reason) {
    case R.DUPLICATE_IDENTITY: return 'elsewhere';
    case R.PARTICIPANT_REMOVED: return 'removed';
    case R.ROOM_DELETED: case R.ROOM_CLOSED: return 'ended';
    // Un départ voulu ne passe pas ici ; LiveKit coupe aussi de lui-même quand le navigateur gèle la page.
    default: return 'lost';
  }
}
