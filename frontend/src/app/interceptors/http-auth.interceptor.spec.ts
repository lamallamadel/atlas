import { TestBed } from '@angular/core/testing';
import {
  HttpTestingController,
  provideHttpClientTesting} from '@angular/common/http/testing';
import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';
import { HttpAuthInterceptor } from './http-auth.interceptor';
import { clearSupport, startSupport } from '../services/support-access';
import { AuthService } from '../services/auth.service';
import { HTTP_INTERCEPTORS } from '@angular/common/http';

/** Le jeton est obtenu de façon asynchrone (renouvellement éventuel) : on laisse passer la file. */
const settle = () => new Promise(resolve => setTimeout(resolve, 0));

describe('HttpAuthInterceptor', () => {
  let httpMock: HttpTestingController;
  let httpClient: HttpClient;
  let authService: {
    validToken: ReturnType<typeof vi.fn>;
    tokenAfterUnauthorized: ReturnType<typeof vi.fn>;
    getOrgId: ReturnType<typeof vi.fn>;
    isOidcMode: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    authService = {
      validToken: vi.fn().mockResolvedValue(null),
      tokenAfterUnauthorized: vi.fn().mockResolvedValue(null),
      getOrgId: vi.fn(() => localStorage.getItem('org_id')),
      isOidcMode: vi.fn().mockReturnValue(false)};

    TestBed.configureTestingModule({
      imports: [],
      providers: [
        { provide: AuthService, useValue: authService },
        {
          provide: HTTP_INTERCEPTORS,
          useClass: HttpAuthInterceptor,
          multi: true},
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]});

    httpMock = TestBed.inject(HttpTestingController);
    httpClient = TestBed.inject(HttpClient);
    localStorage.clear();
  });

  afterEach(() => {
    httpMock.verify();
    localStorage.clear();
  });

  it('should attach Authorization header when token exists', async () => {
    authService.validToken.mockResolvedValue('test-jwt-token');

    httpClient.get('/api/test').subscribe();
    await settle();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.get('Authorization')).toBe('Bearer test-jwt-token');
    req.flush({});
  });

  it('accès support : envoie l’agence suivie, sans passer par le cache du service worker', async () => {
    localStorage.setItem('org_id', 'DEMO-PLATFORM');
    startSupport({ orgId: 'AG-A', agencyName: 'Agence A', openedAt: '', expiresAt: '', remainingSeconds: 60 });
    httpClient.get('/api/v1/dossiers').subscribe();
    httpClient.get('/api/v1/admin/journal').subscribe();
    await settle();

    const agency = httpMock.expectOne('/api/v1/dossiers').request.headers;
    expect(agency.get('X-Org-Id')).toBe('AG-A');
    expect(agency.has('ngsw-bypass')).toBe(true);
    const platform = httpMock.expectOne('/api/v1/admin/journal').request.headers;
    expect(platform.get('X-Org-Id')).toBe('DEMO-PLATFORM');
    expect(platform.has('ngsw-bypass')).toBe(false);
    clearSupport();
  });

  it('envoie l’agence donnée par AuthService (claim du jeton en mode Keycloak)', async () => {
    authService.validToken.mockResolvedValue('test-jwt-token');
    authService.getOrgId.mockReturnValue('org-123');

    httpClient.get('/api/users').subscribe();
    await settle();

    const req = httpMock.expectOne('/api/users');
    expect(req.request.headers.get('Authorization')).toBe('Bearer test-jwt-token');
    expect(req.request.headers.get('X-Org-Id')).toBe('org-123');
    req.flush({});
  });

  it('should not attach Authorization header when token does not exist', async () => {
    httpClient.get('/api/test').subscribe();
    await settle();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
  });

  it('should attach default X-Org-Id header when org is unknown', async () => {
    authService.validToken.mockResolvedValue('test-jwt-token');

    httpClient.get('/api/test').subscribe();
    await settle();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.get('X-Org-Id')).toBe('ORG-001');
    req.flush({});
  });

  it('should not modify requests to non-API URLs', () => {
    authService.validToken.mockResolvedValue('test-jwt-token');

    httpClient.get('/assets/config.json').subscribe();

    const req = httpMock.expectOne('/assets/config.json');
    expect(req.request.headers.has('Authorization')).toBe(false);
    expect(req.request.headers.has('X-Org-Id')).toBe(false);
    expect(authService.validToken).not.toHaveBeenCalled();
    req.flush({});
  });

  it('should only intercept requests with /api/ in URL', () => {
    httpClient.get('https://external-service.com/data').subscribe();

    const req = httpMock.expectOne('https://external-service.com/data');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
  });

  it('401 : un seul renouvellement, puis l’appel est rejoué avec le nouveau jeton', async () => {
    authService.validToken.mockResolvedValue('ancien');
    authService.tokenAfterUnauthorized.mockResolvedValue('nouveau');
    const result = vi.fn();

    httpClient.get('/api/v1/me').subscribe(result);
    await settle();
    httpMock.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    await settle();

    const retry = httpMock.expectOne('/api/v1/me');
    expect(retry.request.headers.get('Authorization')).toBe('Bearer nouveau');
    expect(authService.tokenAfterUnauthorized).toHaveBeenCalledWith('ancien');
    retry.flush({ ok: true });
    expect(result).toHaveBeenCalledWith({ ok: true });
  });

  it('401 et renouvellement refusé : l’erreur remonte, pas de nouvel essai', async () => {
    authService.validToken.mockResolvedValue('ancien');
    authService.tokenAfterUnauthorized.mockResolvedValue(null);
    const failure = vi.fn();

    httpClient.get('/api/v1/me').subscribe({ error: failure });
    await settle();
    httpMock.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    await settle();

    httpMock.expectNone('/api/v1/me');
    expect(failure).toHaveBeenCalledTimes(1);
    expect((failure.mock.calls[0][0] as HttpErrorResponse).status).toBe(401);
  });

  it('401 sans jeton (appel public) : pas de renouvellement', async () => {
    const failure = vi.fn();

    httpClient.get('/api/v1/portal/x').subscribe({ error: failure });
    await settle();
    httpMock.expectOne('/api/v1/portal/x').flush(null, { status: 401, statusText: 'Unauthorized' });
    await settle();

    expect(authService.tokenAfterUnauthorized).not.toHaveBeenCalled();
    expect(failure).toHaveBeenCalledTimes(1);
  });

  it('403 : rendu tel quel', async () => {
    authService.validToken.mockResolvedValue('jeton');
    const failure = vi.fn();

    httpClient.get('/api/v1/admin/x').subscribe({ error: failure });
    await settle();
    httpMock.expectOne('/api/v1/admin/x').flush(null, { status: 403, statusText: 'Forbidden' });
    await settle();

    expect(authService.tokenAfterUnauthorized).not.toHaveBeenCalled();
    expect(failure).toHaveBeenCalledTimes(1);
  });
});
