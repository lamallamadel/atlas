import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { ACCESS, browserMedia, flush } from '../../services/meeting-call.fixture';
import { LIVEKIT, MeetingCallService } from '../../services/meeting-call.service';
import { MeetingLobbyComponent } from './meeting-lobby.component';

describe('MeetingLobbyComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<MeetingLobbyComponent>;
  let call: MeetingCallService;
  const getUserMedia = vi.fn();
  const load = vi.fn();
  const stop = vi.fn();
  const text = () => f.nativeElement.textContent.replace(/\s+/g, ' ');
  const button = (name: string): HTMLButtonElement | undefined => [...f.nativeElement.querySelectorAll('button')].find((b) => b.textContent!.trim() === name);
  const press = async (name: string) => { button(name)!.click(); await flush(); f.detectChanges(); };

  function open(canEnter = true) {
    vi.clearAllMocks();
    getUserMedia.mockReset().mockResolvedValue({ getTracks: () => [{ stop }] });
    browserMedia({ getUserMedia });
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: LIVEKIT, useValue: load }],
    });
    http = TestBed.inject(HttpTestingController);
    call = TestBed.inject(MeetingCallService);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    f = TestBed.createComponent(MeetingLobbyComponent);
    f.componentRef.setInput('meetingId', 7);
    f.componentRef.setInput('canEnter', canEnter);
    f.componentRef.setInput('name', 'Moi');
    f.detectChanges();
  }
  afterEach(() => { http.verify(); browserMedia(null); });

  it('n’allume rien toute seule et ne charge pas la visio', () => {
    open();
    expect(getUserMedia).not.toHaveBeenCalled();
    expect(load).not.toHaveBeenCalled();
    expect(text()).toContain('Caméra coupée');
    expect(button('Micro')!.getAttribute('aria-pressed')).toBe('false');
    expect(button('Caméra')!.getAttribute('aria-pressed')).toBe('false');
  });

  it('montre l’aperçu, puis entre avec ce choix et rend la caméra', async () => {
    open();
    await press('Caméra');
    expect(f.nativeElement.querySelector('video').srcObject).toBeTruthy();
    expect(button('Caméra')!.getAttribute('aria-pressed')).toBe('true');
    await press('Entrer dans la réunion');
    expect(button('Entrer dans la réunion')!.disabled).toBe(true);
    http.expectOne({ method: 'POST', url: '/api/v1/meetings/7/room' }).flush(ACCESS);
    expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/pro/reunions', 7, 'salle']);
    expect(call.take(7)).toEqual(ACCESS);
    f.destroy();
    expect(stop).toHaveBeenCalled();
    expect(call.wanted()).toEqual({ mic: false, camera: true });
  });

  it('refusés par le navigateur : dit comment faire et laisse entrer sans', async () => {
    open();
    getUserMedia.mockRejectedValue(new DOMException('x', 'NotAllowedError'));
    await press('Micro');
    expect(text()).toContain('Autorisez-les dans la barre d’adresse du navigateur, ou entrez sans eux.');
    await press('Entrer sans micro ni caméra');
    http.expectOne('/api/v1/meetings/7/room').flush(ACCESS);
    expect(TestBed.inject(Router).navigate).toHaveBeenCalled();
  });

  it('trop tôt : le dit, sans rien demander', () => {
    open(false);
    expect(text()).toContain('La salle ouvre 10 minutes avant le début.');
    expect(button('Entrer dans la réunion')!.disabled).toBe(true);
  });

  it.each([
    [{ status: 503, detail: 'VIDEO_UNAVAILABLE: la visio n’est pas disponible.' }, 'La visio est indisponible pour le moment. Réessayez dans quelques minutes.'],
    [{ status: 409, detail: 'MEETING_ROOM_CLOSED: cette réunion est terminée.' }, 'Cette réunion est terminée.'],
  ])('refus %o : la raison reste à l’écran et la réunion est relue', async ({ status, detail }, shown) => {
    open();
    const refused = vi.fn();
    f.componentInstance.refused.subscribe(refused);
    await press('Entrer dans la réunion');
    http.expectOne('/api/v1/meetings/7/room').flush({ detail }, { status, statusText: 'x' });
    f.detectChanges();
    expect(f.nativeElement.querySelector('[role="alert"]').textContent).toContain(shown);
    expect(refused).toHaveBeenCalledTimes(status === 409 ? 1 : 0);
    expect(button('Entrer dans la réunion')!.disabled).toBe(false);
  });

  it('revenir à l’entrée repart de micro et caméra coupés', async () => {
    open();
    await press('Micro');
    f.destroy();
    f = TestBed.createComponent(MeetingLobbyComponent);
    f.componentRef.setInput('meetingId', 7);
    f.componentRef.setInput('canEnter', true);
    f.detectChanges();
    expect(button('Micro')!.getAttribute('aria-pressed')).toBe('false');
  });
});
