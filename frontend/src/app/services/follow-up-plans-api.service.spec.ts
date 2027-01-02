import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { FollowUpPlansApiService } from './follow-up-plans-api.service';

describe('FollowUpPlansApiService', () => {
  let service: FollowUpPlansApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(FollowUpPlansApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lit les plans proposés, pour mes dossiers ou pour toute l’agence, sans notification globale', () => {
    service.toValidate(true).subscribe();
    const mine = http.expectOne((r) => r.url === '/api/v1/follow-up-plans');
    expect(mine.request.method).toBe('GET');
    expect(mine.request.params.get('status')).toBe('PROPOSED');
    expect(mine.request.params.get('mine')).toBe('true');
    expect(mine.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
    mine.flush({ enabled: true, plans: [] });

    service.toValidate(false).subscribe();
    const all = http.expectOne((r) => r.url === '/api/v1/follow-up-plans');
    expect(all.request.params.get('mine')).toBe('false');
    all.flush({ enabled: true, plans: [] });
  });

  it('lit le plan d’un dossier et écarte un plan', () => {
    service.of(12).subscribe();
    const read = http.expectOne('/api/v1/dossiers/12/follow-up-plan');
    expect(read.request.method).toBe('GET');
    expect(read.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
    read.flush({ enabled: true, plan: null });

    service.dismiss(7).subscribe();
    const dismissed = http.expectOne('/api/v1/follow-up-plans/7/dismiss');
    expect(dismissed.request.method).toBe('POST');
    expect(dismissed.request.body).toBeNull();
    expect(dismissed.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
    dismissed.flush(null);
  });
});
