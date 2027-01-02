import type { Mock, MockedObject } from 'vitest';
import { Component, Pipe, PipeTransform, input } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router } from '@angular/router';
import { Observable, Subject, of, throwError, EMPTY } from 'rxjs';

import { AnnonceDetailComponent } from './annonce-detail.component';
import {
  AnnonceApiService,
  AnnonceResponse,
  AnnonceStatus} from '../../services/annonce-api.service';
import { RecentNavigationService } from '../../services/recent-navigation.service';
import { ListingAlertApiService } from '../../services/listing-alert-api.service';
import { ValuationApiService, VALUATION_FEATURE } from '../../services/valuation-api.service';
import { FeatureService } from '../../services/feature.service';

@Component({
  selector: 'app-badge-status',
  template: ''})
class BadgeStatusStubComponent {
  readonly status = input<any>();
  readonly entityType = input<any>();
}

@Pipe({ name: 'dateFormat' })
class DateFormatPipeStub implements PipeTransform {
  transform(value: any): any {
    return value;
  }
}

@Pipe({ name: 'priceFormat' })
class PriceFormatPipeStub implements PipeTransform {
  transform(value: any): any {
    return value;
  }
}

describe('AnnonceDetailComponent', () => {
  let component: AnnonceDetailComponent;
  let fixture: ComponentFixture<AnnonceDetailComponent>;
  let mockAnnonceApiService: AngularVitestPartialMock<AnnonceApiService>;
  let listingAlerts: { list: Mock };
  let valuations: { page: Mock };
  let syndication = true;
  let valuation = false;
  let tab: string | null = null;
  let mockRouter: AngularVitestPartialMock<Router>;
  let mockActivatedRoute: {
    paramMap: Observable<unknown>;
    snapshot: {
      queryParamMap: { get: () => string | null };
      paramMap: {
        get: Mock;
      };
    };
  };

  const mockAnnonce: AnnonceResponse = {
    id: 1,
    orgId: 'ORG-001',
    title: 'Test Annonce',
    description: 'Test Description',
    category: 'Test Category',
    city: 'Test City',
    price: 100.5,
    currency: 'EUR',
    status: AnnonceStatus.PUBLISHED,
    createdAt: '2024-01-01T10:00:00Z',
    updatedAt: '2024-01-02T10:00:00Z',
    createdBy: 'user1',
    updatedBy: 'user1'};

  beforeEach(async () => {
    mockAnnonceApiService = {
      getById: vi.fn().mockName('AnnonceApiService.getById'),
      getPublication: vi.fn().mockReturnValue(of({ openReports: 2 })),
      work: vi.fn().mockReturnValue(of([])),
      printableSheet: vi.fn().mockName('AnnonceApiService.printableSheet')};
    listingAlerts = { list: vi.fn().mockReturnValue(of({ running: true, readable: true, alerts: [] })) };
    valuations = { page: vi.fn().mockReturnValue(of({ running: true, readable: true, count: 0 })) };
    syndication = true;
    valuation = false;
    mockRouter = {
      navigate: vi.fn().mockName('Router.navigate'),
      events: EMPTY};
    mockActivatedRoute = {
      paramMap: of(null),
      snapshot: {
        queryParamMap: { get: () => tab },
        paramMap: {
          get: vi.fn().mockReturnValue('1')}}};

    const mockRecentNavService = {
      addRecentItem: vi.fn().mockName('RecentNavigationService.addRecentItem')};

    await TestBed.configureTestingModule({
      imports: [
        AnnonceDetailComponent,
        BadgeStatusStubComponent,
        DateFormatPipeStub,
        PriceFormatPipeStub],
      providers: [
        { provide: AnnonceApiService, useValue: mockAnnonceApiService },
        { provide: Router, useValue: mockRouter },
        { provide: ActivatedRoute, useValue: mockActivatedRoute },
        { provide: RecentNavigationService, useValue: mockRecentNavService },
        { provide: ListingAlertApiService, useValue: listingAlerts },
        { provide: ValuationApiService, useValue: valuations },
        { provide: FeatureService, useValue: { isEnabled: (key: string) => (key === VALUATION_FEATURE ? valuation : syndication) } }]}).compileComponents();

    fixture = TestBed.createComponent(AnnonceDetailComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should load annonce on init', () => {
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));

    component.ngOnInit();

    expect(mockAnnonceApiService.getById).toHaveBeenCalledWith(1);
    expect(component.annonce).toEqual(mockAnnonce);
    expect(component.loading).toBe(false);
    expect(component.error).toBeNull();
  });

  it('should handle non-404 error when loading annonce', () => {
    mockAnnonceApiService.getById.mockReturnValue(
      throwError(() => ({ status: 500 }))
    );

    component.ngOnInit();

    expect(component.annonce).toBeNull();
    expect(component.loading).toBe(false);
    expect(component.error).toBe(
      "Échec du chargement de l'annonce. Veuillez réessayer."
    );
  });

  it('should handle 404 error', () => {
    mockAnnonceApiService.getById.mockReturnValue(
      throwError(() => ({ status: 404 }))
    );

    component.ngOnInit();

    expect(component.error).toBe('Annonce introuvable');
  });

  it('opens on the buyers when online, on the publication when not, and on the tab of the link', () => {
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();
    expect(component.tab).toBe('acheteurs');
    expect(component.tabs.find(t => t.value === 'publication')!.badge).toBe(2);

    mockAnnonceApiService.getById.mockReturnValue(of({ ...mockAnnonce, id: 2, status: AnnonceStatus.DRAFT }));
    mockActivatedRoute.snapshot.paramMap.get.mockReturnValue('2');
    component.loadAnnonce();
    expect(component.tab).toBe('publication');

    tab = 'photos';
    component.loadAnnonce();
    expect(component.tab).toBe('photos');
    tab = null;
  });

  it('stays on the same tab, without a loading screen, when the listing is read again', () => {
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();
    component.tab = 'bien';
    const pending = new Subject<AnnonceResponse>();
    mockAnnonceApiService.getById.mockReturnValue(pending);
    component.loadAnnonce();
    expect(component.loading).toBe(false);
    pending.next({ ...mockAnnonce, status: AnnonceStatus.SUSPENDED });
    expect(component.tab).toBe('bien');
  });

  it('adds the alerts tab with the number of alerts to handle (SF-33, lot 3)', () => {
    const open = { id: 31, annonceId: 1, kind: 'PHOTOS', severity: 'MEDIUM', status: 'OPEN', detectedAt: '2027-01-01T09:00:00' };
    listingAlerts.list.mockReturnValue(of({ running: true, readable: true, alerts: [open, { ...open, id: 32 }] }));
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();

    expect(listingAlerts.list).toHaveBeenCalledWith({ annonceId: 1, status: 'OPEN' });
    expect(component.tabs.map(t => t.value)).toEqual(['acheteurs', 'bien', 'photos', 'publication', 'alertes', 'textes']);
    expect(component.tabs.find(t => t.value === 'alertes')).toEqual({ value: 'alertes', label: 'Alertes', badge: 2 });
    expect(component.tab).toBe('acheteurs');

    // Une alerte ignorée depuis l'onglet : le chiffre suit, l'onglet ouvert ne bouge pas.
    component.tab = 'alertes';
    listingAlerts.list.mockReturnValue(of({ running: true, readable: true, alerts: [open] }));
    component.loadAlerts(1);
    expect(component.tabs.filter(t => t.value === 'alertes')).toEqual([{ value: 'alertes', label: 'Alertes', badge: 1 }]);
    expect(component.tab).toBe('alertes');
  });

  it('shows the alerts tab without a number when nothing is to handle, and opens it from a link', () => {
    tab = 'alertes';
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();
    expect(component.tabs.find(t => t.value === 'alertes')!.badge).toBeUndefined();
    expect(component.tab).toBe('alertes');
    tab = null;
  });

  it('has no alerts tab when the module is closed or when the server refuses', () => {
    syndication = false;
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();
    expect(listingAlerts.list).not.toHaveBeenCalled();
    expect(component.tabs.some(t => t.value === 'alertes')).toBe(false);

    syndication = true;
    listingAlerts.list.mockReturnValue(throwError(() => ({ status: 403 })));
    component.loadAnnonce();
    expect(listingAlerts.list).toHaveBeenCalledTimes(1);
    expect(component.tabs.some(t => t.value === 'alertes')).toBe(false);
  });

  it('adds the valuation tab before the alerts tab, and opens it from a link (SF-33, lot 4)', () => {
    valuation = true;
    tab = 'estimation';
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();

    expect(valuations.page).toHaveBeenCalledWith(1);
    expect(component.tabs.map(t => t.value)).toEqual(['acheteurs', 'bien', 'photos', 'publication', 'estimation', 'alertes', 'textes']);
    expect(component.tabs.find(t => t.value === 'estimation')).toEqual({ value: 'estimation', label: 'Estimation' });
    expect(component.tab).toBe('estimation');

    // La même annonce relue après une action : un seul onglet, sans nouvelle lecture.
    component.loadAnnonce();
    expect(valuations.page).toHaveBeenCalledTimes(1);
    expect(component.tabs.filter(t => t.value === 'estimation')).toHaveLength(1);
    tab = null;
  });

  it('has no valuation tab when the module is closed or when the server refuses (CA-AGT-047)', () => {
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();
    expect(valuations.page).not.toHaveBeenCalled();
    expect(component.tabs.some(t => t.value === 'estimation')).toBe(false);

    valuation = true;
    valuations.page.mockReturnValue(throwError(() => ({ status: 403 })));
    mockActivatedRoute.snapshot.paramMap.get.mockReturnValue('2');
    mockAnnonceApiService.getById.mockReturnValue(of({ ...mockAnnonce, id: 2 }));
    component.loadAnnonce();
    expect(valuations.page).toHaveBeenCalledWith(2);
    expect(component.tabs.some(t => t.value === 'estimation')).toBe(false);
  });

  it('drops the alerts tab of the previous annonce when another one is opened', () => {
    mockAnnonceApiService.getById.mockReturnValue(of(mockAnnonce));
    component.loadAnnonce();
    expect(component.tabs.some(t => t.value === 'alertes')).toBe(true);

    listingAlerts.list.mockReturnValue(throwError(() => ({ status: 403 })));
    mockAnnonceApiService.getById.mockReturnValue(of({ ...mockAnnonce, id: 2 }));
    mockActivatedRoute.snapshot.paramMap.get.mockReturnValue('2');
    component.loadAnnonce();
    expect(component.tabs.some(t => t.value === 'alertes')).toBe(false);
  });

  it('keeps the tab in the address', () => {
    component.selectTab('photos');
    expect(component.tab).toBe('photos');
    expect(mockRouter.navigate).toHaveBeenCalledWith([], expect.objectContaining({ queryParams: { onglet: 'photos' } }));
  });

  it('should navigate to edit page', () => {
    component.annonce = mockAnnonce;

    component.editAnnonce();

    expect(mockRouter.navigate).toHaveBeenCalledWith(['/pro/annonces', 1, 'edit']);
  });

  it("prépare la fiche imprimable de l'agence dans un cadre caché", () => {
    component.annonce = mockAnnonce;
    mockAnnonceApiService.printableSheet.mockReturnValue(of('<html><body>Fiche</body></html>'));

    component.printSheet();

    expect(mockAnnonceApiService.printableSheet).toHaveBeenCalledWith(1);
    const frame = document.body.querySelector<HTMLIFrameElement>('iframe[title="Fiche annonce à imprimer"]');
    expect(frame?.srcdoc).toContain('Fiche');
    expect(frame?.getAttribute('aria-hidden')).toBe('true');
    component.ngOnDestroy();
    expect(document.body.querySelector('iframe[title="Fiche annonce à imprimer"]')).toBeNull();
  });

  it("signale une fiche qui n'a pas pu être préparée", () => {
    component.annonce = mockAnnonce;
    mockAnnonceApiService.printableSheet.mockReturnValue(throwError(() => new Error('500')));

    component.printSheet();

    expect(component.printing).toBe(false);
    expect(document.body.querySelector('iframe[title="Fiche annonce à imprimer"]')).toBeNull();
  });

  it('should navigate back to annonces list', () => {
    component.goBack();

    expect(mockRouter.navigate).toHaveBeenCalledWith(['/pro/annonces']);
  });

  it('should handle invalid annonce ID', () => {
    mockActivatedRoute.snapshot.paramMap.get.mockReturnValue('invalid');

    component.loadAnnonce();

    expect(component.error).toBe("ID d'annonce invalide");
  });

  it('should handle missing annonce ID', () => {
    mockActivatedRoute.snapshot.paramMap.get.mockReturnValue(null);

    component.loadAnnonce();

    expect(component.error).toBe("ID d'annonce invalide");
  });
});
