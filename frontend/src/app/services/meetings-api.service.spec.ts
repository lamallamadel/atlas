import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { MeetingsApiService } from './meetings-api.service';

describe('MeetingsApiService', () => {
  let api: MeetingsApiService;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(MeetingsApiService);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lit les réunions par page et laisse l’écran montrer l’erreur', () => {
    api.list('PAST', 2).subscribe();
    const r = http.expectOne((q) => q.url === '/api/v1/meetings');
    expect(r.request.params.toString()).toBe('view=PAST&page=2&size=20');
    expect(r.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
  });

  it('demande les disponibilités sans la réunion modifiée', () => {
    api.availability('2026-12-29T09:00:00', '2026-12-29T10:00:00', 7).subscribe();
    expect(http.expectOne((q) => q.url === '/api/v1/meetings/availability').request.params.get('except')).toBe('7');
    api.availability('2026-12-29T09:00:00', '2026-12-29T10:00:00').subscribe();
    expect(http.expectOne((q) => q.url === '/api/v1/meetings/availability').request.params.has('except')).toBe(false);
  });

  it('répond, annule et retire une absence sur leurs adresses', () => {
    api.reply(7, 'DECLINED').subscribe();
    const reply = http.expectOne('/api/v1/meetings/7/reply');
    expect([reply.request.method, reply.request.body]).toEqual(['PUT', { reply: 'DECLINED' }]);
    api.cancel(7).subscribe();
    expect(http.expectOne('/api/v1/meetings/7/cancel').request.method).toBe('POST');
    api.removeAbsence(4).subscribe();
    expect(http.expectOne('/api/v1/absences/4').request.method).toBe('DELETE');
  });
});
