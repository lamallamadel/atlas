import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router } from '@angular/router';
import { OAuthService } from 'angular-oauth2-oidc';
import { OnboardingTourService } from './onboarding-tour.service';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';

describe('OnboardingTourService', () => {
  let service: OnboardingTourService;
  let mockRouter: AngularVitestPartialMock<Router>;

  beforeEach(() => {
    const routerSpy = {
      navigate: vi.fn().mockName('Router.navigate'),
      events: {
        pipe: vi.fn().mockReturnValue({
          subscribe: vi.fn()})}};
    const mockOAuthService = {
      initCodeFlow: vi.fn().mockName('OAuthService.initCodeFlow'),
      loadDiscoveryDocumentAndTryLogin: vi
        .fn()
        .mockName('OAuthService.loadDiscoveryDocumentAndTryLogin'),
      hasValidAccessToken: vi.fn().mockName('OAuthService.hasValidAccessToken'),
      configure: vi.fn().mockName('OAuthService.configure'),
      setStorage: vi.fn().mockName('OAuthService.setStorage'),
      logOut: vi.fn().mockName('OAuthService.logOut'),
      getAccessToken: vi.fn().mockName('OAuthService.getAccessToken')};

    TestBed.configureTestingModule({
      imports: [],
      providers: [
        OnboardingTourService,
        { provide: Router, useValue: routerSpy },
        { provide: OAuthService, useValue: mockOAuthService },
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]});

    service = TestBed.inject(OnboardingTourService);
    mockRouter = TestBed.inject(Router) as AngularVitestPartialMock<Router>;

    localStorage.clear();
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('does not sync tour progress before login (no anonymous call)', () => {
    const http = TestBed.inject(HttpTestingController);
    http.expectNone(r => r.url.includes('/tour-progress'));
    service.resetAllTours();
    http.expectNone(r => r.url.includes('/tour-progress'));
  });

  it('syncs tour progress under the signed-in user, never a shared id', () => {
    const http = TestBed.inject(HttpTestingController);
    const b64 = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '');
    localStorage.setItem(
      'auth_token',
      `x.${b64({ sub: 'demo-detroit-agent1', exp: Math.floor(Date.now() / 1000) + 3600 })}.sig`
    );
    service.resetAllTours();
    const req = http.expectOne('/api/v1/user-preferences/demo-detroit-agent1/tour-progress');
    expect(req.request.method).toBe('PUT');
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should check isTourCompleted returns false for unknown tours', () => {
    expect(service.isTourCompleted('test-tour')).toBe(false);
  });

  it('should check if tour is completed', () => {
    expect(service.isTourCompleted('non-existent')).toBe(false);
  });

  it('should reset specific tour', () => {
    localStorage.setItem(
      'onboarding_tour_progress',
      JSON.stringify({
        'test-tour': { completed: true }})
    );

    service.resetTour('test-tour');
    expect(service.isTourCompleted('test-tour')).toBe(false);
  });

  it('should reset all tours', () => {
    localStorage.setItem(
      'onboarding_tour_progress',
      JSON.stringify({
        tour1: { completed: true },
        tour2: { completed: true }})
    );
    localStorage.setItem(
      'onboarding_tour_analytics',
      JSON.stringify([
        { tourId: 'tour1', action: 'completed', timestamp: '2024-01-01' }])
    );

    service.resetAllTours();

    expect(service.isTourCompleted('tour1')).toBe(false);
    expect(service.isTourCompleted('tour2')).toBe(false);
    expect(service.getAnalytics().length).toBe(0);
  });

  it('should get analytics', () => {
    const mockAnalytics = [
      { tourId: 'tour1', action: 'started' as const, timestamp: '2024-01-01' }];
    localStorage.setItem(
      'onboarding_tour_analytics',
      JSON.stringify(mockAnalytics)
    );

    const analytics = service.getAnalytics();
    expect(analytics.length).toBe(1);
    expect(analytics[0].tourId).toBe('tour1');
  });

  it('should cancel current tour', () => {
    service.cancelCurrentTour();
    expect(service).toBeTruthy();
  });
  describe('démarrage automatique une seule fois', () => {
    it('une visite passée ou fermée ne se relance plus', () => {
      expect(service.wasTourSeen('dossier-detail')).toBe(false);
      (service as any).tourProgress['dossier-detail'] = { completed: false, skipped: true };
      expect(service.wasTourSeen('dossier-detail')).toBe(true);
      (service as any).tourProgress['dossier-creation'] = { completed: false, abandonedAt: '2026-11-23T00:00:00Z' };
      expect(service.wasTourSeen('dossier-creation')).toBe(true);
    });

    const signIn = () => {
      const b64 = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '');
      localStorage.setItem('auth_token', `x.${b64({ sub: 'agent-9', exp: Math.floor(Date.now() / 1000) + 3600 })}.sig`);
    };
    const URL_9 = '/api/v1/user-preferences/agent-9/tour-progress';

    it('n’ouvre pas une visite déjà passée sur un autre appareil, et n’efface rien sur le serveur', () => {
      vi.useFakeTimers();
      signIn();
      const http = TestBed.inject(HttpTestingController);
      const start = vi.spyOn(service, 'startDossierDetailTour').mockResolvedValue();
      (service as any).checkAutoStartTour('/pro/dossiers/12');
      vi.advanceTimersByTime(600);
      expect(start).not.toHaveBeenCalled();
      http.expectOne({ method: 'GET', url: URL_9 }).flush({ 'dossier-detail': { completed: false, skipped: true } });
      vi.advanceTimersByTime(600);
      expect(start).not.toHaveBeenCalled();
      http.expectNone({ method: 'PUT', url: URL_9 });
      vi.useRealTimers();
    });

    it('l’ouvre à un membre qui ne l’a jamais vue, une fois le serveur lu', () => {
      vi.useFakeTimers();
      signIn();
      const start = vi.spyOn(service, 'startDossierDetailTour').mockResolvedValue();
      (service as any).checkAutoStartTour('/pro/dossiers/12');
      TestBed.inject(HttpTestingController).expectOne({ method: 'GET', url: URL_9 }).flush({});
      vi.advanceTimersByTime(600);
      expect(start).toHaveBeenCalledTimes(1);
      vi.useRealTimers();
    });
  });
});
