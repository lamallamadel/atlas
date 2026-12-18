import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { AuthService } from './auth.service';
import { OAuthService } from 'angular-oauth2-oidc';
import { Router } from '@angular/router';
import { demoToken } from '../pages/login/demo-token';
import { DEMO_ACCOUNTS } from '../pages/login/demo-accounts';

function buildJwt(payload: any): string {
  const header = { alg: 'HS256', typ: 'JWT' };
  const base64url = (obj: any) => {
    const json = JSON.stringify(obj);
    // btoa() is available in the Karma browser runtime
    return btoa(json)
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/g, '');
  };
  return `${base64url(header)}.${base64url(payload)}.sig`;
}

describe('AuthService', () => {
  let service: AuthService;
  let oauthService: AngularVitestPartialMock<OAuthService>;
  let router: AngularVitestPartialMock<Router>;

  beforeEach(() => {
    localStorage.clear();

    oauthService = {
      configure: vi.fn().mockName('OAuthService.configure'),
      setStorage: vi.fn().mockName('OAuthService.setStorage'),
      loadDiscoveryDocument: vi.fn().mockName('OAuthService.loadDiscoveryDocument'),
      tryLoginCodeFlow: vi.fn().mockName('OAuthService.tryLoginCodeFlow'),
      refreshToken: vi.fn().mockName('OAuthService.refreshToken'),
      hasValidAccessToken: vi.fn().mockName('OAuthService.hasValidAccessToken'),
      getAccessToken: vi.fn().mockName('OAuthService.getAccessToken'),
      getAccessTokenExpiration: vi.fn().mockName('OAuthService.getAccessTokenExpiration'),
      getIdToken: vi.fn().mockName('OAuthService.getIdToken'),
      initCodeFlow: vi.fn().mockName('OAuthService.initCodeFlow'),
      logOut: vi.fn().mockName('OAuthService.logOut')};
    oauthService.hasValidAccessToken.mockReturnValue(false);
    oauthService.getAccessToken.mockReturnValue('');
    oauthService.getAccessTokenExpiration.mockReturnValue(0);
    oauthService.loadDiscoveryDocument.mockResolvedValue({});
    oauthService.tryLoginCodeFlow.mockResolvedValue(undefined);
    oauthService.refreshToken.mockResolvedValue({});

    router = {
      url: '/pro/dossiers',
      navigate: vi.fn().mockName('Router.navigate').mockResolvedValue(true),
      navigateByUrl: vi.fn().mockName('Router.navigateByUrl').mockResolvedValue(true)};

    TestBed.configureTestingModule({
      providers: [
        AuthService,
        { provide: OAuthService, useValue: oauthService },
        { provide: Router, useValue: router }]});

    service = TestBed.inject(AuthService);
  });

  afterEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  it('should store token on manual login and return it via getToken', () => {
    const token = buildJwt({
      sub: 'u1',
      roles: ['USER'],
      exp: Math.floor(Date.now() / 1000) + 3600});
    service.login(token);

    expect(service.getToken()).toBe(token);
    expect(service.isAuthenticated()).toBe(true);
  });

  it('should return roles from token (roles claim)', () => {
    const token = buildJwt({
      sub: 'u1',
      roles: ['ADMIN', 'USER'],
      exp: Math.floor(Date.now() / 1000) + 3600});
    service.login(token);

    expect(service.getUserRoles()).toEqual(['ADMIN', 'USER']);
    expect(service.hasRole('ADMIN')).toBe(true);
    expect(service.hasRole('MANAGER')).toBe(false);
  });

  it('lit « admin » et « ROLE_ADMIN » comme ADMIN, comme le backend', () => {
    service.login(buildJwt({
      sub: 'u1',
      realm_access: { roles: ['admin', 'offline_access'] },
      resource_access: { 'atlas-frontend': { roles: ['ROLE_MANAGER'] } },
      exp: Math.floor(Date.now() / 1000) + 3600}));

    expect(service.hasRole('ADMIN')).toBe(true);
    expect(service.hasRole('ROLE_ADMIN')).toBe(true);
    expect(service.hasRole('MANAGER')).toBe(true);
    expect(service.getUserRoles()).toContain('OFFLINE_ACCESS');
  });

  it('résume le compte pour la page d’accès refusé', () => {
    service.login(buildJwt({
      sub: 'u1', preferred_username: 'adel', realm_access: { roles: ['ADMIN'] },
      exp: Math.floor(Date.now() / 1000) + 3600}));
    expect(service.accountSummary()).toEqual({ username: 'adel', roles: ['ADMIN'], orgId: null });
    expect(service.homeUrl()).toBe('/pro/dashboard');
  });

  it('should prefer oauth access token when available', () => {
    oauthService.hasValidAccessToken.mockReturnValue(true);
    oauthService.getAccessToken.mockReturnValue('oidc-token');

    expect(service.getToken()).toBe('oidc-token');
    expect(service.isAuthenticated()).toBe(true);
  });

  it("mode Keycloak : l'agence vient du claim org_id du jeton, pas de la valeur locale", () => {
    localStorage.setItem('auth_mode', 'oidc');
    localStorage.setItem('org_id', 'ORG-001');
    oauthService.getAccessToken.mockReturnValue(buildJwt({ sub: 'u1', org_id: 'ORG-042' }));

    expect(service.getOrgId()).toBe('ORG-042');
  });

  it('mode Keycloak sans claim org_id : aucune agence', () => {
    localStorage.setItem('auth_mode', 'oidc');
    localStorage.setItem('org_id', 'ORG-001');
    oauthService.getAccessToken.mockReturnValue(buildJwt({ sub: 'u1' }));

    expect(service.getOrgId()).toBeNull();
  });

  it('mode Keycloak : un vieux jeton manuel ne sert jamais', () => {
    localStorage.setItem('auth_mode', 'oidc');
    localStorage.setItem('auth_token', buildJwt({ sub: 'u1', exp: Math.floor(Date.now() / 1000) + 3600 }));

    expect(service.getToken()).toBeNull();
    expect(service.isAuthenticated()).toBe(false);
  });

  it('logout (jeton manuel) : session locale effacée, retour sur /login', async () => {
    const token = buildJwt({
      sub: 'u1',
      roles: ['USER'],
      exp: Math.floor(Date.now() / 1000) + 3600});
    service.login(token);

    service.logout();
    await vi.waitFor(() => expect(router.navigate).toHaveBeenCalled());

    expect(localStorage.getItem('auth_token')).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: {}, replaceUrl: true });
    expect(oauthService.logOut).not.toHaveBeenCalled();
  });

  it('logout (Keycloak) : ferme la session SSO par end_session, avec client_id et motif', async () => {
    localStorage.setItem('auth_mode', 'oidc');
    localStorage.setItem('org_id', 'ORG-042');

    service.logout('inactivite');
    await vi.waitFor(() => expect(oauthService.logOut).toHaveBeenCalled());

    expect(oauthService.logOut).toHaveBeenCalledWith({ client_id: 'atlas-frontend', state: 'inactivite' });
    expect(localStorage.getItem('auth_mode')).toBeNull();
    expect(localStorage.getItem('org_id')).toBeNull();
  });

  it('session perdue : adresse courante gardée, /login?state=expiree', async () => {
    localStorage.setItem('auth_mode', 'oidc');

    service.handleSessionExpired();

    expect(sessionStorage.getItem('returnUrl')).toBe('/pro/dossiers');
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { state: 'expiree' }, replaceUrl: true });
  });

  describe('renouvellement des jetons', () => {
    beforeEach(() => {
      localStorage.setItem('auth_mode', 'oidc');
      localStorage.setItem('atlas.oidc.refresh_token', 'R1');
    });

    it('un seul appel à Keycloak pour des demandes simultanées', async () => {
      let release!: () => void;
      oauthService.refreshToken.mockReturnValue(new Promise(resolve => { release = () => resolve({}); }));

      const a = service.refreshTokens();
      const b = service.refreshTokens();
      await vi.waitFor(() => expect(oauthService.refreshToken).toHaveBeenCalled());
      release();

      await expect(Promise.all([a, b])).resolves.toEqual([true, true]);
      expect(oauthService.refreshToken).toHaveBeenCalledTimes(1);
    });

    it('jeton encore valable : pas d’appel', async () => {
      oauthService.hasValidAccessToken.mockReturnValue(true);
      oauthService.getAccessToken.mockReturnValue('A');
      oauthService.getAccessTokenExpiration.mockReturnValue(Date.now() + 120_000);

      await expect(service.refreshTokens()).resolves.toBe(true);
      expect(oauthService.refreshToken).not.toHaveBeenCalled();
    });

    it('refus de Keycloak : la chaîne est effacée', async () => {
      oauthService.refreshToken.mockRejectedValue(
        new HttpErrorResponse({ status: 400, error: { error: 'invalid_grant' } }));

      await expect(service.refreshTokens()).resolves.toBe(false);
      expect(localStorage.getItem('atlas.oidc.refresh_token')).toBeNull();
    });

    it('réseau coupé ou Keycloak lent : la chaîne est gardée pour un nouvel essai', async () => {
      oauthService.refreshToken.mockRejectedValue(new HttpErrorResponse({ status: 0 }));
      await expect(service.refreshTokens()).resolves.toBe(false);
      oauthService.refreshToken.mockRejectedValue(new Error('discovery timeout'));
      await expect(service.refreshTokens()).resolves.toBe(false);
      oauthService.refreshToken.mockRejectedValue(new HttpErrorResponse({ status: 503 }));
      await expect(service.refreshTokens()).resolves.toBe(false);

      expect(localStorage.getItem('atlas.oidc.refresh_token')).toBe('R1');
    });

    it('garde de route : jeton expiré renouvelé tant que le refresh token est là', async () => {
      oauthService.refreshToken.mockResolvedValue({});
      await expect(service.sessionReady()).resolves.toBe(true);

      localStorage.removeItem('atlas.oidc.refresh_token');
      expect(service.sessionReady()).toBe(false);
    });

    it('sans refresh token : rien à renouveler', async () => {
      localStorage.removeItem('atlas.oidc.refresh_token');

      await expect(service.refreshTokens()).resolves.toBe(false);
      expect(oauthService.refreshToken).not.toHaveBeenCalled();
    });

    it('après un 401, le jeton d’un autre onglet suffit', async () => {
      oauthService.hasValidAccessToken.mockReturnValue(true);
      oauthService.getAccessToken.mockReturnValue('nouveau');
      oauthService.getAccessTokenExpiration.mockReturnValue(Date.now() + 120_000);

      await expect(service.tokenAfterUnauthorized('ancien')).resolves.toBe('nouveau');
      expect(oauthService.refreshToken).not.toHaveBeenCalled();
    });

    it('après un 401 sur le jeton courant : renouvellement forcé', async () => {
      oauthService.hasValidAccessToken.mockReturnValue(true);
      oauthService.getAccessToken.mockReturnValue('courant');
      oauthService.getAccessTokenExpiration.mockReturnValue(Date.now() + 120_000);

      await service.tokenAfterUnauthorized('courant');

      expect(oauthService.refreshToken).toHaveBeenCalledTimes(1);
    });
  });

  describe('départ vers Keycloak', () => {
    it('Keycloak répond : passe en mode Keycloak et lance le code flow', async () => {
      await expect(service.loginWithKeycloak()).resolves.toBe(true);
      expect(oauthService.initCodeFlow).toHaveBeenCalled();
      expect(localStorage.getItem('auth_mode')).toBe('oidc');
    });

    it('Keycloak injoignable : false, sans navigation (la page affiche le message)', async () => {
      oauthService.loadDiscoveryDocument.mockRejectedValue(new Error('réseau'));

      await expect(service.loginWithKeycloak()).resolves.toBe(false);
      expect(oauthService.initCodeFlow).not.toHaveBeenCalled();
      expect(router.navigate).not.toHaveBeenCalled();
    });
  });

  describe('retour de Keycloak (/auth/callback)', () => {
    const at = (pathname: string, search: string) =>
      vi.spyOn(service as any, 'browserLocation').mockReturnValue({ pathname, search });

    it('erreur OIDC : page de connexion avec le motif', async () => {
      at('/auth/callback', '?error=access_denied&state=x');

      await service.init();

      expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { erreur: 'annulee' }, replaceUrl: true });
      expect(oauthService.tryLoginCodeFlow).not.toHaveBeenCalled();
    });

    it('state inconnu (lien rejoué) : motif « invalide »', async () => {
      at('/auth/callback', '?code=c&state=x');
      oauthService.tryLoginCodeFlow.mockRejectedValue(new Error('invalid_nonce_in_state'));

      await service.init();

      expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { erreur: 'invalide' }, replaceUrl: true });
    });

    it('succès : adresse de retour avec ses paramètres', async () => {
      at('/auth/callback', '?code=c&state=x');
      sessionStorage.setItem('returnUrl', '/pro/mandats?onglet=bourse');
      oauthService.hasValidAccessToken.mockReturnValue(true);
      oauthService.getAccessToken.mockReturnValue(buildJwt({ sub: 'u1', org_id: 'ORG-042', realm_access: { roles: ['AGENT'] } }));

      await service.init();

      expect(router.navigateByUrl).toHaveBeenCalledWith('/pro/mandats?onglet=bourse', { replaceUrl: true });
      expect(localStorage.getItem('auth_mode')).toBe('oidc');
      expect(localStorage.getItem('org_id')).toBe('ORG-042');
      expect(sessionStorage.getItem('returnUrl')).toBeNull();
    });

    it('adresse de retour vers une autre origine : espace du compte à la place', async () => {
      at('/auth/callback', '?code=c&state=x');
      sessionStorage.setItem('returnUrl', '//evil.example/x');
      oauthService.hasValidAccessToken.mockReturnValue(true);
      oauthService.getAccessToken.mockReturnValue(buildJwt({ sub: 'u1', org_id: 'ORG-042', realm_access: { roles: ['AGENT'] } }));

      await service.init();

      expect(router.navigateByUrl).toHaveBeenCalledWith('/pro/dashboard', { replaceUrl: true });
    });
  });

  it('lit un compte démo : rôles, utilisateur et organisation du jeton mock-demo', () => {
    const owner = DEMO_ACCOUNTS.find(a => a.sub === 'demo-owner-05')!;
    service.login(demoToken(owner));
    expect(service.getUserRoles()).toEqual(['OWNER']);
    expect(service.getUserId()).toBe('demo-owner-05');
    expect(service.hasRole('OWNER')).toBe(true);
  });
});
