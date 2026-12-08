import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TaskApiService } from './task-api.service';
import { provideHttpClient, withInterceptorsFromDi } from '@angular/common/http';

describe('TaskApiService', () => {
  let service: TaskApiService;

  beforeEach(() => {
    TestBed.configureTestingModule({
    imports: [],
    providers: [provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]
});
    service = TestBed.inject(TaskApiService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('reopens a completed task through the route the backend has', () => {
    const http = TestBed.inject(HttpTestingController);

    service.uncomplete(42).subscribe();

    // Avant : /uncomplete, route absente du backend (404 quand on décochait une tâche).
    const req = http.expectOne('/api/v1/tasks/42/reopen');
    expect(req.request.method).toBe('POST');
    req.flush({ id: 42, status: 'TODO' });
    http.verify();
  });
});
