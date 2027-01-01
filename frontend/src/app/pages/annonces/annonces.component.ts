import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { BreakpointObserver } from '@angular/cdk/layout';
import { AnnonceApiService, AnnonceResponse, AnnonceStatus, ListingWork, Page } from '../../services/annonce-api.service';
import { ListingImportResult } from '../../services/listing-import-api.service';
import { AnnonceAiBadgesComponent } from '../../components/annonce-ai-badges.component';
import { ListingImportDialogComponent } from '../../components/listing-import-dialog.component';
import { ListingPreviewComponent } from '../../components/listing-preview.component';
import { ListingThumbComponent } from '../../components/listing-thumb.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { ListingAlertApiService, ListingAlertView, SYNDICATION_FEATURE } from '../../services/listing-alert-api.service';
import { ListingAlertsListComponent } from './listing-alerts-list.component';
import { CATEGORY_OPTIONS, TYPE_OPTIONS, categoryLabel, typeLabel } from '../../utils/annonce-referentials';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { buyersLabel, listingTodo } from '../../utils/listing-todo';
import {
  DsBadgeComponent, DsBadgeStatus, DsButtonComponent, DsCardComponent, DsDialogService, DsEmptyStateComponent,
  DsFilterOption, DsIconComponent, DsInputComponent, DsSelectComponent, DsSelectOption, DsSkeletonComponent, DsTab, DsTabsComponent,
  FilterBarComponent, PageHeaderComponent,
} from '../../design-system';

export type ListingView = 'list' | 'cards';

/** Valeur du filtre « À vérifier », à côté des statuts. */
export const TO_CHECK = 'TO_CHECK';
const VIEW_KEY = 'atlas.annonces.affichage';
const NO_FILTERS = { city: '', type: '', category: '', roomsMin: '', priceMin: '', priceMax: '' };
type FilterKey = keyof typeof NO_FILTERS;

/** Vue choisie par l'utilisateur sur cet appareil ; la liste avec aperçu par défaut. */
function savedView(): ListingView {
  try {
    return localStorage.getItem(VIEW_KEY) === 'cards' ? 'cards' : 'list';
  } catch {
    return 'list';
  }
}

/**
 * Annonces de l'agence : recherche et filtres, puis une liste avec aperçu (par défaut) ou des
 * cartes, au choix de l'utilisateur. Chaque bien dit la première chose qu'il reste à faire.
 */
@Component({
  selector: 'app-annonces',
  standalone: true,
  templateUrl: './annonces.component.html',
  styleUrls: ['./annonces.component.scss'],
  imports: [
    FormsModule, RouterLink, WriteActionDirective, PageHeaderComponent, FilterBarComponent, DsBadgeComponent,
    DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent, DsSelectComponent,
    DsSkeletonComponent, DsTabsComponent, AnnonceAiBadgesComponent, ListingPreviewComponent, ListingThumbComponent,
    ListingAlertsListComponent,
  ],
})
export class AnnoncesComponent implements OnInit {
  private readonly api = inject(AnnonceApiService);
  private readonly router = inject(Router);
  private readonly dialog = inject(DsDialogService);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);
  private readonly features = inject(FeatureService);
  private readonly listingAlerts = inject(ListingAlertApiService);

  /**
   * Alertes de diffusion (SF-33, lot 3) : l'onglet existe quand le module de l'agent de diffusion
   * est ouvert à l'agence et que le serveur a répondu. Son chiffre est le nombre d'alertes à
   * traiter que la personne a le droit de lire.
   */
  readonly tab = signal<'toutes' | 'alertes'>('toutes');
  readonly alerts = signal<ListingAlertView | null>(null);
  readonly alertsFailed = signal(false);
  /** Le serveur a refusé la liste (module fermé, rôle sans accès) : pas d'onglet. */
  private readonly alertsRefused = signal(false);
  readonly tabs = computed<DsTab[]>(() => {
    if (this.alertsRefused() || !this.features.isEnabled(SYNDICATION_FEATURE)) return [];
    return [
      { value: 'toutes', label: 'Toutes les annonces' },
      { value: 'alertes', label: 'Alertes de diffusion', badge: this.alerts()?.alerts.length || undefined },
    ];
  });
  readonly onAlerts = computed(() => this.tab() === 'alertes' && this.tabs().length > 0);
  readonly direction = this.auth.hasRole('ADMIN') || this.auth.hasRole('MANAGER') || this.auth.hasRole('SUPER_ADMIN');
  readonly admin = this.auth.hasRole('ADMIN') || this.auth.hasRole('SUPER_ADMIN');

  readonly page = signal<Page<AnnonceResponse> | null>(null);
  readonly annonces = computed(() => this.page()?.content ?? []);
  readonly work = signal<Record<number, ListingWork>>({});
  readonly loading = signal(false);
  readonly failed = signal(false);

  readonly view = signal<ListingView>(savedView());
  /** Assez de place pour l'aperçu à côté de la liste. */
  readonly wide = signal(false);
  private readonly selectedId = signal<number | null>(null);
  readonly selected = computed(() => this.annonces().find(a => a.id === this.selectedId()) ?? this.annonces()[0] ?? null);

  /** Statut choisi, ou `TO_CHECK`. */
  readonly scope = signal<string>('');
  readonly toCheckCount = signal(0);
  readonly scopes = computed<DsFilterOption[]>(() => [
    { value: '', label: 'Tous' },
    { value: AnnonceStatus.PUBLISHED, label: 'En ligne' },
    { value: AnnonceStatus.DRAFT, label: 'Brouillons' },
    { value: AnnonceStatus.SUSPENDED, label: 'Suspendues' },
    { value: AnnonceStatus.ARCHIVED, label: 'Archivées' },
    { value: TO_CHECK, label: 'À vérifier', count: this.toCheckCount() || undefined },
  ]);

  search = '';
  filters = { ...NO_FILTERS };
  readonly panelOpen = signal(false);
  pageIndex = 0;
  readonly pageSize = 10;
  private requested = 0;
  private searchTimer?: ReturnType<typeof setTimeout>;

  readonly cityOptions = signal<DsSelectOption[]>([{ value: '', label: 'Toutes' }]);
  readonly typeOptions: DsSelectOption[] = [{ value: '', label: 'Tous' }, ...TYPE_OPTIONS];
  readonly categoryOptions: DsSelectOption[] = [{ value: '', label: 'Toutes' }, ...CATEGORY_OPTIONS];

  constructor() {
    inject(BreakpointObserver).observe('(min-width: 1100px)').subscribe(r => this.wide.set(r.matches));
  }

  ngOnInit(): void {
    if (this.route.snapshot.queryParamMap?.get('onglet') === 'alertes') this.tab.set('alertes');
    this.load();
    this.loadAlerts();
    this.countToCheck();
    this.api.getDistinctCities().subscribe({
      next: cities => this.cityOptions.set([{ value: '', label: 'Toutes' }, ...cities.filter(Boolean).map(c => ({ value: c, label: c }))]),
      error: () => undefined,
    });
  }

  /** « 39 annonces » ; vide pendant le premier chargement. */
  get total(): string {
    const n = this.page()?.totalElements;
    return this.failed() || n === undefined ? '' : `${n} ${n > 1 ? 'annonces' : 'annonce'}`;
  }

  load(): void {
    const ticket = ++this.requested;
    const number = (v: string): number | undefined => (`${v ?? ''}`.trim() === '' ? undefined : Number(v));
    this.loading.set(true);
    this.failed.set(false);
    const scope = this.scope();
    this.api.list({
      page: this.pageIndex,
      size: this.pageSize,
      sort: 'id,desc',
      q: this.search.trim() || undefined,
      status: scope && scope !== TO_CHECK ? (scope as AnnonceStatus) : undefined,
      toCheck: scope === TO_CHECK || undefined,
      city: this.filters.city || undefined,
      type: this.filters.type || undefined,
      category: this.filters.category || undefined,
      roomsMin: number(this.filters.roomsMin),
      priceMin: number(this.filters.priceMin),
      priceMax: number(this.filters.priceMax),
    }).subscribe({
      next: page => {
        // Réponse d'une recherche dépassée : la suivante est déjà partie.
        if (ticket !== this.requested) return;
        this.page.set(page);
        this.loading.set(false);
        this.loadWork(page.content.map(a => a.id));
      },
      error: () => {
        if (ticket !== this.requested) return;
        this.failed.set(true);
        this.loading.set(false);
      },
    });
  }

  private loadWork(ids: number[]): void {
    this.work.set({});
    if (!ids.length) return;
    const ticket = this.requested;
    this.api.work(ids).subscribe({
      next: rows => {
        if (ticket === this.requested) this.work.set(Object.fromEntries(rows.map(w => [w.annonceId, w])));
      },
      error: () => undefined,
    });
  }

  loadAlerts(): void {
    if (!this.features.isEnabled(SYNDICATION_FEATURE)) return;
    this.alertsFailed.set(false);
    this.listingAlerts.list({ status: 'OPEN' }).subscribe({
      next: view => this.alerts.set(view),
      error: err => {
        if (err?.status === 403 || err?.status === 404) this.alertsRefused.set(true);
        else this.alertsFailed.set(true);
      },
    });
  }

  /** L'onglet reste dans l'adresse : un lien ou un retour y ramène. */
  selectTab(tab: string): void {
    this.tab.set(tab === 'alertes' ? 'alertes' : 'toutes');
    this.router.navigate([], {
      relativeTo: this.route, queryParams: { onglet: tab === 'alertes' ? 'alertes' : null }, queryParamsHandling: 'merge', replaceUrl: true,
    });
  }

  /** Une annonce dépubliée depuis une alerte sort aussi de la liste des annonces en ligne. */
  onAlertsChanged(): void {
    this.loadAlerts();
    this.load();
  }

  private countToCheck(): void {
    this.api.list({ toCheck: true, size: 1 }).subscribe({ next: p => this.toCheckCount.set(p.totalElements), error: () => undefined });
  }

  setView(view: ListingView): void {
    this.view.set(view);
    try {
      localStorage.setItem(VIEW_KEY, view);
    } catch {
      // Stockage refusé par le navigateur : le choix vaut pour cette visite.
    }
  }

  onScope(scope: string): void {
    this.scope.set(scope);
    this.apply();
  }

  onSearch(text: string): void {
    this.search = text;
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.apply(), 300);
  }

  apply(): void {
    this.pageIndex = 0;
    this.load();
  }

  /** Filtres en cours, en clair ; chacun se retire seul. */
  get active(): { key: FilterKey; label: string }[] {
    const f = this.filters;
    const price = (v: string) => `${new Intl.NumberFormat('fr-FR').format(Number(v))} MAD`;
    const labels: Record<FilterKey, (v: string) => string> = {
      city: v => v,
      type: v => typeLabel(v),
      category: v => categoryLabel(v),
      roomsMin: v => `${v} pièces et plus`,
      priceMin: v => `Dès ${price(v)}`,
      priceMax: v => `Jusqu’à ${price(v)}`,
    };
    return (Object.keys(labels) as FilterKey[]).filter(k => `${f[k] ?? ''}` !== '').map(key => ({ key, label: labels[key](`${f[key]}`) }));
  }

  remove(key: FilterKey): void {
    this.filters = { ...this.filters, [key]: '' };
    this.apply();
  }

  reset(): void {
    this.filters = { ...NO_FILTERS };
    this.apply();
  }

  get narrowed(): boolean {
    return !!this.search.trim() || !!this.scope() || this.active.length > 0;
  }

  clearAll(): void {
    this.search = '';
    this.scope.set('');
    this.reset();
  }

  /** À côté de l'aperçu, une ligne se choisit ; sans la place, elle ouvre la fiche. */
  choose(a: AnnonceResponse): void {
    if (this.wide()) this.selectedId.set(a.id);
    else this.router.navigate(['/pro/annonces', a.id]);
  }

  selectedIs(a: AnnonceResponse): boolean {
    return this.selected() === a;
  }

  create(): void {
    this.router.navigate(['/pro/annonces/new']);
  }

  /** Import depuis Excel ou CSV : la liste est relue si des annonces ont été créées ou complétées. */
  openImport(): void {
    const ref = this.dialog.open<ListingImportResult | null>(ListingImportDialogComponent, { width: '760px' });
    ref.closed.subscribe(result => {
      if (result && (result.created > 0 || result.completed > 0)) this.apply();
    });
  }

  goTo(delta: number): void {
    this.pageIndex += delta;
    this.load();
  }

  badge(status: string): DsBadgeStatus {
    return status === 'PUBLISHED' ? 'active' : status === 'SUSPENDED' ? 'paused' : status === 'ARCHIVED' ? 'archived' : 'draft';
  }

  place(a: AnnonceResponse): string {
    return [a.district || a.city, a.surface ? `${a.surface} m²` : '', `n° ${a.id}`].filter(Boolean).join(' · ');
  }

  todo(a: AnnonceResponse): string | null {
    return listingTodo(a, this.work()[a.id]);
  }

  buyers(a: AnnonceResponse): string {
    const w = this.work()[a.id];
    return w ? buyersLabel(w.buyers) : '';
  }

  readonly statusLabel = annonceStatusLabel;
  readonly price = (a: AnnonceResponse): string => formatAnnoncePrice(a) || 'Prix à remplir';
}
