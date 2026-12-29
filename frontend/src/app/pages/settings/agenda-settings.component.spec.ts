import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AgendaSettingsComponent, EXTERNAL_NAVIGATE } from './agenda-settings.component';
import { CalendarStatus, CalendarSyncApiService } from '../../services/calendar-sync-api.service';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const none: CalendarStatus = { availableProviders: ['GOOGLE', 'MICROSOFT'], provider: null, accountEmail: null, status: null, lastSyncAt: null, lastError: null, eventsPushed: 0, busyBlocks: 0 };
const google: CalendarStatus = { ...none, provider: 'GOOGLE', accountEmail: 'agent@gmail.com', status: 'CONNECTED', lastSyncAt: '2026-12-09T10:00:00', eventsPushed: 4, busyBlocks: 2 };

const facts = (el: HTMLElement) => Array.from(el.querySelectorAll('dl div')).map((d) => `${text(d.querySelector('dt'))} ${text(d.querySelector('dd'))}`);

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}

function setup(state: CalendarStatus, query = '', over: Record<string, unknown> = {}) {
  const assign = vi.fn();
  const api = {
    status: vi.fn(() => of(state)),
    connect: vi.fn(() => of({ authorizationUrl: 'https://accounts.google.com/o/oauth2/v2/auth?x=1' })),
    sync: vi.fn(() => of({ ...state, eventsPushed: 5 })),
    disconnect: vi.fn(() => of(undefined)),
    ...over,
  };
  TestBed.configureTestingModule({
    imports: [AgendaSettingsComponent],
    providers: [
      { provide: CalendarSyncApiService, useValue: api },
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query ? { agenda: query } : {}) } } },
      { provide: EXTERNAL_NAVIGATE, useValue: assign },
    ],
  });
  const fixture = TestBed.createComponent(AgendaSettingsComponent);
  fixture.detectChanges();
  return { fixture, api, assign, el: fixture.nativeElement as HTMLElement };
}

describe('Paramètres — Agenda', () => {
  it('offers the configured calendars and sends the member to the provider', () => {
    const { el, api, assign } = setup(none);
    button(el, 'Connecter Outlook (Microsoft 365)').click();
    expect(api.connect).toHaveBeenCalledWith('MICROSOFT');
    expect(assign).toHaveBeenCalledWith('https://accounts.google.com/o/oauth2/v2/auth?x=1');
    expect(text(el)).not.toContain('Connecté');
  });

  it('says so when no calendar can be connected on the platform yet', () => {
    const { el } = setup({ ...none, availableProviders: [] });
    expect(text(el)).toContain('n’est pas encore ouverte sur Atlas');
    expect(el.querySelectorAll('button').length).toBe(0);
  });

  it('shows a connected calendar with real counts, syncs, and disconnects after asking', () => {
    const { el, fixture, api } = setup(google, 'connecte');
    expect(text(el.querySelector('[role="status"]'))).toBe('Agenda connecté : vos rendez-vous Atlas y sont ajoutés.');
    expect(text(el)).toContain('Google Agenda');
    expect(text(el)).toContain('Connecté');
    expect(text(el)).toContain('agent@gmail.com');
    expect(facts(el)).toContain('Rendez-vous et réunions ajoutés à l’agenda 4');
    button(el, 'Synchroniser maintenant').click();
    fixture.detectChanges();
    expect(api.sync).toHaveBeenCalled();
    expect(facts(el)).toContain('Rendez-vous et réunions ajoutés à l’agenda 5');
    button(el, 'Déconnecter').click();
    fixture.detectChanges();
    expect(api.disconnect).not.toHaveBeenCalled();
    button(el, 'Oui, déconnecter').click();
    expect(api.disconnect).toHaveBeenCalled();
  });

  it('asks to reconnect when the provider withdrew access, never shows it as connected', () => {
    const { el, api } = setup({ ...google, status: 'RECONNECT', lastError: 'L’accès à votre agenda a été retiré : reconnectez-le.' });
    expect(text(el)).toContain('À reconnecter');
    expect(text(el)).not.toMatch(/\bConnecté\b/);
    expect(text(el.querySelector('[role="alert"]'))).toContain('reconnectez-le');
    button(el, 'Reconnecter').click();
    expect(api.connect).toHaveBeenCalledWith('GOOGLE');
  });

  it('shows a refused or failed connection', () => {
    const { el, fixture } = setup(none, 'refus', { connect: vi.fn(() => throwError(() => ({ error: { detail: 'PROVIDER_NOT_CONFIGURED: la connexion à cet agenda n’est pas encore ouverte sur Atlas.' } }))) });
    expect(text(el.querySelector('[role="status"]'))).toContain('Connexion annulée');
    button(el, 'Connecter Google Agenda').click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('la connexion à cet agenda n’est pas encore ouverte sur Atlas.');
  });
});
