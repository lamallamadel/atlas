import { Component, OnInit, inject } from '@angular/core';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { Router } from '@angular/router';
import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';
import { AnnonceApiService, AnnonceResponse, AnnonceStatus, Page } from '../../services/annonce-api.service';
import { listStaggerAnimation, itemAnimation } from '../../animations/list-animations';
import { FormsModule } from '@angular/forms';
import { DecimalPipe, CommonModule } from '@angular/common';
import { AnnonceAiBadgesComponent } from '../../components/annonce-ai-badges.component';
import { CATEGORY_OPTIONS, TYPE_OPTIONS } from '../../utils/annonce-referentials';
import { MobileFilterSheetComponent, FilterConfig } from '../../components/mobile-filter-sheet.component';
import { ListingImportDialogComponent } from '../../components/listing-import-dialog.component';
import { ListingImportResult } from '../../services/listing-import-api.service';
import { 
  PageHeaderComponent, 
  FilterBarComponent, 
  DsFilterOption,
  DsButtonComponent, 
  DsBadgeComponent, 
  DsBadgeStatus,
  DsEmptyStateComponent, 
  DsSkeletonComponent,
  DsCardComponent, 
  DsTableComponent, 
  DsCellDirective,
  DsColumn, 
  DsRowAction,
  DsIconComponent,
  DsSelectComponent, 
  DsSelectOption, 
  DsToastService,
  DsDialogService
} from '../../design-system';

import { WriteActionDirective } from '../../directives/write-action.directive';
@Component({
    selector: 'app-annonces',
    standalone: true,
    templateUrl: './annonces.component.html',
    styleUrls: ['./annonces.component.scss'],
    animations: [listStaggerAnimation, itemAnimation],
    imports: [WriteActionDirective, 
      CommonModule,
      FormsModule, DecimalPipe,
      PageHeaderComponent, FilterBarComponent,
      DsButtonComponent, DsBadgeComponent, DsEmptyStateComponent, DsSkeletonComponent,
      DsCardComponent, DsTableComponent, DsCellDirective, DsIconComponent, DsSelectComponent,
      AnnonceAiBadgesComponent,
    ]
})
export class AnnoncesComponent implements OnInit {
  private annonceApiService = inject(AnnonceApiService);
  private router = inject(Router);
  private toastService = inject(DsToastService);
  private dsDialogService = inject(DsDialogService);
  private breakpointObserver = inject(BreakpointObserver);

  annonces: AnnonceResponse[] = [];
  page: Page<AnnonceResponse> | null = null;
  loading = false;
  error: string | null = null;

  viewMode: 'cards' | 'list' = 'cards';
  selectedStatus: AnnonceStatus | '' = '';
  searchQuery = '';
  currentPage = 0;
  pageSize = 10;
  filterPanelExpanded = false;
  isMobile = false;
  
  selectedCity = '';
  selectedType = '';
  selectedCategory = '';
  roomsMin: number | null = null;
  minPrice: number | null = null;
  maxPrice: number | null = null;
  appliedFilters: any[] = [];

  readonly statusFilters: DsFilterOption[] = [
    { value: 'DRAFT', label: 'Brouillons' },
    { value: 'PUBLISHED', label: 'En ligne' },
    { value: 'SUSPENDED', label: 'Suspendues' },
    { value: 'ARCHIVED', label: 'Archivées' }
  ];

  readonly cityOptions: DsSelectOption[] = [
    { value: '', label: 'Toutes les villes' },
    { value: 'Tanger', label: 'Tanger' },
    { value: 'Tétouan', label: 'Tétouan' },
    { value: 'Casablanca', label: 'Casablanca' },
    { value: 'Rabat', label: 'Rabat' },
    { value: 'Marrakech', label: 'Marrakech' },
    { value: 'Fès', label: 'Fès' },
    { value: 'Agadir', label: 'Agadir' }
  ];

  readonly typeOptions: DsSelectOption[] = [{ value: '', label: 'Tous les types' }, ...TYPE_OPTIONS];

  readonly categoryOptions: DsSelectOption[] = [{ value: '', label: 'Toutes les catégories' }, ...CATEGORY_OPTIONS];

  dsTableColumns: DsColumn<any>[] = [
    { key: 'id', header: 'ID', width: '80px' },
    { key: 'title', header: 'Titre' },
    { key: 'city', header: 'Ville' },
    { key: 'price', header: 'Prix', cell: (a) => formatAnnoncePrice(a) },
    { key: 'status', header: 'Statut', cell: (a) => annonceStatusLabel(a.status) },
    { key: 'ai', header: 'Alertes IA' }
  ];

  dsTableRowActions: DsRowAction<any>[] = [
    { icon: 'eye', label: 'Voir', action: 'view', ariaLabel: 'Voir l\'annonce' },
    { icon: 'edit', label: 'Modifier', action: 'edit', ariaLabel: 'Modifier l\'annonce' }
  ];

  get annoncesAsTableRows(): any[] { return this.annonces; }

  ngOnInit(): void {
    this.loadAnnonces();
    this.breakpointObserver.observe([Breakpoints.Handset])
      .subscribe(result => { this.isMobile = result.matches; });
  }

  loadAnnonces(): void {
    this.loading = true;
    this.annonceApiService.list({
      page: this.currentPage,
      size: this.pageSize,
      q: this.searchQuery || undefined,
      status: this.selectedStatus || undefined,
      city: this.selectedCity || undefined,
      type: this.selectedType || undefined,
      category: this.selectedCategory || undefined,
      roomsMin: this.roomsMin && this.roomsMin > 0 ? this.roomsMin : undefined,
      priceMin: this.minPrice != null && `${this.minPrice}` !== '' ? Number(this.minPrice) : undefined,
      priceMax: this.maxPrice != null && `${this.maxPrice}` !== '' ? Number(this.maxPrice) : undefined
    }).subscribe({
      next: (response) => {
        this.page = response;
        this.annonces = response.content;
        this.loading = false;
      },
      error: () => {
        this.error = 'Erreur lors du chargement des annonces';
        this.loading = false;
        this.toastService.error(this.error!);
      }
    });
  }

  onStatusChange(status: any): void {
    this.selectedStatus = status;
    this.loadAnnonces();
  }

  onSearchChange(query: string): void {
    this.searchQuery = query;
    this.loadAnnonces();
  }

  applyFilters(): void {
    this.currentPage = 0;
    this.loadAnnonces();
  }

  toggleFilters(): void {
    if (this.isMobile) {
      this.openMobileFilters();
    } else {
      this.filterPanelExpanded = !this.filterPanelExpanded;
    }
  }

  openMobileFilters(): void {
    const dialogRef = this.dsDialogService.open<any>(MobileFilterSheetComponent, {
      panelClass: 'ds-dialog-panel--bottom-sheet',
      data: {
        filters: {
          city: this.selectedCity,
          type: this.selectedType,
          minPrice: this.minPrice,
          maxPrice: this.maxPrice
        },
        config: [
          { key: 'city', label: 'Ville', type: 'select', options: this.cityOptions },
          { key: 'type', label: 'Type', type: 'select', options: this.typeOptions },
          { key: 'minPrice', label: 'Prix min', type: 'text', placeholder: '0' },
          { key: 'maxPrice', label: 'Prix max', type: 'text', placeholder: 'Sans limite' }
        ] as FilterConfig[]
      }
    });

    dialogRef.closed.subscribe(result => {
      if (result?.action === 'apply') {
        this.selectedCity = result.filters.city;
        this.selectedType = result.filters.type;
        this.minPrice = result.filters.minPrice;
        this.maxPrice = result.filters.maxPrice;
        this.applyFilters();
      } else if (result?.action === 'reset') {
        this.resetFilters();
      }
    });
  }

  resetFilters(): void {
    this.selectedCity = '';
    this.selectedType = '';
    this.selectedCategory = '';
    this.roomsMin = null;
    this.minPrice = null;
    this.maxPrice = null;
    this.applyFilters();
  }

  removeFilter(_filter: any): void { /* ... */ }

  createAnnonce(): void { this.router.navigate(['/pro/annonces/new']); }

  /** Import depuis Excel ou CSV (vague 3) : la liste est relue si des annonces ont été créées. */
  openImport(): void {
    const ref = this.dsDialogService.open<ListingImportResult | null>(ListingImportDialogComponent, {
      width: '760px'
    });
    ref.closed.subscribe(result => {
      if (result && result.listingsCreated > 0) {
        this.currentPage = 0;
        this.loadAnnonces();
      }
    });
  }
  goToAnnonce(id: number): void { this.router.navigate(['/pro/annonces', id]); }

  onDsTableRowClick(row: any): void { this.goToAnnonce(row.id); }
  onDsTableRowAction(event: { action: string; row: any }): void {
    if (event.action === 'view') this.goToAnnonce(event.row.id);
    if (event.action === 'edit') this.router.navigate(['/pro/annonces', event.row.id, 'edit']);
  }

  getAnnonceBadgeStatus(status: string): DsBadgeStatus {
    switch (status) {
      case 'PUBLISHED':
      case 'ACTIVE': return 'active';
      case 'DRAFT': return 'draft';
      case 'SUSPENDED':
      case 'PAUSED': return 'paused';
      case 'ARCHIVED': return 'archived';
      default: return 'neutral';
    }
  }

  countByStatus(...statuses: string[]): number {
    return this.annonces.filter(a => statuses.includes(a.status)).length;
  }

  statusLabel(status: string): string { return annonceStatusLabel(status); }
  formatPrice(a: AnnonceResponse): string { return formatAnnoncePrice(a); }

  trackByAnnonceId(index: number, a: AnnonceResponse): number { return a.id; }
  previousPage(): void { if (this.currentPage > 0) { this.currentPage--; this.loadAnnonces(); } }
  nextPage(): void { if (this.page && !this.page.last) { this.currentPage++; this.loadAnnonces(); } }
}
