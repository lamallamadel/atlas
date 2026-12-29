import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { ACCESS, FakeRoom, fakeLiveKit, flush } from '../../services/meeting-call.fixture';
import { LIVEKIT, MeetingCallService } from '../../services/meeting-call.service';
import { MeetingPanelComponent } from './meeting-panel.component';

const view = (p = {}, summary = {}) => ({
  meeting: {
    id: 7, title: 'Point', startTime: '2030-01-07T09:30:00', endTime: '2030-01-07T10:15:00', status: 'LIVE',
    hostId: 'omar', hostName: 'Omar', participantCount: 3, myReply: 'ACCEPTED', canEdit: false, canEnter: true, ...summary,
  },
  joinCode: null,
  participants: [{ id: 1, userId: 'moi', name: 'Moi' }, { id: 2, userId: 'omar', name: 'Omar Bennani' }, { id: 3, userId: 'salma', name: 'Salma Idrissi' }].map((x) => ({ ...x, reply: 'ACCEPTED', attendance: null })),
  agenda: [{ id: 3, title: 'Mandats', done: false }], decisions: [], actions: [],
  link: { kind: 'ANNONCE', id: 12, title: 'Villa' }, canNote: true, videoReady: true, ...p,
});

describe('MeetingPanelComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<MeetingPanelComponent>;
  let call: MeetingCallService;
  let room: FakeRoom;
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const button = (name: string) => [...el().querySelectorAll('button')].find((b) => (b.getAttribute('aria-label') ?? b.textContent!).trim() === name);
  const type = async (id: string, value: string) => {
    const field = el().querySelector<HTMLInputElement>(`#${id}`)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
  };

  async function open(tab: string, body: unknown = view()) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: LIVEKIT, useValue: async () => fakeLiveKit }],
    });
    http = TestBed.inject(HttpTestingController);
    call = TestBed.inject(MeetingCallService);
    await call.connect(ACCESS, { mic: false, camera: false });
    room = FakeRoom.last;
    room.join('p2').isMicrophoneEnabled = true;
    room.emit('trackUnmuted');
    f = TestBed.createComponent(MeetingPanelComponent);
    f.componentRef.setInput('view', body);
    f.componentRef.setInput('tab', tab);
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
  }
  afterEach(() => { http.verify(); call.leave(); });

  it('un point coché est enregistré, puis les autres sont prévenus', async () => {
    await open('suivi');
    const shown = [...el().querySelectorAll('h2')].map((h) => h.textContent!.trim());
    expect(shown.indexOf('Ordre du jour')).toBeLessThan(shown.indexOf('Décisions'));
    el().querySelector<HTMLInputElement>('input[type="checkbox"]')!.click();
    expect(room.localParticipant.publishData).not.toHaveBeenCalled();
    http.expectOne('/api/v1/meetings/7/agenda/3').flush({ id: 3, title: 'Mandats', done: true });
    expect(room.localParticipant.publishData.mock.calls[0]).toMatchObject([{ length: 0 }, { reliable: true, topic: 'notes' }]);
  });

  it('refus : la raison s’affiche et la réunion est relue', async () => {
    await open('suivi');
    const stale = vi.fn();
    f.componentInstance.stale.subscribe(stale);
    await type('mr-decision', 'On garde');
    button('Noter')!.click();
    http.expectOne('/api/v1/meetings/7/decisions').flush({ detail: 'MEETING_CLOSED: cette réunion est terminée.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Cette réunion est terminée.');
    expect(stale).toHaveBeenCalled();
    expect(room.localParticipant.publishData).not.toHaveBeenCalled();
  });

  it('présente l’élément lié, puis arrête ; occupé par un autre, le nomme', async () => {
    await open('suivi');
    button('Présenter à l’équipe')!.click();
    await flush();
    f.detectChanges();
    expect(room.localParticipant.setAttributes).toHaveBeenCalledWith({ present: 'ANNONCE:12' });
    button('Arrêter la présentation')!.click();
    await flush();
    room.remoteParticipants.get('p2')!.isScreenShareEnabled = true;
    room.emit('trackPublished');
    f.detectChanges();
    expect(button('Présenter à l’équipe')!.disabled).toBe(true);
    expect(text()).toContain('Omar Bennani partage déjà');
  });

  it('élément lié hors de mes droits : ni titre ni bouton', async () => {
    await open('suivi', view({ link: { kind: 'DOSSIER', id: 4, title: null } }));
    expect(text()).toContain('Élément hors de vos droits');
    expect(button('Présenter à l’équipe')).toBeUndefined();
  });

  it('participants : présents et attendus ; seul l’hôte ou la direction coupe un micro', async () => {
    await open('participants');
    expect(text()).toContain('Présents (2)');
    expect(text()).toContain('Pas encore là (1)');
    expect(button('Couper le micro de Omar Bennani')).toBeUndefined();
    f.componentRef.setInput('view', view({}, { canEdit: true }));
    f.detectChanges();
    button('Couper le micro de Omar Bennani')!.click();
    http.expectOne({ method: 'POST', url: '/api/v1/meetings/7/participants/2/mute' }).flush(null);
    expect(button('Couper le micro de Moi')).toBeUndefined();
  });

  it('discussion : texte brut, aucun appel à Atlas, et l’écran dit qu’elle se perd', async () => {
    await open('discussion');
    expect(text()).toContain('La discussion n’est pas conservée après la réunion.');
    room.receive('chat', '<img src=x onerror=alert(1)>', room.remoteParticipants.get('p2'));
    f.detectChanges();
    expect(el().querySelector('img[src="x"]')).toBeNull();
    expect(text()).toContain('<img src=x onerror=alert(1)>');
    await type('mp-message', 'Bonjour');
    button('Envoyer')!.click();
    await flush();
    for (let i = 0; i < 2; i++) { f.detectChanges(); await f.whenStable(); }
    expect(room.localParticipant.publishData).toHaveBeenCalledTimes(1);
    expect(el().querySelector<HTMLInputElement>('#mp-message')!.value).toBe('');
    room.localParticipant.publishData.mockRejectedValueOnce(new Error('x'));
    await type('mp-message', 'Perdu ?');
    button('Envoyer')!.click();
    await flush();
    f.detectChanges();
    expect(text()).toContain('Le message n’est pas parti');
    expect(el().querySelector<HTMLInputElement>('#mp-message')!.value).toBe('Perdu ?');
  });
});
