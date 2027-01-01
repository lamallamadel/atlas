import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { leadSourceLabel, leadSourceQuery } from '../../utils/lead-source';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { Router, ActivatedRoute, RouterLink } from '@angular/router';
import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';
import { DossierApiService, DossierCommonState, DossierFacets, DossierResponse, DossierStatus, DossierSummary, Page } from '../../services/dossier-api.service';
import { DossierListStateService } from '../../services/dossier-list-state.service';
import { AnnonceApiService, AnnonceResponse } from '../../services/annonce-api.service';
import { FilterPresetService } from '../../services/filter-preset.service';
import { UserPreferencesService } from '../../services/user-preferences.service';
import { DossierAction, MobileDossierCardComponent } from '../../components/mobile-dossier-card.component';
import { ArchivedDossiersDialogComponent, archiveRefusal } from '../../components/archived-dossiers-dialog.component';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import { DossierCreateDialogComponent } from './dossier-create-dialog.component';
import { ListingImportDialogComponent } from '../../components/listing-import-dialog.component';
import { RecentImportsDialogComponent } from '../../components/recent-imports-dialog.component';
import { ListingImportResult } from '../../services/listing-import-api.service';
import { LeadExportDialogComponent, LeadExportDialogData } from '../../components/lead-export-dialog.component';
import { FeatureService } from '../../services/feature.service';
import { ExportService } from '../../services/export.service';
import { DossierFilterApiService } from '../../services/dossier-filter-api.service';
import { MobileAction, MobileActionSheetComponent } from '../../components/mobile-action-sheet.component';
import { Observable, Subject, Subscription, forkJoin, of, timer } from 'rxjs';
import { catchError, debounceTime, map, startWith, switchMap, takeUntil } from 'rxjs/operators';
import { KanbanBoardComponent, type KanbanCloseRequest, type KanbanStage } from '../../components/kanban-board.component';
import { DossierBulkAssignComponent } from '../../components/dossier-bulk/dossier-bulk-assign.component';
import { AuthService } from '../../services/auth.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import {
  PageHeaderComponent,
  FilterBarComponent,
  DsFilterOption,
  DsButtonComponent,
  DsBadgeComponent,
  DsEmptyStateComponent,
  DsSkeletonComponent,
  DsCardComponent,
  DsIconComponent,
  DsToastService,
  DsDialogService,
  DsSelectComponent,
  DsSelectOption,
  DsInputComponent,
  DsBadgeStatus,
  DsTypeMarkComponent
} from '../../design-system';
import { LISTED_DOSSIER_TYPES, dossierType } from '../../utils/dossier-types';
import { commonStateLabel, stageLabel } from '../../utils/dossier-stages';
import { summaryAmount, summaryAmountNote, summaryMissingSubject, summaryNextTitle, summaryNextWhen, summaryPieces, summaryPlace, summaryPropertyFacts, summarySubject } from '../../utils/dossier-summary';
import { CommonModule } from '@angular/common';

import { WriteActionDirective } from '../../directives/write-action.directive';
interface AppliedFilter {
  key: string;
  label: string;
  value: string;
  displayValue: string;
}

@Component({
    selector: 'app-dossiers',
    standalone: true,
    templateUrl: './dossiers.component.html',
    styleUrls: ['./dossiers.component.scss'],
    imports: [WriteActionDirective, 
      CommonModule,
      RouterLink,
      FormsModule, 
      ReactiveFormsModule,
      KanbanBoardComponent, 
      MobileDossierCardComponent,
      PageHeaderComponent, 
      FilterBarComponent,
      DsButtonComponent, 
      DsBadgeComponent,
      DsEmptyStateComponent, 
      DsSkeletonComponent,
      DsCardComponent, 
      DsIconComponent,
      DsTypeMarkComponent,
      DsSelectComponent,
      DsInputComponent,
      DossierBulkAssignComponent,
    ]
})
export class DossiersComponent implements OnInit {
  private dossierApiService = inject(DossierApiService);
  private annonceApiService = inject(AnnonceApiService);
  private router = inject(Router);
  private route = inject(ActivatedRoute);
  private filterPresetService = inject(FilterPresetService);
  private userPreferencesService = inject(UserPreferencesService);
  private breakpointObserver = inject(BreakpointObserver);
  private dsDialogService = inject(DsDialogService);
  /** Modules de l'agence : « Exporter » n'apparaît qu'avec l'option export. */
  readonly features = inject(FeatureService);
  private exportService = inject(ExportService);
  private dossierFilterApi = inject(DossierFilterApiService);
  private toastService = inject(DsToastService);
  private destroyRef = inject(DestroyRef);
  private listState = inject(DossierListStateService);

  /** Chaque rechargement annule la requête précédente : seule la dernière réponse s'affiche. */
  private reload$ = new Subject<void>();

  dossiers: DossierResponse[] = [];
  /** Manager et admin cochent des dossiers pour les attribuer d'un coup. */
  readonly canBulkAssign = isManagerOrAdmin(inject(AuthService));
  /** La suppression d'un dossier est réservée à l'admin (DELETE /api/v1/dossiers/{id}). */
  readonly canArchive = inject(AuthService).hasRole('ADMIN');
  /** Import et annulation d'import : responsable de l'agence seulement (SF-03, EX-CRM-046). */
  readonly canImport = isManagerOrAdmin(inject(AuthService));
  selection: DossierResponse[] = [];
  readonly selectionLabel = (d: DossierResponse) => d.leadName || `dossier ${d.id}`;

  selectedIds(): number[] {
    return this.selection.map(d => d.id);
  }

  afterBulkAssign(): void {
    this.selection = [];
    this.loadDossiers();
  }
  page: Page<DossierResponse> | null = null;
  loading = false;
  error: string | null = null;

  viewMode: 'list' | 'kanban' = 'list';
  selectedStatus: DossierStatus | '' = '';
  phoneFilter = '';
  sourceFilter = '';
  searchQuery = '';
  /** Texte du champ ; `searchQuery` est ce qui part au serveur, 300 ms plus tard. */
  searchText = '';
  annonceSearchControl = new FormControl<string | AnnonceResponse>('');
  filteredAnnonces!: Observable<AnnonceResponse[]>;
  selectedAnnonceId: number | null = null;
  currentPage = 0;
  pageSize = 10;
  isMobile = false;
  filterPanelExpanded = false;
  appliedFilters: AppliedFilter[] = [];

  /**
   * Puces d'étape. Sans type choisi : les états communs à tous les types, que le serveur donne avec
   * leurs compteurs (SF-03 R-CRM-11). Tant qu'il n'a pas répondu, seule « Tous » est proposée.
   */
  statusFilters: DsFilterOption[] = [{ value: '', label: 'Tous' }];

  // ---------- Filtre par type et étapes du type (SF-03 EX-CRM-049 et 050) ----------

  /** Types proposés, dans l'ordre du référentiel. */
  readonly listedTypes = LISTED_DOSSIER_TYPES;
  /** Type choisi ; vide pour « Tous les types ». */
  selectedType = '';
  /** Étape exacte du type choisi (code du workflow) ; vide pour « Tous ». */
  selectedStage = '';
  /** Compteurs du serveur, pour les critères de la liste. */
  facets: DossierFacets | null = null;
  /** Les puces d'étape sont celles du type (filtre sur l'étape exacte), et non les six états communs. */
  stagesOfType = false;
  private facets$ = new Subject<void>();

  /** Puce d'étape active : une étape du type, ou un état commun. */
  get activeStage(): string {
    return this.stagesOfType ? this.selectedStage : this.selectedStatus;
  }

  /** Nombre de dossiers d'un type ; rien tant que le serveur n'a pas répondu. */
  typeCount(code: string): number | null {
    if (!this.facets) return null;
    return this.facets.types.find(t => t.caseType === code)?.count ?? 0;
  }

  setType(code: string): void {
    if (this.selectedType === code) return;
    this.selectedType = code;
    // Les étapes d'un type ne sont pas celles d'un autre : le filtre d'étape repart de « Tous ».
    this.selectedStage = '';
    this.selectedStatus = '';
    this.selection = [];
    this.syncUrl();
    this.reloadFromFirstPage();
  }

  /** Puces d'étape : celles du type choisi, sinon les états communs ; toutes dans l'ordre du serveur. */
  private applyFacets(facets: DossierFacets | null): void {
    this.facets = facets;
    let ofType = !!this.selectedType && !!facets?.stages.length;
    let chips: DsFilterOption[] = ofType
      ? facets!.stages.map(s => ({ value: s.statusCode, label: s.label, count: s.count }))
      : (facets?.statuses ?? []).map(s => ({ value: s.status, label: commonStateLabel(s), count: s.count }));
    // Sans réponse du serveur, l'étape déjà choisie reste visible et se retire d'un clic sur « Tous ».
    if (!ofType && this.selectedStage) {
      ofType = true;
      chips = [{ value: this.selectedStage, label: stageLabel(this.selectedStage) }];
    } else if (ofType && this.selectedStage && !chips.some(c => c.value === this.selectedStage)) {
      // Étape choisie que le serveur ne liste pas (aucun dossier, hors du parcours) : elle garde sa puce.
      chips = [...chips, { value: this.selectedStage, label: stageLabel(this.selectedStage), count: 0 }];
    } else if (!ofType && this.selectedStatus && !chips.some(c => c.value === this.selectedStatus)) {
      // De même pour un état commun déjà choisi, tant que le serveur n'a pas donné les siens.
      chips = [...chips, { value: this.selectedStatus, label: stageLabel(this.selectedStatus) }];
    }
    this.stagesOfType = ofType;
    this.statusFilters = [{ value: '', label: 'Tous' }, ...chips];
    // Les puces deviennent les étapes du type : un état commun encore actif n'aurait plus de puce
    // et filtrerait la liste sans se montrer. Il est retiré, et la liste rechargée sans lui.
    if (ofType && this.selectedStatus) {
      this.selectedStatus = '';
      this.syncUrl();
      this.currentPage = 0;
      if (this.viewMode === 'list') {
        this.loading = true;
        this.reload$.next();
      }
    }
    // Le tableau attendait ces étapes pour ses colonnes : celles du type, sinon les états communs.
    if (this.boardWaiting) {
      this.boardWaiting = false;
      const stages = this.selectedType ? facets?.stages ?? [] : [];
      const common = facets?.statuses ?? [];
      if (!stages.length && !common.length) {
        // Sans réponse du serveur, aucune colonne n'est connue : le tableau le dit et propose de réessayer.
        this.boardLoad?.unsubscribe();
        this.boardLoading = false;
        this.boardFailed = true;
      } else {
        this.loadColumns(stages, common);
      }
    }
  }

  /** Le type et l'étape restent dans l'adresse : on les retrouve au retour d'un dossier. */
  private syncUrl(): void {
    const queryParams = { type: this.selectedType || null, etape: this.selectedStage || null, status: this.selectedStatus || null };
    this.urlState = DossiersComponent.urlKey({ ...queryParams, source: this.route.snapshot?.queryParams?.['source'] });
    this.listState.remember(queryParams);
    this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** Ce que cet écran vient d'écrire dans l'adresse : inutile de recharger quand elle le renvoie. */
  private urlState: string | null = null;
  private static urlKey(p: Record<string, unknown>): string {
    return [p['type'], p['etape'], p['status'], p['source']].map(v => v ?? '').join('|');
  }

  /** Même mot que la carte de statut et le journal d'activité (SF-03 EX-CRM-048). */
  readonly statusLabel = (status: string): string => (status ? stageLabel(status) : '');

  badge(status: string): DsBadgeStatus {
    const map: Record<string, DsBadgeStatus> = { NEW: 'new', QUALIFYING: 'qualification', QUALIFIED: 'info', APPOINTMENT: 'rdv', WON: 'won', LOST: 'lost' };
    return map[status] ?? 'neutral';
  }

  /** « 42 dossiers » ; vide pendant le premier chargement. */
  get total(): string {
    const n = this.page?.totalElements;
    return this.error || n === undefined ? '' : `${n} ${n > 1 ? 'dossiers' : 'dossier'}`;
  }

  readonly agent = (d: DossierResponse): string => (d.assignedTo ? d.assignedToName || d.assignedTo : 'À attribuer');
  readonly source = (d: DossierResponse): string => leadSourceLabel(d.leadSource || d.source);
  /** Libellé, rôle et repère du type (référentiel unique, SF-03 EX-CRM-047). */
  readonly type = (d: DossierResponse) => dossierType(d.caseType);
  readonly contact = (d: DossierResponse): string => [this.type(d).label, d.leadPhone, `n° ${d.id}`].filter(Boolean).join(' · ');
  /** Sous le nom, dans l'aperçu : le type et le rôle qu'il donne à la personne. */
  readonly kind = (d: DossierResponse): string => {
    const t = this.type(d);
    return [t.label, t.label ? t.role : null, `n° ${d.id}`].filter(Boolean).join(' · ');
  };

  // ---------- Colonnes et aperçu par type (SF-03 EX-CRM-051) ----------

  /** Résumé par type des dossiers de la page ; vide tant que le serveur n'a pas répondu, ou s'il a échoué. */
  private summaries = new Map<number, DossierSummary>();
  private summaries$ = new Subject<number[]>();

  /** Résumé d'un dossier ; absent, la ligne garde son contenu commun (annonce ou source, agent, date). */
  readonly summary = (d: DossierResponse): DossierSummary | undefined => this.summaries.get(d.id);

  /** En-têtes des colonnes : ceux du type choisi, sinon des intitulés qui valent pour tous. */
  get columns(): string[] {
    const t = this.selectedType ? dossierType(this.selectedType) : null;
    return t
      ? [t.role, t.subject, t.keyFigure?.short ?? 'Montant', 'Étape', 'Prochaine action']
      : ['Client', 'Recherche ou bien', 'Montant', 'Étape', 'Prochaine action'];
  }

  /** Sous le nom : le type quand la liste les mêle, le téléphone quand l'aperçu ne le montre pas, le numéro. */
  readonly rowKind = (d: DossierResponse): string =>
    [this.selectedType ? '' : this.type(d).label, this.wide ? '' : d.leadPhone, `n° ${d.id}`].filter(Boolean).join(' · ');

  /** L'étape exacte du dossier, dans les mots de l'agence ; l'état commun n'en donne que la teinte. */
  readonly stage = (d: DossierResponse): string => stageLabel(d.statusCode || d.status);

  /** Recherche ou bien ; l'annonce du dossier quand le résumé n'en dit rien. */
  readonly subject = (d: DossierResponse): string => summarySubject(this.summary(d)) || d.annonceTitle || '';
  /** Ce qui manque encore, quand ni recherche ni bien ne sont connus. */
  readonly subjectMissing = (d: DossierResponse): string => summaryMissingSubject(this.type(d));
  readonly place = (d: DossierResponse): string => summaryPlace(this.summary(d));
  readonly propertyFacts = (d: DossierResponse): string => summaryPropertyFacts(this.summary(d));
  readonly amount = (d: DossierResponse): string => summaryAmount(this.summary(d));
  /** Nom entier du chiffre clé pour qui n'en voit pas la colonne : « Budget maximum », « Loyer demandé »… */
  readonly figure = (d: DossierResponse): string => this.type(d).keyFigure?.label ?? 'Montant';
  /** Sous le montant : ce qu'il mesure quand la liste mêle les types, et « par mois » pour un loyer. */
  readonly amountNote = (d: DossierResponse): string => summaryAmountNote(this.type(d), !this.selectedType);
  /** Dans l'aperçu : « Loyer maximum par mois ». */
  readonly figureLabel = (d: DossierResponse): string => {
    const figure = this.type(d).keyFigure;
    return figure ? `${figure.label}${figure.perMonth ? ' par mois' : ''}` : '';
  };
  readonly placeLabel = (d: DossierResponse): string => (this.type(d).family === 'mandate' ? 'Quartier' : 'Secteurs');
  readonly nextTitle = (d: DossierResponse): string => summaryNextTitle(this.summary(d)?.next);
  readonly nextWhen = (d: DossierResponse): string => summaryNextWhen(this.summary(d)?.next);
  readonly late = (d: DossierResponse): boolean => !!this.summary(d)?.next?.late;
  readonly pieces = (d: DossierResponse): string => summaryPieces(this.summary(d));
  /** Dossier gagné ou perdu : plus rien n'est attendu. */
  readonly closed = (d: DossierResponse): boolean => d.status === DossierStatus.WON || d.status === DossierStatus.LOST;

  /** `short` : sans l'année quand c'est l'année en cours. */
  day(value: string | null | undefined, short = false): string {
    const date = new Date(value ?? '');
    if (isNaN(date.getTime())) return '';
    return short && date.getFullYear() === new Date().getFullYear()
      ? date.toLocaleDateString('fr-FR', { day: 'numeric', month: 'short' }) : date.toLocaleDateString('fr-FR');
  }

  /** Assez de place pour l'aperçu à côté de la liste. */
  wide = false;
  private currentId: number | null = null;

  get current(): DossierResponse | null {
    return this.dossiers.find(d => d.id === this.currentId) ?? this.dossiers[0] ?? null;
  }

  /** À côté de l'aperçu, une ligne se choisit ; sans la place, elle ouvre le dossier. */
  choose(d: DossierResponse): void {
    if (this.wide) this.currentId = d.id;
    else this.goToDossier(d.id);
  }

  isChecked(d: DossierResponse): boolean { return this.selection.some(s => s.id === d.id); }

  check(d: DossierResponse, checked: boolean): void {
    const others = this.selection.filter(s => s.id !== d.id);
    this.selection = checked ? [...others, d] : others;
  }

  get allChecked(): boolean { return this.dossiers.length > 0 && this.dossiers.every(d => this.isChecked(d)); }

  checkAll(checked: boolean): void { this.selection = checked ? [...this.dossiers] : []; }

  get narrowed(): boolean {
    return !!this.searchQuery.trim() || !!this.selectedStatus || !!this.selectedStage || !!this.selectedType
      || this.assigneeScope !== 'all' || this.appliedFilters.length > 0;
  }

  /** Seul le type restreint la liste : l'état vide le nomme (« Aucun dossier de type Mandat de vente »). */
  get emptyType(): string {
    const only = !!this.selectedType && !this.searchQuery.trim() && !this.selectedStatus && !this.selectedStage
      && this.assigneeScope === 'all' && !this.appliedFilters.length;
    return only ? dossierType(this.selectedType).label : '';
  }

  constructor() {
    this.reload$.pipe(
      switchMap(() => this.dossierApiService.list({
        ...this.criteria(),
        page: this.currentPage,
        size: this.pageSize,
        status: this.selectedStatus || undefined,
        caseType: this.selectedType || undefined,
        statusCode: this.selectedStage || undefined,
      }).pipe(
        map(response => ({ response: response as Page<DossierResponse> | null })),
        catchError(() => of({ response: null as Page<DossierResponse> | null }))
      )),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(({ response }) => {
      this.loading = false;
      if (response) {
        this.error = null;
        this.page = response;
        this.dossiers = response.content;
        // Les résumés déjà lus restent le temps que ceux de la page arrivent : pas de saut à l'écran.
        const ids = response.content.map(d => d.id);
        this.summaries = new Map([...this.summaries].filter(([id]) => ids.includes(id)));
        this.summaries$.next(ids);
      } else {
        this.error = 'Échec du chargement des dossiers';
        this.toastService.error(this.error);
      }
    });
  }

  ngOnInit(): void {
    // Résumés de la page affichée, en une requête. Un échec laisse les lignes comme avant ce lot.
    this.summaries$.pipe(
      switchMap(ids => (ids.length ? this.dossierApiService.summaries(ids).pipe(catchError(() => of(null))) : of([]))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(list => { this.summaries = new Map((list ?? []).map(s => [s.id, s])); });
    // Compteurs : mêmes critères que la liste, sans l'étape. Seule la dernière réponse compte.
    this.facets$.pipe(
      switchMap(() => this.dossierApiService.facets({ ...this.criteria(), caseType: this.selectedType || undefined }).pipe(
        catchError(() => of(null))
      )),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(facets => this.applyFacets(facets));
    this.features.load();
    this.setupAnnonceAutocomplete();
    this.searchInput$.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(q => {
      this.searchQuery = q;
      this.reloadFromFirstPage();
    });
    // Annulable : Réinitialiser / retirer la puce pendant les 300 ms ne doit pas remettre la source.
    this.sourceInput$.pipe(
      switchMap(source => timer(300).pipe(map(() => source), takeUntil(this.cancelSource$))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(source => {
      this.sourceFilter = source;
      this.refreshAppliedFilters();
      this.reloadFromFirstPage();
    });
    this.annonceSearch$.pipe(
      debounceTime(300),
      switchMap(term => this.annonceApiService.list({ q: term || undefined, size: 50, sort: 'updatedAt,desc' }).pipe(
        catchError(() => of(null))
      )),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(page => { if (page) this.setAnnonceOptions(page.content); });
    this.breakpointObserver.observe('(min-width: 1100px)').subscribe(r => { this.wide = r.matches; });
    this.breakpointObserver.observe([Breakpoints.Handset])
      .subscribe(result => { this.isMobile = result.matches; });

    this.route.queryParams.subscribe(params => {
      const key = DossiersComponent.urlKey(params);
      const own = key === this.urlState;
      this.urlState = key;
      if (own) return;
      const type = typeof params['type'] === 'string' && this.listedTypes.some(t => t.code === params['type']) ? params['type'] : '';
      this.selectedType = type;
      this.selectedStage = type && typeof params['etape'] === 'string' ? params['etape'] : '';
      // Une étape exacte l'emporte sur l'état commun : les deux ne se cumulent pas.
      this.selectedStatus = !this.selectedStage && params['status'] ? params['status'] as DossierStatus : '';
      // Une étape lue dans l'adresse filtre déjà sur l'étape exacte, avant le retour des compteurs.
      this.stagesOfType = !!this.selectedStage;
      // Le lien « Dossiers » de la fiche ramène à la liste telle qu'elle est ici.
      this.listState.remember({ type: this.selectedType, etape: this.selectedStage, status: this.selectedStatus });
      if (params['source']) {
        this.sourceFilter = leadSourceLabel(params['source']);
        this.linkedSource = { label: this.sourceFilter, value: params['source'] };
      }
      this.refreshAppliedFilters();
      this.loadDossiers();
      // Lien « Importer des leads » de l'accueil et de la liste de démarrage de l'essai.
      if (params['import'] === '1') {
        this.router.navigate([], { relativeTo: this.route, queryParams: { import: null }, queryParamsHandling: 'merge', replaceUrl: true });
        this.openImportDialog('leads');
      }
    });
  }

  loadDossiers(): void {
    if (this.viewMode === 'kanban') { this.loadBoard(); return; }
    this.facets$.next();
    this.loading = true;
    this.reload$.next();
  }

  /** Source venue d'un lien : affichée en français, cherchée telle qu'elle est enregistrée. */
  private linkedSource: { label: string; value: string } | null = null;

  /** Filtres communs à la liste et au tableau. */
  private criteria() {
    return {
      leadPhone: this.phoneFilter.trim() || undefined,
      leadSource: (this.linkedSource?.label === this.sourceFilter ? this.linkedSource.value : leadSourceQuery(this.sourceFilter)) || undefined,
      annonceId: this.selectedAnnonceId || undefined,
      assignee: this.assigneeScope === 'all' ? undefined : this.assigneeScope,
      q: this.searchQuery.trim() || undefined,
    };
  }

  // ---------- Kanban : chaque colonne est chargée pour elle-même ----------

  board: DossierResponse[] = [];
  /** Étapes du type montrées en colonnes (SF-03 EX-CRM-052) ; vide : les six colonnes communes. */
  boardStages: KanbanStage[] = [];
  /** Type dont le tableau montre les étapes : celui des colonnes affichées, pas celui en cours de chargement. */
  private boardType = '';
  boardTotals: Record<string, number> = {};
  /** Résumé par type des cartes du tableau (SF-03 EX-CRM-051) ; vide si le serveur ne l'a pas rendu. */
  boardSummaries: ReadonlyMap<number, DossierSummary> = new Map();
  /** États communs à tous les types, donnés par le serveur : les colonnes du tableau sans type choisi. */
  boardCommon: DossierCommonState[] = [];
  boardLoading = false;
  boardFailed = false;
  boardMore: string | null = null;
  private boardPages: Record<string, number> = {};
  private boardLoad?: Subscription;
  /** Le tableau attend les étapes du type, qui arrivent avec les compteurs. */
  private boardWaiting = false;
  private static readonly BOARD_SIZE = 25;
  /** Nombre de dossiers que le serveur résume en une demande (`GET /dossiers/summaries`). */
  private static readonly SUMMARY_BATCH = 100;

  /** Ce que montrent les colonnes, et où se conclut un dossier. */
  get boardHint(): string {
    return this.boardStages.length
      ? `Étapes du type ${dossierType(this.boardType).label}, dans l’ordre de son workflow. Une carte déposée sur une étape de clôture ouvre le dossier pour le conclure.`
      : 'Colonnes communes à tous les types. Choisissez un type pour voir toutes ses étapes.';
  }

  showList(): void {
    if (this.viewMode === 'list') return;
    this.viewMode = 'list';
    this.boardWaiting = false;
    this.reloadFromFirstPage();
  }

  showKanban(): void {
    if (this.viewMode === 'kanban') return;
    this.viewMode = 'kanban';
    this.loadBoard();
  }

  /** Une colonne : une étape exacte du type choisi, ou l'un des six états communs. */
  private column(id: string, page: number, byType: boolean): Observable<Page<DossierResponse>> {
    const step = byType ? { statusCode: id } : { status: id as DossierStatus };
    return this.dossierApiService.list({ ...this.criteria(), caseType: this.selectedType || undefined, ...step, page, size: DossiersComponent.BOARD_SIZE });
  }

  /**
   * Recharge le tableau et ses compteurs. Les colonnes sont lues d'abord, avec les compteurs : les
   * étapes du type choisi, sinon les états communs à tous les types (SF-03 R-CRM-11).
   */
  loadBoard(): void {
    this.boardLoad?.unsubscribe();
    this.boardMore = null;
    this.boardLoading = !this.board.length;
    this.boardFailed = false;
    this.boardWaiting = true;
    this.facets$.next();
  }

  /**
   * Résumés des cartes, lus avec leurs dossiers pour que la carte s'affiche d'un coup. Le serveur en
   * rend cent par demande : une demande par centaine. Un échec laisse les cartes communes.
   */
  private withSummaries<T>(source: Observable<T>, dossiersOf: (value: T) => DossierResponse[]): Observable<{ value: T; summaries: DossierSummary[] }> {
    return source.pipe(switchMap(value => {
      const ids = dossiersOf(value).map(d => d.id);
      const batches: number[][] = [];
      for (let i = 0; i < ids.length; i += DossiersComponent.SUMMARY_BATCH) batches.push(ids.slice(i, i + DossiersComponent.SUMMARY_BATCH));
      if (!batches.length) return of({ value, summaries: [] as DossierSummary[] });
      return forkJoin(batches.map(batch => this.dossierApiService.summaries(batch).pipe(catchError(() => of([] as DossierSummary[]))))).pipe(
        map(lists => ({ value, summaries: lists.flat() })),
      );
    }));
  }

  private loadColumns(stages: KanbanStage[], common: DossierCommonState[]): void {
    const ids = stages.length ? stages.map(s => s.statusCode) : common.map(s => s.status as string);
    this.boardLoad?.unsubscribe();
    this.boardLoad = this.withSummaries(forkJoin(ids.map(id => this.column(id, 0, stages.length > 0))), pages => pages.flatMap(p => p.content)).subscribe({
      next: ({ value: pages, summaries }) => {
        this.boardStages = stages;
        this.boardCommon = common;
        this.boardType = stages.length ? this.selectedType : '';
        this.boardSummaries = new Map(summaries.map(s => [s.id, s]));
        this.board = pages.flatMap(p => p.content);
        this.boardTotals = Object.fromEntries(ids.map((id, i) => [id, pages[i].totalElements]));
        this.boardPages = {};
        this.boardLoading = false;
      },
      error: () => { this.boardLoading = false; this.boardFailed = true; },
    });
  }

  loadMoreOf(id: string): void {
    const page = (this.boardPages[id] ?? 0) + 1;
    this.boardMore = id;
    this.boardLoad = this.withSummaries(this.column(id, page, this.boardStages.length > 0), p => p.content).subscribe({
      next: ({ value: p, summaries }) => {
        this.boardPages[id] = page;
        const known = new Set(this.board.map(d => d.id));
        this.boardSummaries = new Map([...this.boardSummaries, ...summaries.map(s => [s.id, s] as const)]);
        this.board = [...this.board, ...p.content.filter(d => !known.has(d.id))];
        this.boardTotals = { ...this.boardTotals, [id]: p.totalElements };
        this.boardMore = null;
      },
      error: () => { this.boardMore = null; this.toastService.error('Les dossiers suivants n’ont pas pu être chargés'); },
    });
  }

  /** « Gagné » et « Perdu » se terminent sur le dossier : bien et prix, ou raison. */
  closeFromBoard(close: KanbanCloseRequest): void {
    this.router.navigate(['/pro/dossiers', close.dossier.id], {
      queryParams: { conclure: close.stage === 'WON' ? 'gagne' : 'perdu', vers: close.statusCode },
    });
  }

  /** Tous les dossiers, les miens, ou ceux à attribuer. */
  assigneeScope: 'all' | 'me' | 'unassigned' = 'all';

  setAssigneeScope(scope: 'all' | 'me' | 'unassigned'): void {
    if (this.assigneeScope === scope) return;
    this.assigneeScope = scope;
    this.currentPage = 0;
    this.loadDossiers();
  }

  /** Avec un type choisi, la puce porte une étape exacte du type ; sinon un des six états communs. */
  onStatusFilterChange(value: string): void {
    if (this.stagesOfType) {
      this.selectedStage = value;
      this.selectedStatus = '';
    } else {
      this.selectedStatus = value as DossierStatus | '';
      this.selectedStage = '';
    }
    this.syncUrl();
    this.reloadFromFirstPage();
  }

  /** Recherche dans le nom ou le téléphone, côté serveur, 300 ms après la dernière frappe. */
  onSearchChange(query: string): void {
    this.searchText = query ?? '';
    this.searchInput$.next(query ?? '');
  }

  openAdvancedFilters(): void {
    this.filterPanelExpanded = !this.filterPanelExpanded;
    if (this.filterPanelExpanded && this.annonceOptions.length <= 1) this.loadAnnonceOptions();
  }

  // ---------- Filtres avancés ----------

  annonceOptions: DsSelectOption[] = [{ value: '', label: 'Toutes les annonces' }];
  annonceFilterValue = '';
  annonceSearchTerm = '';
  private searchInput$ = new Subject<string>();
  private sourceInput$ = new Subject<string>();
  private cancelSource$ = new Subject<void>();
  private annonceSearch$ = new Subject<string>();

  /** 50 annonces les plus récentes ; « Rechercher une annonce » interroge le serveur pour les autres. */
  private loadAnnonceOptions(): void {
    this.annonceSearch$.next('');
  }

  onAnnonceSearchChange(term: string): void {
    this.annonceSearchTerm = term ?? '';
    this.annonceSearch$.next(this.annonceSearchTerm.trim());
  }

  private setAnnonceOptions(annonces: AnnonceResponse[]): void {
    const options: DsSelectOption[] = annonces.map(a => ({
      value: String(a.id),
      label: `${a.title || 'Sans titre'}${a.city ? ' — ' + a.city : ''}`
    }));
    // L'annonce sélectionnée reste dans la liste même si la recherche ne la renvoie pas.
    const selected = this.annonceOptions.find(o => o.value && o.value === this.annonceFilterValue);
    if (selected && !options.some(o => o.value === selected.value)) options.unshift(selected);
    this.annonceOptions = [{ value: '', label: 'Toutes les annonces' }, ...options];
  }

  onAnnonceFilterChange(value: string): void {
    this.annonceFilterValue = value || '';
    this.selectedAnnonceId = value ? Number(value) : null;
    this.refreshAppliedFilters();
    this.reloadFromFirstPage();
  }

  onSourceFilterChange(value: string): void {
    this.sourceInput$.next(value ?? '');
  }

  private cancelPendingSource(): void {
    this.cancelSource$.next();
  }

  resetAdvancedFilters(): void {
    this.cancelPendingSource();
    this.annonceFilterValue = '';
    this.selectedAnnonceId = null;
    this.sourceFilter = '';
    this.refreshAppliedFilters();
    this.reloadFromFirstPage();
  }

  private reloadFromFirstPage(): void {
    this.currentPage = 0;
    this.loadDossiers();
  }

  /** Puces « filtres actifs » sous la barre (annonce, source). */
  private refreshAppliedFilters(): void {
    const chips: AppliedFilter[] = [];
    if (this.selectedAnnonceId) {
      const label = this.annonceOptions.find(o => o.value === String(this.selectedAnnonceId))?.label || `#${this.selectedAnnonceId}`;
      chips.push({ key: 'selectedAnnonceId', label: 'Annonce', value: String(this.selectedAnnonceId), displayValue: label });
    }
    if (this.sourceFilter.trim()) {
      chips.push({ key: 'sourceFilter', label: 'Source', value: this.sourceFilter.trim(), displayValue: this.sourceFilter.trim() });
    }
    this.appliedFilters = chips;
  }

  createDossier(): void {
    const dialogRef = this.dsDialogService.open<any>(DossierCreateDialogComponent, { width: '600px' });
    dialogRef.closed.subscribe(result => {
      if (result?.openExisting) {
        this.goToDossier(result.openExisting);
      } else if (result?.id) {
        // L'agent continue sur le dossier qu'il vient de créer (la liste ne le montrerait pas
        // forcément en premier).
        this.toastService.success('Dossier créé');
        this.goToDossier(result.id);
      }
    });
  }

  /**
   * Cartes mobiles : la carte ouvre le dossier, « Appeler » compose le numéro, le message ouvre les
   * échanges ; le reste passe par la feuille d'actions. « Archiver » masque le dossier sans toucher à son
   * statut : une affaire perdue se clôt sur la fiche, avec sa raison.
   */
  onMobileAction(event: DossierAction): void {
    const d = event.dossier;
    switch (event.type) {
      case 'view': this.goToDossier(d.id); return;
      case 'call': this.dial(d); return;
      case 'message': this.router.navigate(['/pro/dossiers', d.id], { queryParams: { onglet: 'messages' } }); return;
    }
    const actions: MobileAction[] = [
      { icon: 'eye', label: 'Voir le dossier', action: 'view', color: 'primary' },
      ...(d.leadPhone ? [{ icon: 'phone', label: 'Appeler', action: 'call' } as MobileAction] : []),
      ...(this.canArchive ? [{ icon: 'folder', label: 'Archiver le dossier', action: 'archive', divider: true } as MobileAction] : []),
    ];
    const dialogRef = this.dsDialogService.open<string>(MobileActionSheetComponent, {
      panelClass: 'ds-dialog-panel--bottom-sheet',
      data: { title: d.leadName || 'Dossier', subtitle: d.leadPhone ?? undefined, actions }
    });
    dialogRef.closed.subscribe(action => {
      switch (action) {
        case 'view': this.goToDossier(d.id); break;
        case 'call': this.dial(d); break;
        case 'archive': this.confirmArchiveDossier(d); break;
      }
    });
  }

  /** Compose le numéro sur le téléphone de l'agent (pas de téléphonie intégrée). */
  dial(d: DossierResponse): void {
    if (d.leadPhone) window.location.href = `tel:${d.leadPhone.replace(/\s+/g, '')}`;
  }

  confirmArchiveDossier(dossier: DossierResponse): void {
    const dialogRef = this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      data: {
        title: 'Archiver le dossier',
        message: `Le dossier de ${dossier.leadName || 'ce prospect'} disparaîtra des listes et de l’agenda. Rien n’est effacé : vous pourrez le restaurer depuis « Archivés ».`,
        confirmLabel: 'Archiver',
        icon: 'folder'
      }
    });

    dialogRef.closed.subscribe(confirmed => {
      if (!confirmed) return;
      this.dossierApiService.archive(dossier.id).subscribe({
        next: () => {
          this.toastService.success('Dossier archivé');
          this.loadDossiers();
        },
        error: (err) => this.toastService.error(archiveRefusal(err))
      });
    });
  }

  openArchived(): void {
    this.dsDialogService.open<boolean>(ArchivedDossiersDialogComponent, { width: '640px' })
      .closed.subscribe(restored => { if (restored) this.loadDossiers(); });
  }

  /**
   * Import simulé avant écriture (SF-31) : dossiers d'un type choisi depuis le bouton, leads depuis
   * le lien de l'accueil (SF-03, EX-CRM-040). Réservé au responsable (EX-CRM-046).
   */
  openImportDialog(kind: 'dossiers' | 'leads' = 'dossiers'): void {
    if (!this.canImport) return;
    this.dsDialogService.open<ListingImportResult | null>(ListingImportDialogComponent, { width: '760px', data: { kind } })
      .closed.subscribe(r => { if (r && (r.created || r.completed)) this.loadDossiers(); });
  }

  /** Imports des 14 derniers jours, annulables en un clic (EX-CRM-045). */
  openRecentImports(): void {
    this.dsDialogService.open<boolean>(RecentImportsDialogComponent, { width: '680px' })
      .closed.subscribe(changed => { if (changed) this.loadDossiers(); });
  }

  openExportDialog(): void {
    // L'export part de ce que la liste montre : son type et son étape (SF-03 EX-CRM-083).
    const data: LeadExportDialogData = {
      caseType: this.selectedType || undefined,
      statusCode: this.selectedStage || undefined,
      status: this.selectedStatus || undefined,
    };
    this.dsDialogService.open(LeadExportDialogComponent, { width: '800px', data });
  }

  goToDossier(id: number): void {
    this.router.navigate(['/pro/dossiers', id]);
  }

  trackByDossierId(index: number, d: DossierResponse): number { return d.id; }

  previousPage(): void { if (this.currentPage > 0) { this.currentPage--; this.loadDossiers(); } }
  nextPage(): void { if (this.page && !this.page.last) { this.currentPage++; this.loadDossiers(); } }

  removeFilter(filter: AppliedFilter): void {
    this.appliedFilters = this.appliedFilters.filter(f => f.key !== filter.key);
    switch (filter.key) {
      case 'selectedStatus': this.selectedStatus = ''; this.selectedStage = ''; break;
      case 'phoneFilter': this.phoneFilter = ''; break;
      case 'sourceFilter': this.cancelPendingSource(); this.sourceFilter = ''; break;
      case 'selectedAnnonceId': this.selectedAnnonceId = null; this.annonceFilterValue = ''; break;
    }
    this.loadDossiers();
  }
  clearFilters(): void {
    this.cancelPendingSource();
    this.appliedFilters = [];
    this.selectedStatus = '';
    this.selectedStage = '';
    this.selectedType = '';
    this.phoneFilter = '';
    this.sourceFilter = '';
    this.selectedAnnonceId = null;
    this.annonceFilterValue = '';
    this.searchText = '';
    this.searchQuery = '';
    this.assigneeScope = 'all';
    this.syncUrl();
    this.reloadFromFirstPage();
  }

  private setupAnnonceAutocomplete(): void {
    this.filteredAnnonces = this.annonceSearchControl.valueChanges.pipe(
      startWith(''),
      debounceTime(300),
      switchMap(value => {
        const term = typeof value === 'string' ? value : (value?.title || '');
        return this.annonceApiService.list({ q: term, size: 20 }).pipe(map(page => page.content));
      })
    );
  }
}
