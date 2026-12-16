import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { DossierCallsComponent } from './dossier-calls.component';
import { LastCallComponent } from './last-call.component';
import { VoiceApiService } from '../../services/voice-api.service';
import { CallLog, CallsApiService, telLink, whatsAppLink } from '../../services/calls-api.service';

const CALL: CallLog = {
  id: 9, calledAt: '2026-12-02T10:15:00', outcome: 'ANSWERED', outcomeLabel: 'Joint', direction: 'OUTBOUND',
  channel: 'PHONE', durationMinutes: 6, note: 'Intéressé par le T3.', by: 'Salma', callbackAt: null, taskId: null,
};

describe('DossierCallsComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(phone: string | null = '06 11 22 33 44', calls: CallLog[] = [CALL]) {
    const fixture = TestBed.createComponent(DossierCallsComponent);
    fixture.componentRef.setInput('dossierId', 7);
    fixture.componentRef.setInput('phone', phone);
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/calls').flush(calls);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DossierCallsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: VoiceApiService, useValue: { availability: () => of({ enabled: false, agentPhone: false, callerNumber: null }) } }],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('calls from the phone or WhatsApp', () => {
    const el: HTMLElement = create().nativeElement;
    const links = el.querySelectorAll<HTMLAnchorElement>('.ca-link');
    expect(links[0].getAttribute('href')).toBe('tel:0611223344');
    expect(links[1].getAttribute('href')).toBe('https://wa.me/212611223344');
  });

  it('tient sur une ligne et donne les appels à la fiche', () => {
    const fixture = TestBed.createComponent(DossierCallsComponent);
    let given: CallLog[] = [];
    fixture.componentInstance.callsChange.subscribe(l => (given = l));
    fixture.componentRef.setInput('dossierId', 7);
    fixture.componentRef.setInput('phone', '0611223344');
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/calls').flush([CALL]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('ds-card')).toBeNull();
    expect(given).toEqual([CALL]);
  });

  it('le dernier appel seulement, les autres sont dans l’activité', () => {
    const fixture = TestBed.createComponent(LastCallComponent);
    fixture.componentRef.setInput('calls', [CALL, { ...CALL, id: 8, note: 'Ancien appel' }]);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Joint');
    expect(text(el)).toContain('Sortant · 6 min');
    expect(text(el)).toContain('Intéressé par le T3.');
    expect(text(el)).not.toContain('Ancien appel');
    expect(text(el)).toContain('Et 1 appel plus ancien');
  });

  it('opens the call sheet when the agent dials, then logs the call with a callback', () => {
    const fixture = create('0611223344', []);
    const c = fixture.componentInstance;
    c.startCall('WHATSAPP');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('form')).not.toBeNull();
    c.form.outcome = 'VOICEMAIL';
    c.form.note = ' Message laissé ';
    c.form.duration = 4;
    c.form.callback = true;
    c.form.callbackAt = '2026-12-04T10:00';
    c.save();

    const req = httpMock.expectOne('/api/v1/dossiers/7/calls');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(expect.objectContaining({
      outcome: 'VOICEMAIL', channel: 'WHATSAPP', direction: 'OUTBOUND',
      // Pas de durée quand le client n'a pas répondu.
      durationMinutes: null, note: 'Message laissé', callbackAt: '2026-12-04T10:00',
    }));
    req.flush({ ...CALL, id: 10, outcome: 'VOICEMAIL', outcomeLabel: 'Messagerie', taskId: 3, callbackAt: '2026-12-04T10:00:00' });
    fixture.detectChanges();
    expect(c.formOpen()).toBe(false);
    expect(c.calls()[0].id).toBe(10);
    expect(c.calls()[0].callbackAt).toBeTruthy();
  });

  it('laisse le serveur dater l’appel quand l’heure proposée n’est pas modifiée', () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-16T10:00:00Z') });
    try {
      const c = create('0611223344', []).componentInstance;
      c.startCall('PHONE');
      vi.setSystemTime(new Date('2026-12-16T10:12:30Z'));
      c.form.outcome = 'ANSWERED';
      c.save();
      expect(httpMock.expectOne('/api/v1/dossiers/7/calls').request.body)
        .toEqual(expect.objectContaining({ calledAt: null, minutesAgo: 12 }));
    } finally {
      vi.useRealTimers();
    }
  });

  it('envoie l’heure que l’agent a choisie', () => {
    const c = create('0611223344', []).componentInstance;
    c.open();
    c.form.outcome = 'BUSY';
    c.form.calledAt = '2026-12-15T09:30';
    c.save();
    expect(httpMock.expectOne('/api/v1/dossiers/7/calls').request.body)
      .toEqual(expect.objectContaining({ calledAt: '2026-12-15T09:30', minutesAgo: null }));
  });

  it('shows the server reason when the call is refused', () => {
    const fixture = create();
    const c = fixture.componentInstance;
    c.open();
    c.form.outcome = 'ANSWERED';
    c.form.duration = 900;
    c.save();
    httpMock.expectOne('/api/v1/dossiers/7/calls')
      .flush({ detail: 'INVALID_DURATION: durée entre 0 et 600 minutes.' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('durée entre 0 et 600 minutes');
  });

  it('opens the call sheet when the quick action dials this dossier', () => {
    const fixture = create();
    TestBed.inject(CallsApiService).logRequested.set(7);
    fixture.detectChanges();
    TestBed.flushEffects?.();
    fixture.detectChanges();
    expect(fixture.componentInstance.formOpen()).toBe(true);
    expect(TestBed.inject(CallsApiService).logRequested()).toBeNull();
  });

  it('builds phone links only from a usable number', () => {
    expect(telLink('+212 6 11-22-33-44')).toBe('tel:+212611223344');
    expect(telLink('12')).toBeNull();
    expect(whatsAppLink('00212611223344')).toBe('https://wa.me/212611223344');
    expect(whatsAppLink(null)).toBeNull();
    const el: HTMLElement = create(null, []).nativeElement;
    expect(text(el)).toContain('Aucun numéro dans le dossier');
  });
});
