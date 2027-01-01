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

import { DsDialogService } from '../../design-system';
import { LeadExportDialogComponent } from '../../components/lead-export-dialog.component';

/** Les états communs tels que le serveur les donne avec les compteurs (SF-03 R-CRM-11). */
const COMMON: [string, string, string, string][] = [
  ['NEW', 'CRM_NEW', 'Nouveau', 'OPEN'], ['QUALIFYING', 'CRM_QUALIFYING', 'En qualification', 'OPEN'],
  ['QUALIFIED', 'CRM_QUALIFIED', 'Qualifié', 'OPEN'], ['APPOINTMENT', 'CRM_VISIT_PLANNED', 'Rendez-vous', 'OPEN'],
  ['WON', 'CRM_CLOSED_WON', 'Gagné', 'WON'], ['LOST', 'CRM_CLOSED_LOST', 'Perdu', 'LOST'],
];
const commonStates = (n: Partial<Record<string, number>> = {}) =>
  COMMON.map(([status, statusCode, label, stage]) => ({ status, statusCode, label, stage, count: n[status] ?? 0 }));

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
      facets: vi.fn().mockReturnValue(of({ total: 0, types: [], statuses: commonStates(), stages: [] })),
      summaries: vi.fn().mockReturnValue(of([])),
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
      // À côté de l'aperçu, qui montre le téléphone, la ligne garde le type et le numéro.
      expect(lignes[0].textContent).toContain('Mandat de location · n° 1');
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
      expect(ligne.querySelector('.pro-row__main .pro-muted')!.textContent!.trim()).toBe('n° 1');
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

  describe('colonnes et aperçu par type (SF-03 EX-CRM-051)', () => {
    const BUY = 'CRM_LEAD_BUY';
    const RENT = 'CRM_MANDATE_RENT';
    const rows = [
      { id: 1, leadName: 'Nadia Idrissi', leadPhone: '+212600000101', status: 'QUALIFIED', statusCode: 'CRM_VISIT_PLANNED', caseType: BUY, assignedTo: 'u', assignedToName: 'Yassine', leadSource: 'PORTAIL', updatedAt: '2024-01-02T10:00:00' },
      { id: 2, leadName: 'Karim Bennis', status: 'APPOINTMENT', statusCode: 'CRM_LISTED', caseType: RENT, annonceTitle: 'Studio meublé', updatedAt: '2024-01-02T10:00:00' },
      { id: 3, leadName: 'Prospect', status: 'WON', statusCode: 'CRM_CLOSED_WON', caseType: 'CRM_LEAD', updatedAt: '2024-01-02T10:00:00' },
    ];
    const summaries = [
      { id: 1, caseType: BUY,
        subject: { kind: 'SEARCH', title: null, categories: ['APARTMENT'], surface: 90, rooms: 3, bedrooms: null, cities: ['Tanger'], districts: ['Malabata', 'Iberia'] },
        amount: { value: 2400000, currency: null, kind: 'BUDGET_MAX' },
        next: { kind: 'TASK', id: 7, title: 'Rappeler le client', place: null, at: '2020-03-04T00:00:00', late: true } },
      { id: 2, caseType: RENT,
        subject: { kind: 'PROPERTY', title: 'Studio meublé', categories: ['STUDIO'], surface: 38, rooms: 1, bedrooms: 1, cities: ['Tanger'], districts: ['Centre'] },
        amount: { value: 6500, currency: 'MAD', kind: 'ASKED_RENT' },
        next: { kind: 'APPOINTMENT', id: 9, title: null, place: 'Agence Malabata', at: '2099-05-06T14:30:00', late: false } },
      { id: 3, caseType: 'CRM_LEAD', subject: null, amount: null, next: null },
    ];
    const el = () => fixture.nativeElement as HTMLElement;
    const text = (e: Element | null) => e!.textContent!.replace(/\s+/g, ' ').trim();
    const lines = () => Array.from(el().querySelectorAll<HTMLButtonElement>('.pro-row'));
    const heads = () => Array.from(el().querySelectorAll('.dos-cols span')).slice(1).map(text);
    const start = (answer: unknown = of(summaries), wide = true) => {
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      (breakpointObserver.observe as any).mockImplementation((q: unknown) => of({ matches: wide && q === '(min-width: 1100px)', breakpoints: {} }));
      dossierApiService.list.and.returnValue(of({ content: rows, last: true, totalPages: 1, totalElements: 3, number: 0 } as any));
      (dossierApiService.summaries as any).mockReturnValue(answer);
      fixture.detectChanges();
    };

    it('lit les résumés de la page en une seule requête', () => {
      start();
      expect(dossierApiService.summaries).toHaveBeenCalledTimes(1);
      expect(dossierApiService.summaries).toHaveBeenCalledWith([1, 2, 3]);
    });

    it('ne demande aucun résumé pour une page vide', () => {
      dossierApiService.list.and.returnValue(of({ content: [], last: true, totalPages: 0, totalElements: 0, number: 0 } as any));
      fixture.detectChanges();
      expect(dossierApiService.summaries).not.toHaveBeenCalled();
    });

    it('sans type choisi, les colonnes valent pour tous les types et chaque montant dit ce qu’il mesure', () => {
      start();
      expect(heads()).toEqual(['Client', 'Recherche ou bien', 'Montant', 'Étape', 'Prochaine action']);
      expect(el().querySelector('.dos-cols')!.getAttribute('aria-hidden')).toBe('true');

      const [buyer, landlord, prospect] = lines();
      expect(text(buyer.querySelector('.pro-row__main'))).toBe('Nadia Idrissi Achat · n° 1');
      expect(text(buyer.querySelector('.dos-cell--subject'))).toBe('Appartement · 3 pièces min. · 90 m² min. Malabata, Iberia · Tanger');
      expect(text(buyer.querySelector('.dos-cell--amount'))).toMatch(/^Budget maximum : 2\s400\s000 MAD Budget$/);

      expect(text(landlord.querySelector('.dos-cell--subject'))).toBe('Studio meublé Centre · Tanger');
      expect(text(landlord.querySelector('.dos-cell--amount'))).toMatch(/^Loyer demandé : 6\s500 MAD Loyer demandé, par mois par mois$/);
      // Le rappel « par mois » lu à l'écran n'est pas répété au lecteur d'écran.
      expect(landlord.querySelector('.dos-cell--amount .pro-muted')!.getAttribute('aria-hidden')).toBe('true');

      // Un prospect n'a ni recherche arrêtée ni chiffre clé.
      expect(text(prospect.querySelector('.dos-cell--subject'))).toBe('Recherche à préciser');
      expect(text(prospect.querySelector('.dos-cell--amount'))).toBe('—');
    });

    it('la ligne montre l’étape exacte du dossier, la teinte restant celle de l’état commun', () => {
      start();
      expect(lines().map(l => text(l.querySelector('ds-badge')))).toEqual(['Visite planifiée', 'En commercialisation', 'Gagné']);
      expect(text(el().querySelector('.dos-preview ds-badge'))).toBe('Visite planifiée');
      expect(component.badge('QUALIFIED')).toBe('info');
    });

    it('la prochaine action dit quoi, quand et qui ; le retard se voit', () => {
      start();
      const [buyer, landlord, prospect] = lines().map(l => l.querySelector('.dos-cell--next')!);
      expect(text(buyer)).toBe('Rappeler le client En retard · 4 mars 2020 · Yassine');
      expect(buyer.querySelector('.dos-late')).not.toBeNull();
      expect(text(landlord)).toBe('Rendez-vous · Agence Malabata 6 mai 2099 à 14:30 · À attribuer');
      expect(landlord.querySelector('.dos-late')).toBeNull();
      // Dossier gagné : plus rien n'est attendu.
      expect(text(prospect)).toBe('Dossier clôturé · À attribuer');
    });

    it('avec un type choisi, les en-têtes parlent du type et la ligne ne répète plus son libellé', () => {
      start();
      component.setType(BUY);
      fixture.detectChanges();
      expect(heads()).toEqual(['Acquéreur', 'Recherche', 'Budget', 'Étape', 'Prochaine action']);
      expect(text(lines()[0].querySelector('.pro-row__main'))).toBe('Nadia Idrissi n° 1');
      expect(text(lines()[0].querySelector('.dos-cell--amount'))).toMatch(/^Budget maximum : 2\s400\s000 MAD$/);

      component.setType(RENT);
      fixture.detectChanges();
      expect(heads()).toEqual(['Bailleur', 'Bien confié', 'Loyer demandé', 'Étape', 'Prochaine action']);
      expect(text(lines()[1].querySelector('.dos-cell--amount'))).toMatch(/^Loyer demandé : 6\s500 MAD par mois par mois$/);

      // Un prospect n'a pas de chiffre clé : la colonne garde un intitulé neutre.
      component.setType('CRM_LEAD');
      fixture.detectChanges();
      expect(heads()[2]).toBe('Montant');
    });

    it('l’aperçu met en avant le chiffre clé, la recherche ou le bien, et la prochaine action', () => {
      start();
      const preview = () => el().querySelector('.dos-preview')!;
      expect(text(preview().querySelector('.dos-figure'))).toMatch(/^Budget maximum 2\s400\s000 MAD$/);
      const facts = () => Array.from(preview().querySelectorAll('dl > div'))
        .map(f => `${text(f.querySelector('dt'))} ${text(f.querySelector('dd'))}`);
      expect(facts().slice(0, 3)).toEqual([
        'Recherche Appartement · 3 pièces min. · 90 m² min.', 'Secteurs Malabata, Iberia · Tanger', 'Téléphone +212600000101',
      ]);
      const next = () => Array.from(preview().querySelector('.dos-next')!.children).map(text);
      expect(next()).toEqual(['Prochaine action', 'Rappeler le client', 'En retard · 4 mars 2020']);
      expect(preview().querySelector('.dos-next--late')).not.toBeNull();

      lines()[1].click();
      fixture.detectChanges();
      expect(text(preview().querySelector('.dos-figure'))).toMatch(/^Loyer demandé par mois 6\s500 MAD$/);
      expect(facts().slice(0, 2)).toEqual(['Bien confié Studio meublé Studio · 38 m² · 1 pièce', 'Quartier Centre · Tanger']);
      // Le bien confié est déjà nommé : l'annonce n'est pas répétée.
      expect(facts().some(f => f.startsWith('Annonce'))).toBe(false);
      expect(preview().querySelector('.dos-next--late')).toBeNull();

      lines()[2].click();
      fixture.detectChanges();
      expect(preview().querySelector('.dos-figure')).toBeNull();
      expect(next()).toEqual(['Prochaine action', 'Dossier clôturé']);
    });

    it('si les résumés échouent, les lignes restent celles d’avant et l’aperçu ne promet rien', () => {
      start(throwError(() => new Error('500')));
      const [buyer, landlord] = lines();
      expect(text(buyer.querySelector('.dos-cell--subject'))).toBe('Portail Atlas');
      expect(text(landlord.querySelector('.dos-cell--subject'))).toBe('Studio meublé');
      expect(buyer.querySelector('.dos-cell--next')).toBeNull();
      expect(text(buyer.querySelector('.pro-row__work'))).toContain('Yassine');
      expect(text(buyer.querySelector('ds-badge'))).toBe('Visite planifiée');
      expect(el().querySelector('.dos-preview .dos-next')).toBeNull();
      expect(el().querySelector('.dos-preview .dos-figure')).toBeNull();
      expect(component.error).toBeNull();
    });

    it('un dossier sans résumé (hors de la portée de l’agent) garde sa ligne commune', () => {
      start(of(summaries.slice(0, 1)));
      expect(lines()[0].querySelector('.dos-cell--next')).not.toBeNull();
      expect(lines()[1].querySelector('.dos-cell--next')).toBeNull();
      expect(text(lines()[1].querySelector('.dos-cell--subject'))).toBe('Studio meublé');
    });

    it('sans la place pour l’aperçu, la ligne garde le téléphone', () => {
      start(of(summaries), false);
      expect(text(lines()[0].querySelector('.pro-row__main'))).toBe('Nadia Idrissi Achat · +212600000101 · n° 1');
    });

    it('en changeant de page, seule la dernière demande de résumés compte', () => {
      const first = new Subject<unknown>();
      start(first);
      (dossierApiService.summaries as any).mockReturnValue(of([summaries[2]]));
      dossierApiService.list.and.returnValue(of({ content: [rows[2]], last: true, totalPages: 1, totalElements: 1, number: 0 } as any));
      component.loadDossiers();
      first.next(summaries);
      fixture.detectChanges();
      expect(lines()).toHaveLength(1);
      expect(component.summary(component.dossiers[0])!.id).toBe(3);
      expect(first.observed).toBe(false);
    });
  });

  describe('filtre par type et étapes du type (SF-03 EX-CRM-049 et 050)', () => {
    const SALE = 'CRM_MANDATE_SALE';
    const page = (content: unknown[] = [{ id: 1, leadName: 'Vendeur Offre', status: 'APPOINTMENT', caseType: SALE, updatedAt: '2024-01-02T10:00:00' }]) =>
      ({ content, last: true, totalPages: 1, totalElements: content.length, number: 0 }) as any;
    const statuses = commonStates;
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
      // Sans type : les états communs, nommés et comptés par le serveur.
      expect(component.statusFilters.map(f => [f.value, f.label, f.count])).toEqual([
        ['', 'Tous', undefined], ['NEW', 'Nouveau', 5], ['QUALIFYING', 'En qualification', 0], ['QUALIFIED', 'Qualifié', 0],
        ['APPOINTMENT', 'Rendez-vous', 4], ['WON', 'Gagné', 0], ['LOST', 'Perdu', 0],
      ]);
    });

    it('R-CRM-11 : les états communs, leur ordre et leurs libellés viennent du serveur, l’écran n’en tient aucune liste', () => {
      (dossierApiService.facets as any).mockReturnValue(of({
        ...all,
        statuses: [
          { status: 'WON', statusCode: 'CRM_CLOSED_WON', label: 'Signé', stage: 'WON', count: 3 },
          { status: 'WAITING', statusCode: 'CRM_WAITING', label: 'En attente', stage: 'OPEN', count: 1 },
        ],
      }));
      fixture.detectChanges();
      expect(component.statusFilters.map(f => [f.value, f.label, f.count])).toEqual([
        ['', 'Tous', undefined],
        // L'agence n'a pas renommé l'état dans son référentiel : le mot est celui du serveur.
        ['WON', 'Signé', 3],
        // État que l'écran ne connaît pas : il a sa puce, au libellé du serveur.
        ['WAITING', 'En attente', 1],
      ]);
      (dossierApiService.list as any).mockClear();
      component.showKanban();
      expect((dossierApiService.list as any).mock.calls.map((c: any[]) => c[0].status)).toEqual(['WON', 'WAITING']);
      expect(component.boardCommon.map(s => s.statusCode)).toEqual(['CRM_CLOSED_WON', 'CRM_WAITING']);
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

    it('EX-CRM-052 : avec un type, le tableau charge une colonne par étape du type, dans l’ordre du serveur', () => {
      fixture.detectChanges();
      component.setType(SALE);
      (dossierApiService.list as any).mockClear();
      component.showKanban();
      const calls = (dossierApiService.list as any).mock.calls.map((c: any[]) => c[0]);
      expect(calls.map((c: any) => c.statusCode)).toEqual(sale.stages.map(s => s.statusCode));
      expect(calls.every((c: any) => c.caseType === SALE && c.status === undefined && c.size === 25)).toBe(true);
      expect(component.boardStages.map(s => s.label)).toEqual(['Mandat signé', 'Offre déposée', 'En commercialisation', 'Négociation', 'Perdu']);
      expect(Object.keys(component.boardTotals)).toEqual(sale.stages.map(s => s.statusCode));
      expect(component.boardHint).toContain('Étapes du type Mandat de vente');
    });

    it('EX-CRM-052 : sans type, le tableau a une colonne par état commun donné par le serveur', () => {
      fixture.detectChanges();
      (dossierApiService.list as any).mockClear();
      component.showKanban();
      const calls = (dossierApiService.list as any).mock.calls.map((c: any[]) => c[0]);
      expect(calls.map((c: any) => c.status)).toEqual(['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST']);
      expect(calls.every((c: any) => c.caseType === undefined && c.statusCode === undefined)).toBe(true);
      expect(component.boardStages).toEqual([]);
      expect(component.boardCommon.map(s => s.status)).toEqual(['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST']);
      expect(component.boardHint).toContain('Colonnes communes');
    });

    it('EX-CRM-052 : changer de type dans le tableau remplace ses colonnes ; « Tous les types » rend les six', () => {
      fixture.detectChanges();
      component.showKanban();
      component.setType(SALE);
      expect(component.boardStages).toHaveLength(5);
      (dossierApiService.list as any).mockClear();
      component.setType('');
      expect(component.boardStages).toEqual([]);
      expect((dossierApiService.list as any).mock.calls.map((c: any[]) => c[0].status)).toHaveLength(6);
    });

    it('EX-CRM-052 : « Voir plus » d’une colonne du type lit la page suivante de cette étape', () => {
      fixture.detectChanges();
      component.setType(SALE);
      component.showKanban();
      component.loadMoreOf('CRM_NEGOTIATION');
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_NEGOTIATION', page: 1 }));
      expect(lastList().status).toBeUndefined();
    });

    describe('EX-CRM-051 : résumés des cartes du tableau', () => {
      const summaryOf = (id: number) => ({ id, caseType: SALE, subject: null, amount: { value: 1000 + id, currency: 'MAD', kind: 'LISTED_PRICE' }, next: null });
      const dossiersOf = (from: number, n: number) => Array.from({ length: n }, (_, i) => ({ id: from + i, leadName: `Vendeur ${from + i}`, status: 'NEW', caseType: SALE }));
      const summaryCalls = () => (dossierApiService.summaries as any).mock.calls.map((c: any[]) => c[0] as number[]);

      beforeEach(() => {
        (dossierApiService.summaries as any).mockImplementation((ids: number[]) => of(ids.map(summaryOf)));
      });

      it('le tableau lit le résumé de ses cartes avec elles, et le donne au tableau', () => {
        fixture.detectChanges();
        // Six colonnes communes, deux dossiers chacune : douze cartes, une seule demande de résumé.
        let from = 1;
        (dossierApiService.list as any).mockImplementation(() => { const p = page(dossiersOf(from, 2)); from += 2; return of(p); });
        (dossierApiService.summaries as any).mockClear();
        component.showKanban();
        expect(summaryCalls()).toEqual([[1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]]);
        expect(component.board).toHaveLength(12);
        expect([...component.boardSummaries.keys()]).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]);
        expect(component.boardSummaries.get(7)!.amount!.value).toBe(1007);
      });

      it('au-delà de cent cartes, une demande par centaine : le serveur n’en résume pas plus', () => {
        fixture.detectChanges();
        let from = 1;
        (dossierApiService.list as any).mockImplementation(() => { const p = page(dossiersOf(from, 25)); from += 25; return of(p); });
        (dossierApiService.summaries as any).mockClear();
        component.showKanban();
        expect(summaryCalls().map((ids: number[]) => ids.length)).toEqual([100, 50]);
        expect(summaryCalls()[1][0]).toBe(101);
        expect(component.boardSummaries.size).toBe(150);
      });

      it('un tableau sans dossier ne demande aucun résumé', () => {
        fixture.detectChanges();
        dossierApiService.list.and.returnValue(of(page([])));
        (dossierApiService.summaries as any).mockClear();
        component.showKanban();
        expect(dossierApiService.summaries).not.toHaveBeenCalled();
        expect(component.boardLoading).toBe(false);
      });

      it('si le résumé ne répond pas, le tableau s’affiche quand même, avec ses cartes communes', () => {
        fixture.detectChanges();
        (dossierApiService.summaries as any).mockReturnValue(throwError(() => new Error('500')));
        component.showKanban();
        expect(component.boardFailed).toBe(false);
        expect(component.boardLoading).toBe(false);
        expect(component.board.length).toBeGreaterThan(0);
        expect(component.boardSummaries.size).toBe(0);
      });

      it('« Voir plus » lit le résumé des cartes ajoutées et garde ceux déjà lus', () => {
        fixture.detectChanges();
        component.showKanban();
        const before = [...component.boardSummaries.keys()];
        expect(before).toEqual([1]);
        dossierApiService.list.and.returnValue(of(page(dossiersOf(40, 2))));
        (dossierApiService.summaries as any).mockClear();
        component.loadMoreOf('NEW');
        expect(summaryCalls()).toEqual([[40, 41]]);
        expect([...component.boardSummaries.keys()]).toEqual([1, 40, 41]);
        expect(component.board.map(d => d.id)).toEqual(expect.arrayContaining([40, 41]));
      });

      it('après un dépôt, le tableau relit ses cartes et leurs résumés : la prochaine action a pu changer', () => {
        fixture.detectChanges();
        component.showKanban();
        (dossierApiService.summaries as any).mockClear();
        component.loadBoard();
        expect(dossierApiService.summaries).toHaveBeenCalledTimes(1);
      });
    });

    it('R-CRM-11 : sans réponse des compteurs, le tableau n’invente aucune colonne ; il le dit et « Réessayer » le recharge', () => {
      (dossierApiService.facets as any).mockReturnValue(throwError(() => new Error('500')));
      fixture.detectChanges();
      (dossierApiService.list as any).mockClear();
      component.showKanban();
      fixture.detectChanges();
      expect(dossierApiService.list).not.toHaveBeenCalled();
      expect(component.boardFailed).toBe(true);
      expect(component.boardLoading).toBe(false);
      expect(el().querySelector('.dos-kanban-wrap [role="alert"]')!.textContent).toContain('Le tableau n’a pas pu être chargé.');

      (dossierApiService.facets as any).mockImplementation(() => of(all));
      el().querySelector<HTMLButtonElement>('.dos-kanban-wrap [role="alert"] button')!.click();
      expect(component.boardFailed).toBe(false);
      expect((dossierApiService.list as any).mock.calls.map((c: any[]) => c[0].status)).toHaveLength(6);
    });

    it('R-CRM-11 : si les étapes du type manquent mais que les états communs sont connus, le tableau garde ces colonnes', () => {
      (dossierApiService.facets as any).mockImplementation(() => of(all));
      fixture.detectChanges();
      component.setType(SALE);
      (dossierApiService.list as any).mockClear();
      component.showKanban();
      const calls = (dossierApiService.list as any).mock.calls.map((c: any[]) => c[0]);
      expect(calls).toHaveLength(6);
      expect(calls.every((c: any) => c.caseType === SALE && c.statusCode === undefined)).toBe(true);
      expect(component.boardFailed).toBe(false);
    });

    it('EX-CRM-052 : une carte déposée sur une clôture ouvre le dossier avec l’étape visée', () => {
      fixture.detectChanges();
      navigate.mockClear();
      component.closeFromBoard({ dossier: { id: 12 } as any, stage: 'LOST', statusCode: 'CRM_CLOSED_LOST' });
      expect(navigate).toHaveBeenCalledWith(['/pro/dossiers', 12], { queryParams: { conclure: 'perdu', vers: 'CRM_CLOSED_LOST' } });
      component.closeFromBoard({ dossier: { id: 12 } as any, stage: 'WON', statusCode: 'CRM_CLOSED_WON' });
      expect(navigate).toHaveBeenLastCalledWith(['/pro/dossiers', 12], { queryParams: { conclure: 'gagne', vers: 'CRM_CLOSED_WON' } });
    });

    it('sans réponse des compteurs, la liste s’affiche ; le filtre ne propose que « Tous » et l’état déjà choisi', () => {
      (dossierApiService.facets as any).mockReturnValue(throwError(() => new Error('500')));
      TestBed.inject(ActivatedRoute).queryParams = of({ status: 'APPOINTMENT' }) as any;
      fixture.detectChanges();
      expect(component.dossiers).toHaveLength(1);
      expect(component.statusFilters.map(f => [f.value, f.label])).toEqual([['', 'Tous'], ['APPOINTMENT', 'Rendez-vous']]);
      expect(component.activeStage).toBe('APPOINTMENT');
      expect(lastList()).toEqual(expect.objectContaining({ status: 'APPOINTMENT', statusCode: undefined }));
      component.setType(SALE);
      fixture.detectChanges();
      expect(typeChips().map(text)[3]).toBe('Mandat de vente Vendeurs');
      // « Tous » retire l'état : plus aucune puce ne le propose tant que le serveur ne répond pas.
      component.onStatusFilterChange('');
      expect(component.statusFilters.map(f => f.value)).toEqual(['']);
      expect(lastList()).toEqual(expect.objectContaining({ caseType: SALE, status: undefined, statusCode: undefined }));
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

    it('CA-CRM-45 : « Exporter » ouvre la fenêtre avec le type et l’étape que la liste montre', () => {
      const open = vi.spyOn(TestBed.inject(DsDialogService), 'open').mockReturnValue({ closed: of(undefined) } as any);
      fixture.detectChanges();
      component.onStatusFilterChange('APPOINTMENT');
      component.openExportDialog();
      expect(open).toHaveBeenLastCalledWith(LeadExportDialogComponent, expect.objectContaining({
        data: { caseType: undefined, statusCode: undefined, status: 'APPOINTMENT' },
      }));

      component.setType(SALE);
      component.onStatusFilterChange('CRM_NEGOTIATION');
      component.openExportDialog();
      expect(open).toHaveBeenLastCalledWith(LeadExportDialogComponent, expect.objectContaining({
        data: { caseType: SALE, statusCode: 'CRM_NEGOTIATION', status: undefined },
      }));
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
