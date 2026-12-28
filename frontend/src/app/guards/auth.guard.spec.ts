import { TestBed } from '@angular/core/testing';
import {
  Router,
  ActivatedRouteSnapshot,
  RouterStateSnapshot,
  UrlTree} from '@angular/router';
import { AuthGuard } from './auth.guard';
import { AuthService } from '../services/auth.service';

describe('AuthGuard', () => {
  let guard: AuthGuard;
  let authService: AngularVitestPartialMock<AuthService>;
  let router: AngularVitestPartialMock<Router>;
  let mockRoute: ActivatedRouteSnapshot;
  let mockState: RouterStateSnapshot;
  let mockUrlTree: UrlTree;
  let setItemSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    const authServiceSpy = {
      isAuthenticated: vi.fn().mockName('AuthService.isAuthenticated'),
      hasRole: vi.fn().mockName('AuthService.hasRole').mockReturnValue(false),
      isOidcMode: vi.fn().mockName('AuthService.isOidcMode').mockReturnValue(false),
      getOrgId: vi.fn().mockName('AuthService.getOrgId').mockReturnValue('ORG-001'),
      sessionReady: vi.fn().mockName('AuthService.sessionReady')};
    authServiceSpy.sessionReady.mockImplementation(() => authServiceSpy.isAuthenticated());
    const routerSpy = {
      navigate: vi.fn().mockName('Router.navigate'),
      createUrlTree: vi.fn().mockName('Router.createUrlTree')};

    TestBed.configureTestingModule({
      providers: [
        AuthGuard,
        { provide: AuthService, useValue: authServiceSpy },
        { provide: Router, useValue: routerSpy }]});

    guard = TestBed.inject(AuthGuard);
    authService = TestBed.inject(AuthService) as AngularVitestPartialMock<AuthService>;
    router = TestBed.inject(Router) as AngularVitestPartialMock<Router>;

    mockRoute = {} as ActivatedRouteSnapshot;
    mockState = { url: '/dashboard' } as RouterStateSnapshot;
    mockUrlTree = {} as UrlTree;

    router.createUrlTree.mockReturnValue(mockUrlTree);

    setItemSpy = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {});
  });

  afterEach(() => {
    setItemSpy.mockRestore();
  });

  it('should be created', () => {
    expect(guard).toBeTruthy();
  });

  it('should allow access if user is authenticated', () => {
    authService.isAuthenticated.mockReturnValue(true);

    const result = guard.canActivate(mockRoute, mockState);

    expect(result).toBe(true);
    expect(router.createUrlTree).not.toHaveBeenCalled();
    expect(setItemSpy).not.toHaveBeenCalled();
  });

  it('sends an owner account from the Pro space to its own space', () => {
    authService.isAuthenticated.mockReturnValue(true);
    authService.hasRole.mockImplementation((r: string) => r === 'OWNER');

    expect(guard.canActivate(mockRoute, { url: '/pro/dashboard' } as RouterStateSnapshot)).toBe(mockUrlTree);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/proprietaire']);
  });

  it('sends a moderator without agency role from the Pro space to the platform space', () => {
    authService.isAuthenticated.mockReturnValue(true);
    authService.hasRole.mockImplementation((r: string) => r === 'MODERATOR');

    expect(guard.canActivate(mockRoute, { url: '/pro/dashboard' } as RouterStateSnapshot)).toBe(mockUrlTree);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/plateforme']);
    router.createUrlTree.mockClear();
    expect(guard.canActivate(mockRoute, { url: '/plateforme/moderation' } as RouterStateSnapshot)).toBe(true);
    expect(router.createUrlTree).not.toHaveBeenCalled();
  });

  it("keeps an accountant (SF-25) on the accounting and account pages, the rest of the Pro space being closed to it", () => {
    authService.isAuthenticated.mockReturnValue(true);
    authService.hasRole.mockImplementation((r: string) => r === 'ACCOUNTANT');

    expect(guard.canActivate(mockRoute, { url: '/pro/dossiers/4' } as RouterStateSnapshot)).toBe(mockUrlTree);
    expect(guard.canActivateChild(mockRoute, { url: '/pro/dossiers/4' } as RouterStateSnapshot)).toBe(mockUrlTree);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/pro/comptabilite']);
    router.createUrlTree.mockClear();
    expect(guard.canActivate(mockRoute, { url: '/pro/parametres/securite' } as RouterStateSnapshot)).toBe(true);
    expect(guard.canActivate(mockRoute, { url: '/pro/comptabilite?onglet=traiter' } as RouterStateSnapshot)).toBe(true);
    expect(router.createUrlTree).not.toHaveBeenCalled();
  });

  it('lets an owner into /proprietaire, which also starts with « /pro »', () => {
    authService.isAuthenticated.mockReturnValue(true);
    authService.hasRole.mockImplementation((r: string) => r === 'OWNER');

    expect(guard.canActivate(mockRoute, { url: '/proprietaire/biens/1' } as RouterStateSnapshot)).toBe(true);
    expect(router.createUrlTree).not.toHaveBeenCalled();
  });

  it('envoie le propriétaire déconnecté vers une page de connexion qui lui parle de son numéro', () => {
    authService.isAuthenticated.mockReturnValue(false);
    guard.canActivate(mockRoute, { url: '/proprietaire/biens/1' } as RouterStateSnapshot);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/login'], { queryParams: { espace: 'proprietaire' } });
  });

  it('should deny access and redirect to /login if user is not authenticated', () => {
    authService.isAuthenticated.mockReturnValue(false);

    const result = guard.canActivate(mockRoute, mockState);

    expect(result).toBe(mockUrlTree);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/login']);
    expect(sessionStorage.setItem).toHaveBeenCalledWith(
      'returnUrl',
      '/dashboard'
    );
  });

  it('compte Keycloak sans agence (hors équipe Atlas) : page « compte non rattaché »', () => {
    authService.isAuthenticated.mockReturnValue(true);
    authService.isOidcMode.mockReturnValue(true);
    authService.getOrgId.mockReturnValue(null);

    expect(guard.canActivate(mockRoute, { url: '/pro/dossiers' } as RouterStateSnapshot)).toBe(mockUrlTree);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/access-denied'], { queryParams: { raison: 'agence' } });
  });

  it('super-admin Keycloak sans agence : laissé passer', () => {
    authService.isAuthenticated.mockReturnValue(true);
    authService.isOidcMode.mockReturnValue(true);
    authService.getOrgId.mockReturnValue(null);
    authService.hasRole.mockImplementation((r: string) => r === 'SUPER_ADMIN');

    expect(guard.canActivate(mockRoute, { url: '/plateforme' } as RouterStateSnapshot)).toBe(true);
  });

  it('ne garde pas une adresse de retour vers la connexion elle-même', () => {
    authService.isAuthenticated.mockReturnValue(false);

    guard.canActivate(mockRoute, { url: '/login?state=expiree' } as RouterStateSnapshot);

    expect(setItemSpy).not.toHaveBeenCalled();
  });

  describe('route protection', () => {
    it('should block route without token', () => {
      authService.isAuthenticated.mockReturnValue(false);
      mockState.url = '/protected-route';

      const canActivate = guard.canActivate(mockRoute, mockState);

      expect(canActivate).toBe(mockUrlTree);
      expect(router.createUrlTree).toHaveBeenCalledWith(['/login']);
      expect(setItemSpy).toHaveBeenCalledWith(
        'returnUrl',
        '/protected-route'
      );
    });

    it('should allow route with valid token', () => {
      authService.isAuthenticated.mockReturnValue(true);

      const canActivate = guard.canActivate(mockRoute, mockState);

      expect(canActivate).toBe(true);
      expect(router.createUrlTree).not.toHaveBeenCalled();
      expect(setItemSpy).not.toHaveBeenCalled();
    });
  });

  it('jeton d’accès expiré après 5 min sans clic : renouvelé, la page s’ouvre', async () => {
    authService.isAuthenticated.mockReturnValue(false);
    authService.isOidcMode.mockReturnValue(true);
    authService.sessionReady.mockResolvedValue(true);

    await expect(guard.canActivate(mockRoute, mockState)).resolves.toBe(true);
    expect(router.createUrlTree).not.toHaveBeenCalledWith(['/login']);
  });

  it('renouvellement refusé : connexion, adresse gardée', async () => {
    authService.sessionReady.mockResolvedValue(false);

    await expect(guard.canActivate(mockRoute, mockState)).resolves.toBe(mockUrlTree);
    expect(router.createUrlTree).toHaveBeenCalledWith(['/login']);
    expect(setItemSpy).toHaveBeenCalledWith('returnUrl', '/dashboard');
  });
});
