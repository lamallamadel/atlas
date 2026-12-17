import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { Observable, firstValueFrom, isObservable, of, throwError } from 'rxjs';
import { ONBOARDING_RETURN_KEY, onboardingGuard } from './onboarding.guard';
import { Account, AccountApiService } from '../services/account-api.service';

const account = (pending: string[]): Account => ({
  userId: 'u1', name: null, firstName: null, lastName: null, email: null, phone: null, bio: null,
  hasPhoto: false, role: 'ADMIN', roleLabel: null, orgId: 'ORG-1', agencyName: null, agencyVerified: false,
  onboarding: {
    persona: 'AGENCY_ADMIN',
    pending: pending as never,
    next: pending.length ? '/pro/mise-en-route' : null,
  },
});

describe('onboardingGuard', () => {
  let me: ReturnType<typeof vi.fn>;

  const run = async (url: string) => {
    const result = TestBed.runInInjectionContext(() =>
      onboardingGuard({} as ActivatedRouteSnapshot, { url } as RouterStateSnapshot));
    return isObservable(result) ? firstValueFrom(result as Observable<boolean | UrlTree>) : result;
  };

  beforeEach(() => {
    sessionStorage.clear();
    me = vi.fn();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AccountApiService, useValue: { me } }],
    });
  });

  afterEach(() => sessionStorage.clear());

  it('rien en attente : laisse passer', async () => {
    me.mockReturnValue(of(account([])));
    expect(await run('/pro/dossiers')).toBe(true);
  });

  it('étape en attente : vers la mise en route, page demandée gardée', async () => {
    me.mockReturnValue(of(account(['AGENCY_INFO'])));

    const result = await run('/pro/dossiers?statut=NEW');

    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/pro/mise-en-route');
    expect(sessionStorage.getItem(ONBOARDING_RETURN_KEY)).toBe('/pro/dossiers?statut=NEW');
  });

  it('l’écran de mise en route n’est jamais gardé (pas de boucle)', async () => {
    me.mockReturnValue(of(account(['AGENCY_INFO'])));

    expect(await run('/pro/mise-en-route')).toBe(true);
    expect(me).not.toHaveBeenCalled();
  });

  it('compte illisible : laisse passer plutôt qu’enfermer', async () => {
    me.mockReturnValue(throwError(() => new Error('réseau')));
    expect(await run('/pro/dashboard')).toBe(true);
  });

  it('serveur sans bloc onboarding (ancienne version) : laisse passer', async () => {
    me.mockReturnValue(of({ ...account([]), onboarding: undefined }));
    expect(await run('/pro/dashboard')).toBe(true);
  });
});
