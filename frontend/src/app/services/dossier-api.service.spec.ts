import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DossierApiService, DossierStatus, DossierCreateRequest } from './dossier-api.service';
import { provideHttpClient, withInterceptorsFromDi } from '@angular/common/http';

describe('DossierApiService', () => {
  let service: DossierApiService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
    imports: [],
    providers: [DossierApiService, provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]
});
    service = TestBed.inject(DossierApiService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should call GET for list endpoint', () => {
    const mockPage = {
      content: [],
      pageable: {
        sort: { empty: true, sorted: false, unsorted: true },
        offset: 0,
        pageNumber: 0,
        pageSize: 10,
        paged: true,
        unpaged: false
      },
      last: true,
      totalPages: 1,
      totalElements: 0,
      size: 10,
      number: 0,
      sort: { empty: true, sorted: false, unsorted: true },
      first: true,
      numberOfElements: 0,
      empty: true
    };

    service.list().subscribe(response => {
      expect(response).toEqual(mockPage);
    });

    const req = httpMock.expectOne('/api/v1/dossiers');
    expect(req.request.method).toBe('GET');
    req.flush(mockPage);
  });

  it('should call GET for list endpoint with params', () => {
    const mockPage = {
      content: [],
      pageable: {
        sort: { empty: true, sorted: false, unsorted: true },
        offset: 0,
        pageNumber: 0,
        pageSize: 10,
        paged: true,
        unpaged: false
      },
      last: true,
      totalPages: 1,
      totalElements: 0,
      size: 10,
      number: 0,
      sort: { empty: true, sorted: false, unsorted: true },
      first: true,
      numberOfElements: 0,
      empty: true
    };

    service.list({ status: DossierStatus.NEW, leadPhone: '123456', annonceId: 1, page: 1, size: 20 }).subscribe(response => {
      expect(response).toEqual(mockPage);
    });

    const req = httpMock.expectOne(request => 
      request.url === '/api/v1/dossiers' && 
      request.params.get('status') === 'NEW' &&
      request.params.get('leadPhone') === '123456' &&
      request.params.get('annonceId') === '1' &&
      request.params.get('page') === '1' &&
      request.params.get('size') === '20'
    );
    expect(req.request.method).toBe('GET');
    req.flush(mockPage);
  });

  it('should call GET for getById endpoint', () => {
    const mockDossier = {
      id: 1,
      orgId: 'org1',
      annonceId: 1,
      leadPhone: '123456789',
      leadName: 'John Doe',
      leadSource: 'web',
      status: DossierStatus.NEW,
      createdAt: '2024-01-01T00:00:00Z',
      updatedAt: '2024-01-01T00:00:00Z',
      createdBy: 'user1',
      updatedBy: 'user1'
    };

    service.getById(1).subscribe(response => {
      expect(response).toEqual(mockDossier);
    });

    const req = httpMock.expectOne('/api/v1/dossiers/1');
    expect(req.request.method).toBe('GET');
    req.flush(mockDossier);
  });

  it('should call POST for create endpoint', () => {
    const createRequest: DossierCreateRequest = {
      annonceId: 1,
      leadPhone: '123456789',
      leadName: 'John Doe',
      leadSource: 'web'
    };

    const mockResponse = {
      id: 1,
      orgId: 'org1',
      ...createRequest,
      status: DossierStatus.NEW,
      createdAt: '2024-01-01T00:00:00Z',
      updatedAt: '2024-01-01T00:00:00Z',
      createdBy: 'user1',
      updatedBy: 'user1'
    };

    service.create(createRequest).subscribe(response => {
      expect(response).toEqual(mockResponse);
    });

    const req = httpMock.expectOne('/api/v1/dossiers');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(createRequest);
    req.flush(mockResponse);
  });

  it('should call PATCH for patchStatus endpoint', () => {
    const mockResponse = {
      id: 1,
      orgId: 'org1',
      status: DossierStatus.QUALIFIED,
      createdAt: '2024-01-01T00:00:00Z',
      updatedAt: '2024-01-01T01:00:00Z',
      createdBy: 'user1',
      updatedBy: 'user1'
    };

    service.patchStatus(1, DossierStatus.QUALIFIED).subscribe(response => {
      expect(response).toEqual(mockResponse);
    });

    const req = httpMock.expectOne('/api/v1/dossiers/1/status');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ status: DossierStatus.QUALIFIED });
    req.flush(mockResponse);
  });

  it('la liste envoie le type et l’étape exacte (SF-03 EX-CRM-050)', () => {
    service.list({ caseType: 'CRM_MANDATE_SALE', statusCode: 'CRM_OFFER_RECEIVED' }).subscribe();
    const req = httpMock.expectOne(r => r.url === '/api/v1/dossiers');
    expect(req.request.params.get('caseType')).toBe('CRM_MANDATE_SALE');
    expect(req.request.params.get('statusCode')).toBe('CRM_OFFER_RECEIVED');
    expect(req.request.params.has('status')).toBe(false);
    req.flush({ content: [] });
  });

  it('les compteurs partent en une requête, avec les critères renseignés seulement (SF-03 EX-CRM-049)', () => {
    const facets = { total: 3, types: [{ caseType: 'CRM_LEAD_BUY', count: 3 }], statuses: [], stages: [] };
    let received: unknown;
    service.facets({ q: 'salma', assignee: 'me', annonceId: 7, caseType: undefined, leadSource: '' }).subscribe(f => (received = f));
    const req = httpMock.expectOne(r => r.url === '/api/v1/dossiers/facets');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.keys().sort()).toEqual(['annonceId', 'assignee', 'q']);
    expect(req.request.params.get('annonceId')).toBe('7');
    req.flush(facets);
    expect(received).toEqual(facets);
  });

  it('les résumés d’une page partent en une requête, sans notification d’échec (SF-03 EX-CRM-051)', () => {
    const summaries = [{ id: 4, caseType: 'CRM_LEAD_BUY', subject: null, amount: null, next: null }];
    let received: unknown;
    service.summaries([4, 9, 12]).subscribe(s => (received = s));
    const req = httpMock.expectOne(r => r.url === '/api/v1/dossiers/summaries');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('ids')).toBe('4,9,12');
    expect(req.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
    req.flush(summaries);
    expect(received).toEqual(summaries);
  });
});
