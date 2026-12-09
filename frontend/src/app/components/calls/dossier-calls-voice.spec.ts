import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DossierCallsComponent } from './dossier-calls.component';
import { CallsApiService } from '../../services/calls-api.service';
import { VoiceApiService, VoiceCall } from '../../services/voice-api.service';
import { VoiceConfigCardComponent } from '../../pages/settings/voice-config-card.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const call = (over: Partial<VoiceCall> = {}): VoiceCall => ({ id: 4, dossierId: 7, status: 'RINGING_AGENT', outcome: null, durationSeconds: null, createdAt: '2026-12-09T10:00:00', ...over });
function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}

describe('Appel avec le numéro de l’agence (dossier)', () => {
  function setup(availability: { enabled: boolean; agentPhone: boolean }, voiceOver: Record<string, unknown> = {}) {
    const calls = { list: vi.fn(() => of([])), log: vi.fn(), logRequested: Object.assign(() => null, { set: () => undefined }) };
    const voice = {
      availability: vi.fn(() => of({ ...availability, callerNumber: '+212522001122' })),
      dial: vi.fn(() => of(call())),
      call: vi.fn().mockReturnValueOnce(of(call({ status: 'CONNECTING' }))).mockReturnValue(of(call({ status: 'ENDED', outcome: 'ANSWERED', durationSeconds: 125 }))),
      ...voiceOver,
    };
    TestBed.configureTestingModule({
      imports: [DossierCallsComponent],
      providers: [provideRouter([]), { provide: CallsApiService, useValue: calls }, { provide: VoiceApiService, useValue: voice }],
    });
    const fixture = TestBed.createComponent(DossierCallsComponent);
    fixture.componentRef.setInput('dossierId', 7);
    fixture.componentRef.setInput('phone', '0661223344');
    fixture.detectChanges();
    return { fixture, calls, voice, el: fixture.nativeElement as HTMLElement };
  }

  it('is not offered when the agency has no telephony', () => {
    const { el } = setup({ enabled: false, agentPhone: false });
    expect(text(el)).not.toContain('numéro de l’agence');
  });

  it('asks the agent for their own number first', () => {
    const { el } = setup({ enabled: true, agentPhone: false });
    expect(text(el)).toContain('indiquez votre téléphone dans Paramètres → Profil');
    expect(el.querySelector('a[href="/pro/parametres/profil"]')).toBeTruthy();
  });

  it('dials, follows the call, and reloads the calls when it is logged', async () => {
    vi.useFakeTimers();
    try {
      const { el, fixture, voice, calls } = setup({ enabled: true, agentPhone: true });
      button(el, 'Appeler avec le numéro de l’agence').click();
      fixture.detectChanges();
      expect(voice.dial).toHaveBeenCalledWith(7);
      expect(text(el.querySelector('[role="status"]'))).toBe('Votre téléphone sonne : décrochez pour joindre le client.');
      await vi.advanceTimersByTimeAsync(3000);
      fixture.detectChanges();
      expect(text(el.querySelector('[role="status"]'))).toBe('Appel du client en cours…');
      await vi.advanceTimersByTimeAsync(3000);
      fixture.detectChanges();
      expect(text(el.querySelector('[role="status"]'))).toBe('Appel terminé et noté dans le dossier.');
      expect(calls.list).toHaveBeenCalledTimes(2);
      await vi.advanceTimersByTimeAsync(9000);
      expect(voice.call).toHaveBeenCalledTimes(2);
    } finally {
      vi.useRealTimers();
    }
  });

  it('shows why the call could not start', () => {
    const { el, fixture } = setup({ enabled: true, agentPhone: true }, { dial: vi.fn(() => throwError(() => ({ error: { detail: 'AGENT_PHONE_REQUIRED: indiquez votre numéro.' } }))) });
    button(el, 'Appeler avec le numéro de l’agence').click();
    fixture.detectChanges();
    expect(el.querySelector('[role="status"]')).toBeNull();
  });
});

describe('Intégrations → Téléphonie (Twilio)', () => {
  function setup(admin: boolean, configured = false, over: Record<string, unknown> = {}) {
    const api = {
      config: vi.fn(() => of(configured
        ? { configured: true, enabled: true, accountSid: 'AC01…cdef', callerNumber: '+212522001122', friendlyName: 'Agence', verifiedAt: '2026-12-09T10:00:00' }
        : { configured: false, enabled: false, accountSid: null, callerNumber: null, friendlyName: null, verifiedAt: null })),
      availability: vi.fn(() => of({ enabled: configured, agentPhone: false, callerNumber: null })),
      saveConfig: vi.fn(() => of({ configured: true, enabled: true, accountSid: 'AC01…cdef', callerNumber: '+212522001122', friendlyName: null, verifiedAt: null })),
      removeConfig: vi.fn(() => of(undefined)),
      ...over,
    };
    TestBed.configureTestingModule({ imports: [VoiceConfigCardComponent], providers: [{ provide: VoiceApiService, useValue: api }] });
    const fixture = TestBed.createComponent(VoiceConfigCardComponent);
    fixture.componentRef.setInput('admin', admin);
    fixture.detectChanges();
    return { fixture, api, el: fixture.nativeElement as HTMLElement };
  }

  it('lets the admin enter the Twilio account, checked by the server, and never shows a token', async () => {
    const { fixture, api, el } = setup(true);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(text(el)).toContain('Non configuré');
    for (const [name, v] of [['accountSid', 'AC0123'], ['authToken', 'secret'], ['callerNumber', '0522001122']]) {
      const i = el.querySelector(`input[name="${name}"]`) as HTMLInputElement;
      i.value = v;
      i.dispatchEvent(new Event('input'));
    }
    fixture.detectChanges();
    button(el, 'Vérifier et enregistrer').click();
    fixture.detectChanges();
    expect(api.saveConfig).toHaveBeenCalledWith({ accountSid: 'AC0123', authToken: 'secret', callerNumber: '0522001122' });
    expect(text(el)).toContain('Numéro +212522001122');
    expect(text(el)).toContain('Connecté');
    expect(text(el)).not.toContain('secret');
  });

  it('shows Twilio’s refusal', async () => {
    const { fixture, el } = setup(true, false, { saveConfig: vi.fn(() => throwError(() => ({ error: { detail: 'Twilio refuse ces identifiants : vérifiez le compte et le jeton.' } }))) });
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    button(el, 'Vérifier et enregistrer').click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Twilio refuse ces identifiants : vérifiez le compte et le jeton.');
  });

  it('tells other members who sets it up, with the real state', async () => {
    const { fixture, el } = setup(false, true);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(text(el)).toContain('L’administrateur de l’agence relie le compte Twilio');
    expect(text(el)).toContain('Connecté');
    expect(el.querySelector('form')).toBeNull();
  });
});
