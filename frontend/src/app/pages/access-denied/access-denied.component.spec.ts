import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { Location } from '@angular/common';
import { BehaviorSubject } from 'rxjs';
import { AccessDeniedComponent } from './access-denied.component';
import { AuthService } from '../../services/auth.service';

describe('AccessDeniedComponent', () => {
  const params = new BehaviorSubject(convertToParamMap({}));
  let auth: { accountSummary: ReturnType<typeof vi.fn>; homeUrl: ReturnType<typeof vi.fn>; reconnect: ReturnType<typeof vi.fn> };

  function create(query: Record<string, string>, account: unknown = { username: 'adel', roles: ['ADMIN'], orgId: null }) {
    params.next(convertToParamMap(query));
    auth.accountSummary.mockReturnValue(account);
    const fixture = TestBed.createComponent(AccessDeniedComponent);
    fixture.detectChanges();
    return fixture;
  }

  function buttons(el: HTMLElement): HTMLButtonElement[] {
    return Array.from(el.querySelectorAll('ds-button button'));
  }

  beforeEach(() => {
    auth = {
      accountSummary: vi.fn(),
      homeUrl: vi.fn().mockReturnValue('/pro/dashboard'),
      reconnect: vi.fn(),
    };
    TestBed.configureTestingModule({
      imports: [AccessDeniedComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { queryParamMap: params } },
        { provide: AuthService, useValue: auth },
      ],
    });
  });

  it('explique un compte sans agence et propose de se reconnecter', () => {
    const fixture = create({ raison: 'agence' });
    const el: HTMLElement = fixture.nativeElement;

    expect(el.querySelector('h1')?.textContent).toContain('aucune agence');
    expect(el.textContent).toContain('orgId');
    expect(el.textContent).toContain('absente du jeton');

    const [reconnect] = buttons(el);
    expect(reconnect.textContent).toContain('Se reconnecter');
    reconnect.click();
    expect(auth.reconnect).toHaveBeenCalled();
    // L'espace de travail renverrait au même refus : pas de bouton pour y aller.
    expect(el.textContent).not.toContain('Aller à mon espace');
  });

  it('explique la suspension sans proposer l’espace de travail', () => {
    const el: HTMLElement = create({ raison: 'suspendue' }).nativeElement;

    expect(el.querySelector('h1')?.textContent).toContain('Le compte de votre organisation est suspendu');
    expect(el.textContent).toContain('Vos données sont conservées. Contactez l’équipe Atlas pour en savoir plus.');
    expect(el.textContent).not.toContain('Aller à mon espace');
  });

  it('nomme la page et les rôles exigés, et le bouton mène à l’espace du compte', () => {
    const fixture = create({ raison: 'role', page: '/pro/reports?x=1', roles: 'ADMIN,MANAGER' },
      { username: 'agent1', roles: ['AGENT'], orgId: 'ORG-001' });
    const el: HTMLElement = fixture.nativeElement;
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    expect(el.textContent).toContain('/pro/reports');
    expect(el.textContent).not.toContain('x=1');
    expect(el.textContent).toContain('ADMIN, MANAGER');
    expect(el.textContent).toContain('ORG-001');

    const [home] = buttons(el);
    expect(home.textContent).toContain('Aller à mon espace');
    home.click();
    expect(navigate).toHaveBeenCalledWith('/pro/dashboard', { replaceUrl: true });
  });

  it('revient en arrière avec l’historique du navigateur', () => {
    const fixture = create({ raison: 'role' });
    const location = TestBed.inject(Location);
    const back = vi.spyOn(location, 'back').mockImplementation(() => undefined);
    const historyLength = vi.spyOn(window.history, 'length', 'get').mockReturnValue(3);

    const backButton = buttons(fixture.nativeElement).find(b => b.textContent?.includes('Revenir'));
    backButton!.click();

    expect(back).toHaveBeenCalled();
    historyLength.mockRestore();
  });
});
