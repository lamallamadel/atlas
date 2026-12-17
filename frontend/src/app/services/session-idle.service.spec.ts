import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Subject } from 'rxjs';
import { SessionIdleService } from './session-idle.service';
import { AuthService } from './auth.service';
import { DsToastService } from '../design-system/primitives/ds-toast/ds-toast.service';

const MIN = 60_000;

describe('SessionIdleService', () => {
  let service: SessionIdleService;
  let auth: {
    isOidcMode: ReturnType<typeof vi.fn>;
    logout: ReturnType<typeof vi.fn>;
    refreshTokens: ReturnType<typeof vi.fn>;
    accessTokenExpiresIn: ReturnType<typeof vi.fn>;
  };
  let toasts: { warning: ReturnType<typeof vi.fn>; dismiss: ReturnType<typeof vi.fn> };
  const now = 1_800_000_000_000;

  const activeAgo = (ms: number) =>
    localStorage.setItem(SessionIdleService.ACTIVITY_KEY, String(now - ms));

  beforeEach(() => {
    localStorage.clear();
    auth = {
      isOidcMode: vi.fn().mockReturnValue(true),
      logout: vi.fn(),
      refreshTokens: vi.fn().mockResolvedValue(true),
      accessTokenExpiresIn: vi.fn().mockReturnValue(4 * MIN),
    };
    toasts = { warning: vi.fn().mockReturnValue('toast-1'), dismiss: vi.fn() };

    TestBed.configureTestingModule({
      providers: [
        SessionIdleService,
        { provide: AuthService, useValue: auth },
        { provide: DsToastService, useValue: toasts },
        { provide: Router, useValue: { events: new Subject() } },
      ],
    });
    service = TestBed.inject(SessionIdleService);
  });

  afterEach(() => localStorage.clear());

  it('ne fait rien hors mode Keycloak', () => {
    auth.isOidcMode.mockReturnValue(false);
    activeAgo(45 * MIN);

    service.tick(now);

    expect(auth.logout).not.toHaveBeenCalled();
    expect(toasts.warning).not.toHaveBeenCalled();
  });

  it('avertit à 28 minutes, une seule fois', () => {
    activeAgo(28 * MIN + 1);

    service.tick(now);
    service.tick(now + 15_000);

    expect(toasts.warning).toHaveBeenCalledTimes(1);
    expect(toasts.warning.mock.calls[0][0]).toContain('2 minutes');
    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('« Rester connecté » compte comme une activité et retire l’avertissement', () => {
    activeAgo(29 * MIN);
    service.tick(now);
    const action = toasts.warning.mock.calls[0][1] as { handler: () => void };

    action.handler();

    expect(Date.now() - service.lastActivity()).toBeLessThan(1_000);
    expect(toasts.dismiss).toHaveBeenCalledWith('toast-1');
  });

  it('déconnecte à 30 minutes avec le motif « inactivité »', () => {
    activeAgo(30 * MIN);

    service.tick(now);

    expect(auth.logout).toHaveBeenCalledWith('inactivite');
  });

  it('l’activité d’un autre onglet compte (clé partagée)', () => {
    activeAgo(31 * MIN);
    localStorage.setItem(SessionIdleService.ACTIVITY_KEY, String(now - 2 * MIN));

    service.tick(now);

    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('personne active, jeton bientôt expiré : renouvelé à l’avance', () => {
    activeAgo(1 * MIN);
    auth.accessTokenExpiresIn.mockReturnValue(60_000);

    service.tick(now);

    expect(auth.refreshTokens).toHaveBeenCalled();
  });

  it('personne absente depuis 10 minutes : pas de renouvellement (Keycloak compte l’inactivité)', () => {
    activeAgo(10 * MIN);
    auth.accessTokenExpiresIn.mockReturnValue(60_000);

    service.tick(now);

    expect(auth.refreshTokens).not.toHaveBeenCalled();
  });
});
