// FE/src/app/pages/dossiers/dossiers.component.spec.ts
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
import { DossiersComponent } from './dossiers.component';
import {
  DossierApiService,
  DossierStatus} from '../../services/dossier-api.service';
import { AnnonceApiService } from '../../services/annonce-api.service';
import { FilterPresetService } from '../../services/filter-preset.service';
import { BreakpointObserver } from '@angular/cdk/layout';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of, Subject, throwError } from 'rxjs';
import { ActivatedRoute, Router } from '@angular/router';
import { DossierListStateService } from '../../services/dossier-list-state.service';
import { vi } from 'vitest';
import { NO_ERRORS_SCHEMA } from '@angular/core';
import { LOCALE_ID } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import { AuthService } from '../../services/auth.service';
import localeFr from '@angular/common/locales/fr';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';

/** Espions Jasmine sans `@types/jasmine` global (évite le conflit Vitest / Karma sur `expect`). */
type KarmaSpyFn = ((...args: unknown[]) => unknown) & {
  and: { returnValue(v: unknown): KarmaSpyFn };
};

function karmaSpy(name: string): KarmaSpyFn {
  const base = vi.fn().mockName(name);
  const fn = base as unknown as KarmaSpyFn;
  fn.and = {
    returnValue(v: unknown): KarmaSpyFn {
      base.mockReturnValue(v);
      return fn;
    }};
  return fn;
}

import { statusLabel as activityStatusLabel } from '../../utils/activity-view';

describe('DossiersComponent', () => {
  let component: DossiersComponent;
  let fixture: ComponentFixture<DossiersComponent>;
  let dossierApiService: AngularVitestPartialMock<DossierApiService>;
  let annonceApiService: AngularVitestPartialMock<AnnonceApiService>;
  let filterPresetService: AngularVitestPartialMock<FilterPresetService>;
  let breakpointObserver: AngularVitestPartialMock<BreakpointObserver>;

  beforeAll(() => {
    registerLocaleData(localeFr);
  });

  beforeEach(async () => {
    const dossierApiServiceSpy = {
      list: karmaSpy('DossierApiService.list'),
      facets: vi.fn().mockReturnValue(of({ total: 0, types: [], statuses: [], stages: [] })),
      getById: karmaSpy('DossierApiService.getById'),
      create: karmaSpy('DossierApiService.create'),
      patchStatus: karmaSpy('DossierApiService.patchStatus')};
    const annonceApiServiceSpy = {
      list: karmaSpy('AnnonceApiService.list'),
      getById: karmaSpy('AnnonceApiService.getById')};
    const filterPresetServiceSpy = {
      getPresets: karmaSpy('FilterPresetService.getPresets'),
      savePreset: karmaSpy('FilterPresetService.savePreset'),
      deletePreset: karmaSpy('FilterPresetService.deletePreset'),
      getPresetsLocally: karmaSpy('FilterPresetService.getPresetsLocally'),
      savePresetLocally: karmaSpy('FilterPresetService.savePresetLocally'),
      deletePresetLocally: karmaSpy('FilterPresetService.deletePresetLocally')};
    const breakpointObserverSpy = {
      observe: karmaSpy('BreakpointObserver.observe')};

    breakpointObserverSpy.observe.and.returnValue(
      of({ matches: false, breakpoints: {} })
    );
    filterPresetServiceSpy.getPresets.and.returnValue([]);
    filterPresetServiceSpy.getPresetsLocally.and.returnValue([]);
    annonceApiServiceSpy.list.and.returnValue(
      of({
        content: [],
        pageable: {
          sort: { empty: true, sorted: false, unsorted: true },
          offset: 0,
          pageNumber: 0,
          pageSize: 10,
          paged: true,
          unpaged: false},
        last: true,
        totalPages: 0,
        totalElements: 0,
        size: 10,
        number: 0,
        sort: { empty: true, sorted: false, unsorted: true },
        first: true,
        numberOfElements: 0,
        empty: true})
    );

    await TestBed.configureTestingModule({
      schemas: [NO_ERRORS_SCHEMA],
      imports: [
        RouterTestingModule,
        FormsModule,
        ReactiveFormsModule,
        NoopAnimationsModule,
        DossiersComponent],
      providers: [
        { provide: LOCALE_ID, useValue: 'fr-FR' },
        { provide: DossierApiService, useValue: dossierApiServiceSpy },
        { provide: AuthService, useValue: { hasRole: () => false, getUserRoles: () => ['AGENT'] } },
        { provide: AnnonceApiService, useValue: annonceApiServiceSpy },
        { provide: FilterPresetService, useValue: filterPresetServiceSpy },
        { provide: BreakpointObserver, useValue: breakpointObserverSpy },
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]}).compileComponents();

    dossierApiService = TestBed.inject(
      DossierApiService
    ) as AngularVitestPartialMock<DossierApiService>;
    annonceApiService = TestBed.inject(
      AnnonceApiService
    ) as AngularVitestPartialMock<AnnonceApiService>;
    filterPresetService = TestBed.inject(
      FilterPresetService
    ) as AngularVitestPartialMock<FilterPresetService>;
    breakpointObserver = TestBed.inject(
      BreakpointObserver
    ) as AngularVitestPartialMock<BreakpointObserver>;

    fixture = TestBed.createComponent(DossiersComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should render component', () => {
    const mockPage = {
      content: [],
      pageable: {
        sort: { empty: true, sorted: false, unsorted: true },
        offset: 0,
        pageNumber: 0,
        pageSize: 10,
        paged: true,
        unpaged: false},
      last: true,
      totalPages: 1,
      totalElements: 0,
      size: 10,
      number: 0,
      sort: { empty: true, sorted: false, unsorted: true },
      first: true,
      numberOfElements: 0,
      empty: true};

    dossierApiService.list.and.returnValue(of(mockPage));
    fixture.detectChanges();

    expect(fixture.nativeElement).toBeTruthy();
  });

  it('should call service on init', () => {
    const mockPage = {
      content: [
        {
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
          updatedBy: 'user1'}],
      pageable: {
        sort: { empty: true, sorted: false, unsorted: true },
        offset: 0,
        pageNumber: 0,
        pageSize: 10,
        paged: true,
        unpaged: false},
      last: true,
      totalPages: 1,
      totalElements: 1,
      size: 10,
      number: 0,
      sort: { empty: true, sorted: false, unsorted: true },
      first: true,
      numberOfElements: 1,
      empty: false};

    dossierApiService.list.and.returnValue(of(mockPage));
    fixture.detectChanges();

    expect(dossierApiService.list).toHaveBeenCalled();
    expect(component.dossiers.length).toBe(1);
    expect(component.dossiers[0].leadName).toBe('John Doe');
  });

  it('should remove filter when chip is removed', () => {
    const mockPage = {
      content: [],
      pageable: {
        sort: { empty: true, sorted: false, unsorted: true },
        offset: 0,
        pageNumber: 0,
        pageSize: 10,
        paged: true,
        unpaged: false},
      last: true,
      totalPages: 0,
      totalElements: 0,
      size: 10,
      number: 0,
      sort: { empty: true, sorted: false, unsorted: true },
      first: true,
      numberOfElements: 0,
      empty: true};

    dossierApiService.list.and.returnValue(of(mockPage));

    component.selectedStatus = DossierStatus.QUALIFIED;
    const filter: any = { key: 'selectedStatus', label: 'Qualifié', value: DossierStatus.QUALIFIED };
    component.appliedFilters = [filter];
    component.removeFilter(filter);

    expect(component.selectedStatus).toBe('');
  });
  describe('filtres avancés et recherche', () => {
    const empty = { content: [], last: true, totalPages: 0, totalElements: 0, size: 10, number: 0, first: true, numberOfElements: 0, empty: true } as any;

    beforeEach(() => {
      dossierApiService.list.and.returnValue(of(empty));
      fixture.detectChanges();
      (dossierApiService.list as any).mockClear();
    });

    it('la recherche part au serveur 300 ms après la frappe, depuis la première page', async () => {
      component.currentPage = 3;
      component.onSearchChange('sal');
      component.onSearchChange('salma');
      expect(dossierApiService.list).not.toHaveBeenCalled();
      await new Promise(r => setTimeout(r, 350));
      expect(dossierApiService.list).toHaveBeenCalledTimes(1);
      expect((dossierApiService.list as any).mock.calls.at(-1)[0]).toEqual(expect.objectContaining({ q: 'salma', page: 0 }));
    });

    it('filtre par annonce : puce affichée et retirable', () => {
      component.annonceOptions = [{ value: '', label: 'Toutes les annonces' }, { value: '7', label: 'Villa — Tanger' }];
      component.onAnnonceFilterChange('7');
      expect((dossierApiService.list as any).mock.calls.at(-1)[0]).toEqual(expect.objectContaining({ annonceId: 7 }));
      expect(component.appliedFilters).toEqual([expect.objectContaining({ key: 'selectedAnnonceId', displayValue: 'Villa — Tanger' })]);

      component.removeFilter(component.appliedFilters[0]);
      expect(component.selectedAnnonceId).toBeNull();
      expect(component.annonceFilterValue).toBe('');
    });

    it('le bouton Filtres ouvre le panneau et charge les annonces une fois', () => {
      expect(component.filterPanelExpanded).toBe(false);
      component.openAdvancedFilters();
      expect(component.filterPanelExpanded).toBe(true);
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('[data-testid="dos-advanced-filters"]')).toBeTruthy();
    });

    it("une réponse plus ancienne n'écrase pas la plus récente", () => {
      const older = new Subject<any>();
      const newer = new Subject<any>();
      (dossierApiService.list as any).mockReturnValueOnce(older).mockReturnValueOnce(newer);
      component.loadDossiers();
      component.loadDossiers();
      newer.next({ ...empty, content: [{ id: 2, leadName: 'salma' }] });
      older.next({ ...empty, content: [{ id: 1, leadName: 'sal' }] });
      expect(component.dossiers.map(d => d.id)).toEqual([2]);
    });

    it('Réinitialiser annule une source encore en attente', async () => {
      component.onSourceFilterChange('whats');
      component.resetAdvancedFilters();
      await new Promise(r => setTimeout(r, 350));
      expect(component.sourceFilter).toBe('');
      expect(component.appliedFilters).toEqual([]);
    });
  });

  it('un lien ?source= affiche la puce Source', () => {
    TestBed.inject(ActivatedRoute).queryParams = of({ source: 'WhatsApp' }) as any;
    dossierApiService.list.and.returnValue(of({ content: [], last: true } as any));
    component.ngOnInit();
    expect(component.appliedFilters).toEqual([expect.objectContaining({ key: 'sourceFilter', value: 'WhatsApp' })]);
  });

  describe('liste avec aperçu', () => {
    const rows = [
      { id: 1, leadName: 'Nadia Idrissi', leadPhone: '+212600000101', status: 'APPOINTMENT', assignedTo: 'u', assignedToName: 'Yassine', leadSource: 'PORTAIL', updatedAt: '2024-01-02T10:00:00' },
      { id: 2, leadName: '', status: 'NEW', updatedAt: '2024-01-02T10:00:00' },
    ];
    const el = () => fixture.nativeElement as HTMLElement;
    const start = (wide: boolean, content: unknown[] = rows) => {
      (breakpointObserver.observe as any).mockImplementation((q: unknown) => of({ matches: wide && q === '(min-width: 1100px)', breakpoints: {} }));
      dossierApiService.list.and.returnValue(of({ content, last: true, totalPages: 1, totalElements: 2, number: 0 } as any));
      fixture.detectChanges();
    };

    it('montre le nombre, les lignes et l’aperçu du dossier choisi', () => {
      start(true);
      expect(el().querySelector('[role=status]')!.textContent).toContain('2 dossiers');
      const lignes = el().querySelectorAll<HTMLButtonElement>('.pro-row');
      expect(lignes).toHaveLength(2);
      expect(lignes[0].textContent).toContain('Portail Atlas');
      expect(lignes[1].textContent).toContain('À attribuer');
      lignes[1].click();
      fixture.detectChanges();
      expect(el().querySelector('.dos-preview')!.textContent).toContain('Nom à compléter');
    });

    it('CA-CRM-13 : chaque ligne et l’aperçu montrent le repère et le libellé du type', () => {
      start(true, [{ ...rows[0], caseType: 'CRM_MANDATE_RENT' }, { ...rows[1], caseType: 'CRM_LEAD_RENT' }]);
      const lignes = el().querySelectorAll<HTMLButtonElement>('.pro-row');
      expect(lignes[0].querySelector('.ds-type-mark--copper')).not.toBeNull();
      expect(lignes[0].textContent).toContain('Mandat de location · +212600000101 · n° 1');
      expect(lignes[1].querySelector('.ds-type-mark--marine')).not.toBeNull();
      expect(lignes[1].textContent).toContain('Location · n° 2');
      expect(el().querySelector('.dos-preview')!.textContent).toContain('Mandat de location · Bailleur · n° 1');
      lignes[1].click();
      fixture.detectChanges();
      expect(el().querySelector('.dos-preview')!.textContent).toContain('Location · Locataire · n° 2');
    });

    it('un dossier sans type garde un repère neutre et n’affirme aucun rôle', () => {
      start(true);
      const ligne = el().querySelector<HTMLButtonElement>('.pro-row')!;
      expect(ligne.querySelector('.ds-type-mark--neutral')).not.toBeNull();
      expect(ligne.textContent).toContain('+212600000101 · n° 1');
      expect(el().querySelector('.dos-preview__who p')!.textContent!.trim()).toBe('n° 1');
    });

    it('CA-CRM-14 : la liste et son filtre écrivent l’étape comme le journal d’activité', () => {
      start(true);
      expect(el().querySelector('.pro-row ds-badge')!.textContent!.trim()).toBe('Rendez-vous');
      expect(component.statusFilters.find(f => f.value === 'APPOINTMENT')!.label).toBe('Rendez-vous');
      expect(component.statusLabel('APPOINTMENT')).toBe(activityStatusLabel('APPOINTMENT'));
    });

    it('ouvre le dossier quand la place manque pour l’aperçu', () => {
      start(false);
      const open = vi.spyOn(component, 'goToDossier').mockImplementation(() => undefined);
      expect(el().querySelector('.dos-preview')).toBeNull();
      el().querySelector<HTMLButtonElement>('.pro-row')!.click();
      expect(open).toHaveBeenCalledWith(1);
    });

    it('coche une ligne ou toute la page', () => {
      start(true);
      component.check(component.dossiers[0], true);
      expect(component.selectedIds()).toEqual([1]);
      expect(component.allChecked).toBe(false);
      component.checkAll(true);
      expect(component.selectedIds()).toEqual([1, 2]);
      component.check(component.dossiers[0], false);
      expect(component.selectedIds()).toEqual([2]);
    });
  });

  describe('filtre par type et étapes du type (SF-03 EX-CRM-049 et 050)', () => {
    const SALE = 'CRM_MANDATE_SALE';
    const page = (content: unknown[] = [{ id: 1, leadName: 'Vendeur Offre', status: 'APPOINTMENT', caseType: SALE, updatedAt: '2024-01-02T10:00:00' }]) =>
      ({ content, last: true, totalPages: 1, totalElements: content.length, number: 0 }) as any;
    const statuses = (n: Partial<Record<string, number>> = {}) =>
      ['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST'].map(status => ({ status, count: n[status] ?? 0 }));
    const all = {
      total: 9,
      types: [{ caseType: 'CRM_LEAD_BUY', count: 4 }, { caseType: SALE, count: 2 }, { caseType: 'CRM_LEAD', count: 3 }],
      statuses: statuses({ NEW: 5, APPOINTMENT: 4 }),
      stages: [],
    };
    // L'ordre est celui du workflow publié par l'agence : l'écran ne le retrie pas.
    const sale = {
      ...all,
      statuses: statuses({ APPOINTMENT: 2 }),
      stages: [
        { statusCode: 'CRM_MANDATE_SIGNED', label: 'Mandat signé', stage: 'OPEN', count: 0 },
        { statusCode: 'CRM_OFFER_RECEIVED', label: 'Offre déposée', stage: 'OPEN', count: 1 },
        { statusCode: 'CRM_LISTED', label: 'En commercialisation', stage: 'OPEN', count: 0 },
        { statusCode: 'CRM_NEGOTIATION', label: 'Négociation', stage: 'OPEN', count: 1 },
        { statusCode: 'CRM_CLOSED_LOST', label: 'Perdu', stage: 'LOST', count: 0 },
      ],
    };
    const el = () => fixture.nativeElement as HTMLElement;
    const typeChips = () => Array.from(el().querySelectorAll<HTMLButtonElement>('[aria-label="Type de dossier"] button'));
    const text = (b: Element) => b.textContent!.replace(/\s+/g, ' ').trim();
    const lastList = () => (dossierApiService.list as any).mock.calls.at(-1)[0];
    const lastFacets = () => (dossierApiService.facets as any).mock.calls.at(-1)[0];
    let navigate: ReturnType<typeof vi.spyOn>;

    beforeEach(() => {
      navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      dossierApiService.list.and.returnValue(of(page()));
      (dossierApiService.facets as any).mockImplementation((p: { caseType?: string }) => of(p.caseType ? sale : all));
    });

    it('propose les cinq types d’une agence avec le nombre de dossiers compté par le serveur', () => {
      fixture.detectChanges();
      expect(dossierApiService.facets).toHaveBeenCalledTimes(1);
      expect(typeChips().map(text)).toEqual([
        'Tous les types 9', 'Achat Acquéreurs 4', 'Location Locataires 0', 'Mandat de vente Vendeurs 2',
        'Mandat de location Bailleurs 0', 'Prospect Prospects 3',
      ]);
      expect(typeChips()[0].getAttribute('aria-pressed')).toBe('true');
      // Sans type : les six états communs, comptés par le serveur.
      expect(component.statusFilters.map(f => [f.value, f.count])).toEqual([
        ['', undefined], ['NEW', 5], ['QUALIFYING', 0], ['QUALIFIED', 0], ['APPOINTMENT', 4], ['WON', 0], ['LOST', 0],
      ]);
    });

    it('choisir un type filtre la liste et remplace les états communs par les étapes du type, dans l’ordre du serveur', () => {
      fixture.detectChanges();
      component.onStatusFilterChange('APPOINTMENT');
      component.currentPage = 2;
      typeChips()[3].click();
      fixture.detectChanges();

      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, status: undefined, statusCode: undefined, page: 0 }));
      expect(lastFacets()).toEqual(expect.objectContaining({ caseType: SALE }));
      expect(typeChips()[3].getAttribute('aria-pressed')).toBe('true');
      expect(component.statusFilters.map(f => [f.label, f.count])).toEqual([
        ['Tous', undefined], ['Mandat signé', 0], ['Offre déposée', 1], ['En commercialisation', 0], ['Négociation', 1], ['Perdu', 0],
      ]);
      expect(component.activeStage).toBe('');
      expect(navigate).toHaveBeenLastCalledWith([], expect.objectContaining({
        queryParams: { type: SALE, etape: null, status: null }, queryParamsHandling: 'merge', replaceUrl: true,
      }));
    });

    it('CA-CRM-16 : avec un type, la puce filtre sur l’étape exacte et non sur l’état commun', () => {
      fixture.detectChanges();
      component.setType(SALE);
      component.onStatusFilterChange('CRM_OFFER_RECEIVED');

      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_OFFER_RECEIVED', status: undefined }));
      expect(component.activeStage).toBe('CRM_OFFER_RECEIVED');
      // Les compteurs ne dépendent pas de l'étape choisie : la requête ne la porte pas.
      expect(lastFacets()).not.toHaveProperty('statusCode');
      expect(navigate).toHaveBeenLastCalledWith([], expect.objectContaining({ queryParams: { type: SALE, etape: 'CRM_OFFER_RECEIVED', status: null } }));

      // Changer de type repart de « Tous » : une étape de mandat ne filtre pas des acquéreurs.
      component.setType('CRM_LEAD_BUY');
      expect(lastList()).toEqual(expect.objectContaining({ caseType: 'CRM_LEAD_BUY', statusCode: undefined }));
    });

    it('sans type, la puce filtre toujours sur un des six états communs', () => {
      fixture.detectChanges();
      component.onStatusFilterChange('QUALIFIED');
      expect(lastList()).toEqual(expect.objectContaining({ status: 'QUALIFIED', statusCode: undefined, caseType: undefined }));
      expect(navigate).toHaveBeenLastCalledWith([], expect.objectContaining({ queryParams: { type: null, etape: null, status: 'QUALIFIED' } }));
    });

    it('retrouve le type et l’étape écrits dans l’adresse', () => {
      TestBed.inject(ActivatedRoute).queryParams = of({ type: SALE, etape: 'CRM_NEGOTIATION' }) as any;
      fixture.detectChanges();
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_NEGOTIATION', status: undefined }));
      expect(typeChips()[3].getAttribute('aria-pressed')).toBe('true');
      expect(component.activeStage).toBe('CRM_NEGOTIATION');
    });

    it('ignore un type inconnu ou réservé à l’équipe Atlas dans l’adresse', () => {
      TestBed.inject(ActivatedRoute).queryParams = of({ type: 'CRM_LEAD_B2B_DEMO', etape: 'B2B_NEW' }) as any;
      fixture.detectChanges();
      expect(lastList()).toEqual(expect.objectContaining({ caseType: undefined, statusCode: undefined }));
      expect(typeChips()[0].getAttribute('aria-pressed')).toBe('true');
    });

    it('les compteurs suivent la recherche et l’agent, comme la liste', () => {
      fixture.detectChanges();
      component.setAssigneeScope('me');
      expect(lastFacets()).toEqual(expect.objectContaining({ assignee: 'me' }));
      expect(dossierApiService.facets).toHaveBeenCalledTimes(2);
    });

    it('un type sans dossier le dit, et « Voir tous les dossiers » retire le type', () => {
      dossierApiService.list.and.returnValue(of(page([])));
      fixture.detectChanges();
      component.setType('CRM_MANDATE_RENT');
      fixture.detectChanges();
      expect(el().textContent).toContain('Aucun dossier de type Mandat de location');

      component.clearFilters();
      expect(component.selectedType).toBe('');
      expect(lastList()).toEqual(expect.objectContaining({ caseType: undefined }));
    });

    it('le tableau garde ses six colonnes, pour les seuls dossiers du type choisi', () => {
      fixture.detectChanges();
      component.setType(SALE);
      (dossierApiService.list as any).mockClear();
      component.showKanban();
      const calls = (dossierApiService.list as any).mock.calls.map((c: any[]) => c[0]);
      expect(calls).toHaveLength(6);
      expect(calls.every((c: any) => c.caseType === SALE && c.statusCode === undefined)).toBe(true);
    });

    it('sans réponse des compteurs, la liste s’affiche et le filtre garde les états communs', () => {
      (dossierApiService.facets as any).mockReturnValue(throwError(() => new Error('500')));
      fixture.detectChanges();
      component.setType(SALE);
      fixture.detectChanges();
      expect(component.dossiers).toHaveLength(1);
      expect(typeChips().map(text)[3]).toBe('Mandat de vente Vendeurs');
      expect(component.statusFilters.map(f => f.value)).toEqual(['', 'NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST']);
      component.onStatusFilterChange('APPOINTMENT');
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, status: 'APPOINTMENT', statusCode: undefined }));
    });

    it('quand les étapes du type arrivent, un état commun encore actif est retiré et la liste rechargée', () => {
      // Les compteurs échouent : avec un type, on choisit un état commun.
      (dossierApiService.facets as any).mockReturnValue(throwError(() => new Error('500')));
      fixture.detectChanges();
      component.setType(SALE);
      component.onStatusFilterChange('APPOINTMENT');
      component.currentPage = 3;
      expect(component.activeStage).toBe('APPOINTMENT');

      // Les compteurs répondent de nouveau : les puces deviennent les étapes du type.
      (dossierApiService.facets as any).mockImplementation(() => of(sale));
      component.setAssigneeScope('me');

      expect(component.stagesOfType).toBe(true);
      expect(component.selectedStatus).toBe('');
      expect(component.activeStage).toBe('');
      // La liste n'est plus restreinte par un état que plus aucune puce ne montre.
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, status: undefined, statusCode: undefined, page: 0 }));
      expect(navigate).toHaveBeenLastCalledWith([], expect.objectContaining({ queryParams: { type: SALE, etape: null, status: null } }));
    });

    it('un type et un état commun dans l’adresse : l’état est retiré dès que les étapes du type sont connues', () => {
      TestBed.inject(ActivatedRoute).queryParams = of({ type: SALE, status: 'APPOINTMENT' }) as any;
      fixture.detectChanges();
      expect(component.selectedStatus).toBe('');
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, status: undefined }));
      expect(TestBed.inject(DossierListStateService).query).toEqual({ type: SALE });
    });

    it('une étape choisie que le serveur ne liste pas garde sa puce, active', () => {
      TestBed.inject(ActivatedRoute).queryParams = of({ type: SALE, etape: 'CRM_COMPROMIS' }) as any;
      fixture.detectChanges();
      expect(component.statusFilters.at(-1)).toEqual(expect.objectContaining({ value: 'CRM_COMPROMIS', count: 0 }));
      expect(component.activeStage).toBe('CRM_COMPROMIS');
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_COMPROMIS' }));
    });

    it('retient le type et l’étape pour le lien « Dossiers » de la fiche', () => {
      const state = TestBed.inject(DossierListStateService);
      fixture.detectChanges();
      expect(state.query).toEqual({});

      component.setType(SALE);
      component.onStatusFilterChange('CRM_OFFER_RECEIVED');
      expect(state.query).toEqual({ type: SALE, etape: 'CRM_OFFER_RECEIVED' });

      component.clearFilters();
      expect(state.query).toEqual({});
    });

    it('retient les filtres lus dans l’adresse', () => {
      TestBed.inject(ActivatedRoute).queryParams = of({ type: SALE, etape: 'CRM_NEGOTIATION' }) as any;
      fixture.detectChanges();
      expect(TestBed.inject(DossierListStateService).query).toEqual({ type: SALE, etape: 'CRM_NEGOTIATION' });
    });
  });
});
