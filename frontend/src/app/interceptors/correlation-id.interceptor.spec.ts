import { TestBed } from '@angular/core/testing';
import {
  HttpTestingController,
  provideHttpClientTesting} from '@angular/common/http/testing';
import {
  HttpClient,
  HttpContext,
  HTTP_INTERCEPTORS,
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';
import { Router } from '@angular/router';
import { DsToastService } from '../design-system/primitives/ds-toast/ds-toast.service';
import { SILENT_HTTP_ERRORS, CorrelationIdInterceptor, forbiddenMessage } from './correlation-id.interceptor';
import { PAGE_LOADER, activeSupport, startSupport } from '../services/support-access';
import { AuthService } from '../services/auth.service';
import { NotificationService } from '../services/notification.service';
import { AgencyAccessService } from '../services/agency-access.service';

describe('CorrelationIdInterceptor', () => {
  let httpMock: HttpTestingController;
  let httpClient: HttpClient;
  let router: AngularVitestPartialMock<Router>;
  let toastService: AngularVitestPartialMock<NotificationService>;
  let authServiceSpy: AngularVitestPartialMock<AuthService>;
  const pageLoader = vi.fn();

  beforeEach(() => {
    const routerSpy = {
      navigate: vi.fn().mockName('Router.navigate'),
      url: '/pro/dashboard'};
    const toastServiceSpy = {
      success: vi.fn().mockName('NotificationService.success'),
      error: vi.fn().mockName('NotificationService.error'),
      warning: vi.fn().mockName('NotificationService.warning'),
      info: vi.fn().mockName('NotificationService.info')};
    const authSpy = {
      handleSessionExpired: vi
        .fn()
        .mockName('AuthService.handleSessionExpired'),
      hasRole: vi.fn().mockReturnValue(false)};

    TestBed.configureTestingModule({
      imports: [],
      providers: [
        { provide: Router, useValue: routerSpy },
        { provide: NotificationService, useValue: toastServiceSpy },
        { provide: AuthService, useValue: authSpy },
        { provide: DsToastService, useValue: { blocked: vi.fn() } },
        { provide: PAGE_LOADER, useValue: pageLoader },
        { provide: AgencyAccessService, useValue: { markReadOnly: vi.fn() } },
        {
          provide: HTTP_INTERCEPTORS,
          useClass: CorrelationIdInterceptor,
          multi: true},
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]});

    httpMock = TestBed.inject(HttpTestingController);
    httpClient = TestBed.inject(HttpClient);
    router = TestBed.inject(Router) as AngularVitestPartialMock<Router>;
    toastService = TestBed.inject(
      NotificationService
    ) as AngularVitestPartialMock<NotificationService>;
    authServiceSpy = TestBed.inject(AuthService) as AngularVitestPartialMock<AuthService>;
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('should add X-Correlation-Id header to requests', () => {
    httpClient.get('/api/test').subscribe();

    const req = httpMock.expectOne('/api/test');
    expect(req.request.headers.has('X-Correlation-Id')).toBe(true);
    expect(req.request.headers.get('X-Correlation-Id')).toMatch(
      /^\d+-[a-z0-9]+$/
    );
    req.flush({});
  });

  it('should not add X-Correlation-Id to non-API requests', () => {
    httpClient.get('/assets/config.json').subscribe();

    const req = httpMock.expectOne('/assets/config.json');
    expect(req.request.headers.has('X-Correlation-Id')).toBe(false);
    req.flush({});
  });

  describe('error handling', () => {
    it('should show error toast and trigger session expired on 401 error', () => {
      httpClient.get('/api/test').subscribe({
        next: () => expect.fail('should have failed with 401 error'),
        error: (error) => {
          expect(error.status).toBe(401);
        }});

      const req = httpMock.expectOne('/api/test');
      req.flush('Unauthorized', { status: 401, statusText: 'Unauthorized' });
      httpMock.verify();

      expect(toastService.error).toHaveBeenCalledWith(
        'Votre session a expiré. Reconnectez-vous pour continuer : ce qui a été enregistré n’est pas perdu.',
        'Reconnecter',
        expect.any(Function),
        false
      );
    });

    it('402 : un seul avis de lecture seule, avec le lien vers l’abonnement pour l’admin seulement', () => {
      const toasts = TestBed.inject(DsToastService) as unknown as { blocked: ReturnType<typeof vi.fn> };
      const fail = () => {
        httpClient.post('/api/v1/dossiers', {}).subscribe({ error: () => undefined });
        httpMock.expectOne('/api/v1/dossiers').flush({ code: 'SUBSCRIPTION_READ_ONLY' }, { status: 402, statusText: 'Payment Required' });
      };
      fail();
      expect(toasts.blocked).toHaveBeenLastCalledWith(expect.stringContaining('L’administrateur de l’agence doit régler l’abonnement'), undefined);
      authServiceSpy.hasRole.mockReturnValue(true);
      fail();
      expect(toasts.blocked).toHaveBeenLastCalledWith(expect.stringContaining('avant le règlement de l’abonnement'), expect.objectContaining({ label: 'Voir l’abonnement' }));
      expect(toastService.warning).not.toHaveBeenCalled();
      // Les boutons d'écriture de l'écran passent en lecture seule sans recharger la page.
      const access = TestBed.inject(AgencyAccessService) as unknown as { markReadOnly: ReturnType<typeof vi.fn> };
      expect(access.markReadOnly).toHaveBeenCalledWith(authServiceSpy);
    });

    it('402 d’une requête silencieuse : pas d’avis, mais les boutons passent en lecture seule', () => {
      const toasts = TestBed.inject(DsToastService) as unknown as { blocked: ReturnType<typeof vi.fn> };
      const access = TestBed.inject(AgencyAccessService) as unknown as { markReadOnly: ReturnType<typeof vi.fn> };
      httpClient.post('/api/v1/meetings', {}, { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) }).subscribe({ error: () => undefined });
      httpMock.expectOne('/api/v1/meetings').flush({ code: 'SUBSCRIPTION_READ_ONLY' }, { status: 402, statusText: 'Payment Required' });
      expect(access.markReadOnly).toHaveBeenCalledWith(authServiceSpy);
      expect(toasts.blocked).not.toHaveBeenCalled();
    });

    it('should handle 403 Forbidden error with toast', () => {
      httpClient.get('/api/admin').subscribe({
        next: () => expect.fail('should have failed with 403 error'),
        error: (error) => {
          expect(error.status).toBe(403);
        }});

      const req = httpMock.expectOne('/api/admin');
      req.flush('Forbidden', { status: 403, statusText: 'Forbidden' });
      httpMock.verify();

      expect(toastService.error).toHaveBeenCalledWith(
        'Votre rôle ne permet pas cette action. Demandez à un responsable de l’agence si vous en avez besoin.',
        'Fermer',
        undefined,
        false
      );
    });

    it('403 sans agence dans le jeton : une page qui explique, pas d’avis à chaque requête', () => {
      httpClient.get('/api/v1/dossiers').subscribe({ error: () => undefined });
      httpClient.get('/api/v1/tasks').subscribe({ error: () => undefined });

      const problem = { status: 403, code: 'ORG_CLAIM_MISSING', detail: 'sans agence' };
      httpMock.expectOne('/api/v1/dossiers').flush(problem, { status: 403, statusText: 'Forbidden' });
      (router as unknown as { url: string }).url = '/access-denied?raison=agence';
      httpMock.expectOne('/api/v1/tasks').flush(problem, { status: 403, statusText: 'Forbidden' });
      httpMock.verify();

      expect(router.navigate).toHaveBeenCalledTimes(1);
      expect(router.navigate).toHaveBeenCalledWith(['/access-denied'], {
        queryParams: { raison: 'agence' }, replaceUrl: true });
      expect(toastService.error).not.toHaveBeenCalled();
    });

    it('403 organisation suspendue : une seule page qui explique', () => {
      httpClient.get('/api/v1/dossiers').subscribe({ error: () => undefined });
      httpClient.get('/api/v1/tasks').subscribe({ error: () => undefined });

      const problem = { status: 403, code: 'ORG_SUSPENDED', detail: 'suspendu' };
      httpMock.expectOne('/api/v1/dossiers').flush(problem, { status: 403, statusText: 'Forbidden' });
      (router as unknown as { url: string }).url = '/access-denied?raison=suspendue';
      httpMock.expectOne('/api/v1/tasks').flush(problem, { status: 403, statusText: 'Forbidden' });

      expect(router.navigate).toHaveBeenCalledTimes(1);
      expect(router.navigate).toHaveBeenCalledWith(['/access-denied'], {
        queryParams: { raison: 'suspendue' }, replaceUrl: true });
      expect(toastService.error).not.toHaveBeenCalled();
    });

    it('accès support terminé : retour à la fiche de l’agence, une seule fois, sans avis d’erreur', () => {
      startSupport({ orgId: 'AG-A', agencyName: 'Agence A', openedAt: '', expiresAt: '', remainingSeconds: 60 });
      httpClient.get('/api/v1/dossiers').subscribe({ error: () => undefined });
      httpClient.get('/api/v1/tasks').subscribe({ error: () => undefined });
      const problem = { status: 403, code: 'SUPPORT_ACCESS_REQUIRED', detail: 'x' };
      httpMock.expectOne('/api/v1/dossiers').flush(problem, { status: 403, statusText: 'Forbidden' });
      httpMock.expectOne('/api/v1/tasks').flush(problem, { status: 403, statusText: 'Forbidden' });

      expect(activeSupport()).toBeNull();
      expect(pageLoader).toHaveBeenCalledTimes(1);
      expect(pageLoader).toHaveBeenCalledWith('/plateforme/organisations/AG-A?acces=expire');
    });

    it('accès support : une écriture refusée dit que rien n’a été modifié', () => {
      httpClient.post('/api/v1/dossiers', {}).subscribe({ error: () => undefined });
      httpMock.expectOne('/api/v1/dossiers').flush({ status: 403, code: 'SUPPORT_READ_ONLY', detail: 'x' }, { status: 403, statusText: 'Forbidden' });
      const toasts = TestBed.inject(DsToastService) as unknown as { blocked: ReturnType<typeof vi.fn> };
      expect(toasts.blocked).toHaveBeenCalledWith(expect.stringContaining('lecture seule'));
      expect(toastService.error).not.toHaveBeenCalled();
    });

    it('should handle 400 Bad Request error', () => {
      httpClient.post('/api/data', {}).subscribe({
        next: () => expect.fail('should have failed with 400 error'),
        error: (error) => {
          expect(error.status).toBe(400);
        }});

      const req = httpMock.expectOne('/api/data');
      req.flush(
        { detail: 'Invalid data' },
        { status: 400, statusText: 'Bad Request' }
      );
      httpMock.verify();

      expect(toastService.error).toHaveBeenCalledWith('Invalid data', 'Fermer', undefined, false);
    });

    it('should handle 404 Not Found error', () => {
      httpClient.get('/api/item/999').subscribe({
        next: () => expect.fail('should have failed with 404 error'),
        error: (error) => {
          expect(error.status).toBe(404);
        }});

      const req = httpMock.expectOne('/api/item/999');
      req.flush(
        { detail: 'Resource not found' },
        { status: 404, statusText: 'Not Found' }
      );
      httpMock.verify();

      expect(toastService.error).toHaveBeenCalledWith(
        'Resource not found',
        'Fermer',
        undefined,
        false
      );
    });

    it('should handle 409 Conflict error with retry action', () => {
      httpClient.post('/api/resource', {}).subscribe({
        next: () => expect.fail('should have failed with 409 error'),
        error: (error) => {
          expect(error.status).toBe(409);
        }});

      const req = httpMock.expectOne('/api/resource');
      req.flush(
        { detail: 'Resource already exists' },
        { status: 409, statusText: 'Conflict' }
      );
      httpMock.verify();

      expect(toastService.warning).toHaveBeenCalledWith(
        'Resource already exists',
        'Réessayer',
        expect.any(Function),
        false
      );
    });

    it('should handle 500 Internal Server Error with retry action', () => {
      httpClient.get('/api/test').subscribe({
        next: () => expect.fail('should have failed with 500 error'),
        error: (error) => {
          expect(error.status).toBe(500);
        }});

      const req = httpMock.expectOne('/api/test');
      req.flush(
        { detail: 'Internal error occurred' },
        { status: 500, statusText: 'Internal Server Error' }
      );
      httpMock.verify();

      expect(toastService.error).toHaveBeenCalledWith(
        'Internal error occurred',
        'Réessayer',
        expect.any(Function),
        false
      );
    });

    it('should handle network errors (status 0)', () => {
      httpClient.get('/api/test').subscribe({
        next: () => expect.fail('should have failed with network error'),
        error: (error) => {
          expect(error.status).toBe(0);
        }});

      const req = httpMock.expectOne('/api/test');
      req.error(new ErrorEvent('Network error'), { status: 0 });
      httpMock.verify();

      expect(toastService.error).toHaveBeenCalledWith(
        'Connexion perdue. Vérifiez votre accès à Internet, puis réessayez.',
        'Réessayer',
        expect.any(Function),
        false
      );
    });
  });

  describe('correlation ID', () => {
    it('should generate unique correlation IDs for different requests', () => {
      httpClient.get('/api/test1').subscribe();
      httpClient.get('/api/test2').subscribe();

      const req1 = httpMock.expectOne('/api/test1');
      const req2 = httpMock.expectOne('/api/test2');

      const correlationId1 = req1.request.headers.get('X-Correlation-Id');
      const correlationId2 = req2.request.headers.get('X-Correlation-Id');

      expect(correlationId1).toBeTruthy();
      expect(correlationId2).toBeTruthy();
      expect(correlationId1).not.toBe(correlationId2);

      req1.flush({});
      req2.flush({});
    });
  });
});

describe('forbiddenMessage', () => {
  it('nomme le module coupé pour l’agence', () => {
    expect(forbiddenMessage('FEATURE_DISABLED: le module « Coopératives » n\'est pas activé pour votre agence (module.coop).'))
      .toBe('Le module « Coopératives » n’est pas activé pour votre agence.');
  });

  it('nomme le niveau qui inclut la fonction', () => {
    expect(forbiddenMessage('PLAN_UPGRADE_REQUIRED: « Parcours » est inclus à partir du niveau Premium (module.journey). L\'administrateur change de niveau dans Paramètres → Abonnement.'))
      .toBe('« Parcours » est inclus à partir du niveau Premium. L’administrateur peut changer de niveau dans Paramètres → Abonnement.');
    expect(forbiddenMessage('PLAN_UPGRADE_REQUIRED')).toContain('pas incluse dans le niveau de votre agence');
  });

  it('parle du rôle pour les autres refus', () => {
    expect(forbiddenMessage(undefined)).toContain('Votre rôle ne permet pas cette action');
    expect(forbiddenMessage('Forbidden')).toContain('Votre rôle ne permet pas cette action');
  });
});
