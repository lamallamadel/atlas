import { TestBed } from '@angular/core/testing';
import {
  HttpTestingController,
  provideHttpClientTesting} from '@angular/common/http/testing';
import {
  HttpClient,
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';
import { HttpAuthInterceptor } from './http-auth.interceptor';
import { clearSupport, startSupport } from '../services/support-access';
import { AuthService } from '../services/auth.service';
import { HTTP_INTERCEPTORS } from '@angular/common/http';

describe('HttpAuthInterceptor', () => {
  let httpMock: HttpTestingController;
  let httpClient: HttpClient;
  let authService: AngularVitestPartialMock<AuthService>;

  beforeEach(() => {
    const authServiceSpy = {
      getToken: vi.fn().mockName('AuthService.getToken')};

    TestBed.configureTestingModule({
      imports: [],
      providers: [
        { provide: AuthService, useValue: authServiceSpy },
        {
          provide: HTTP_INTERCEPTORS,
          useClass: HttpAuthInterceptor,
          multi: true},
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]});

    httpMock = TestBed.inject(HttpTestingController);
    httpClient = TestBed.inject(HttpClient);
    authService = TestBed.inject(AuthService) as AngularVitestPartialMock<AuthService>;
    localStorage.clear();
  });

  afterEach(() => {
    httpMock.verify();
    localStorage.clear();
  });

  it('should attach Authorization header when token exists', () => {
    const testToken = 'test-jwt-token';
    authService.getToken.mockReturnValue(testToken);

    httpClient.get('/api/test').subscribe();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.get('Authorization')).toBe(
      `Bearer ${testToken}`
    );
    req.flush({});
  });

  it('accès support : envoie l’agence suivie, sans passer par le cache du service worker', () => {
    localStorage.setItem('org_id', 'DEMO-PLATFORM');
    startSupport({ orgId: 'AG-A', agencyName: 'Agence A', openedAt: '', expiresAt: '', remainingSeconds: 60 });
    httpClient.get('/api/v1/dossiers').subscribe();
    httpClient.get('/api/v1/admin/journal').subscribe();

    const agency = httpMock.expectOne('/api/v1/dossiers').request.headers;
    expect(agency.get('X-Org-Id')).toBe('AG-A');
    expect(agency.has('ngsw-bypass')).toBe(true);
    const platform = httpMock.expectOne('/api/v1/admin/journal').request.headers;
    expect(platform.get('X-Org-Id')).toBe('DEMO-PLATFORM');
    expect(platform.has('ngsw-bypass')).toBe(false);
    clearSupport();
  });

  it('should attach X-Org-Id header when org_id exists in localStorage', () => {
    const testOrgId = 'org-123';
    const testToken = 'test-jwt-token';
    authService.getToken.mockReturnValue(testToken);
    localStorage.setItem('org_id', testOrgId);

    httpClient.get('/api/test').subscribe();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.get('X-Org-Id')).toBe(testOrgId);
    req.flush({});
  });

  it('should attach both Authorization and X-Org-Id headers when both exist', () => {
    const testToken = 'test-jwt-token';
    const testOrgId = 'org-123';
    authService.getToken.mockReturnValue(testToken);
    localStorage.setItem('org_id', testOrgId);

    httpClient.get('/api/users').subscribe();

    const req = httpMock.expectOne('/api/users');
    expect(req.request.headers.get('Authorization')).toBe(
      `Bearer ${testToken}`
    );
    expect(req.request.headers.get('X-Org-Id')).toBe(testOrgId);
    req.flush({});
  });

  it('should not attach Authorization header when token does not exist', () => {
    authService.getToken.mockReturnValue(null);

    httpClient.get('/api/test').subscribe();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
  });

  it('should attach default X-Org-Id header when token exists but org_id is missing', () => {
    const testToken = 'test-jwt-token';
    authService.getToken.mockReturnValue(testToken);

    httpClient.get('/api/test').subscribe();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.get('X-Org-Id')).toBe('ORG-001');
    req.flush({});
  });

  it('should not modify requests to non-API URLs', () => {
    const testToken = 'test-jwt-token';
    authService.getToken.mockReturnValue(testToken);
    localStorage.setItem('org_id', 'org-123');

    httpClient.get('/assets/config.json').subscribe();

    const req = httpMock.expectOne('/assets/config.json');
    expect(req.request.headers.has('Authorization')).toBe(false);
    expect(req.request.headers.has('X-Org-Id')).toBe(false);
    req.flush({});
  });

  it('should only intercept requests with /api/ in URL', () => {
    const testToken = 'test-jwt-token';
    authService.getToken.mockReturnValue(testToken);

    httpClient.get('https://external-service.com/data').subscribe();

    const req = httpMock.expectOne('https://external-service.com/data');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
  });
});
