import { Component, OnInit, inject } from '@angular/core';
import { FEATURE_OPTIONS } from '../../../utils/annonce-referentials';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { PortailService, Listing, FilterState, PortalFacets, AlertCriteria, alertCriteriaFrom } from '../../../services/portail.service';
import { PortalAlertPanelComponent } from '../alertes/portal-alert-panel.component';
import { PortalAssistantComponent } from '../assistant/portal-assistant.component';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import { 
  DsButtonComponent, 
  DsIconComponent, 
  DsSelectComponent, 
  DsSelectOption,
  DsBadgeComponent
} from '../../../design-system';

@Component({
    selector: 'app-recherche',
    standalone: true,
    templateUrl: './recherche.component.html',
    styleUrls: ['./recherche.component.scss'],
    imports: [
      CommonModule,
      FormsModule,
      RouterLink,
      DsButtonComponent,
      DsIconComponent,
      DsSelectComponent,
      DsBadgeComponent,
      PortalAlertPanelComponent,
      PortalAssistantComponent,
      TranslatePipe
    ]
})
export class RechercheComponent implements OnInit {

  displayedListings: Listing[] = [];
  totalCount = 0;
  totalPages = 0;

  filters: FilterState = {
    tx: '', ville: '', prixMin: null, prixMax: null,
    surfMin: null, surfMax: null, pieces: 0, sort: 'recent', page: 1,
    categorie: '', quartier: ''
  };

  private readonly i18n = inject(PortalI18nService);

  /** Options tirées des annonces publiées (facettes du serveur), jamais d'une liste figée. */
  villeOptions: DsSelectOption[] = [{ value: '', label: this.i18n.t('Toutes les villes') }];
  categorieOptions: DsSelectOption[] = [{ value: '', label: this.i18n.t('Tous les types') }];
  quartierOptions: DsSelectOption[] = [{ value: '', label: this.i18n.t('Tous les quartiers') }];

  readonly sortOptions: DsSelectOption[] = [
    { value: 'recent', label: this.i18n.t('Plus récents') },
    { value: 'prix-asc', label: this.i18n.t('Prix croissant') },
    { value: 'prix-desc', label: this.i18n.t('Prix décroissant') },
    { value: 'surface-desc', label: this.i18n.t('Surface décroissante') }
  ];

  /** Panneau « Alerte WhatsApp » : suit la recherche affichée. */
  alertOpen = false;
  alertCriteria(): AlertCriteria | null { return alertCriteriaFrom(this.filters); }

  leadModalOpen = false;
  selectedListing: Listing | null = null;

  constructor(
    public portailService: PortailService,
    private route: ActivatedRoute,
    private router: Router
  ) {}

  ngOnInit(): void {
    this.route.queryParams.subscribe(params => {
      if (params['tx'])     this.filters.tx    = params['tx'];
      if (params['ville'])  this.filters.ville  = params['ville'];
      if (params['prixMax']) this.filters.prixMax = +params['prixMax'];
      if (params['pieces']) this.filters.pieces = +params['pieces'] || 0;
      if (params['categorie']) this.filters.categorie = params['categorie'];
      if (params['quartier']) this.filters.quartier = params['quartier'];
      this.loadFacets();
      this.applyFilters();
    });
  }

  villeChoisie(): boolean { return !!this.filters.ville; }

  /** Villes et types de bien publiés ; quartiers de la ville choisie. */
  loadFacets(): void {
    this.portailService.getFacets(this.filters.ville || undefined).subscribe((f: PortalFacets) => {
      this.villeOptions = [{ value: '', label: this.i18n.t('Toutes les villes') }, ...f.cities.map(c => ({ value: c, label: this.i18n.t(c) }))];
      this.categorieOptions = [{ value: '', label: this.i18n.t('Tous les types') }, ...f.categories.map(c => ({ value: c, label: this.i18n.t(c) }))];
      this.quartierOptions = [{ value: '', label: this.i18n.t('Tous les quartiers') }, ...f.districts.map(d => ({ value: d, label: d }))];
      if (this.filters.categorie && !f.categories.includes(this.filters.categorie)) this.filters.categorie = '';
    });
  }

  onVilleChange(): void {
    this.filters.quartier = '';
    this.filters.page = 1;
    this.loadFacets();
    this.applyFilters();
  }

  onQuartierChange(): void { this.filters.page = 1; this.applyFilters(); }
  onCategorieChange(): void { this.filters.page = 1; this.applyFilters(); }

  applyFilters(): void {
    this.portailService.searchAnnonces(this.filters).subscribe(res => {
      this.displayedListings = res.content;
      this.totalCount = res.totalElements;
      this.totalPages = Math.ceil(this.totalCount / this.portailService.PAGE_SIZE);
      if (this.totalPages === 0) this.totalPages = 1;
    });
  }

  setTxFilter(tx: string): void { this.filters.tx = tx; this.filters.page = 1; this.applyFilters(); }
  readonly featureOptions = FEATURE_OPTIONS;
  hasFeature(code: string): boolean { return !!this.filters.equipements?.includes(code); }
  toggleFeature(code: string): void {
    const cur = this.filters.equipements ?? [];
    this.filters.equipements = cur.includes(code) ? cur.filter((c) => c !== code) : [...cur, code];
    this.filters.page = 1;
    this.applyFilters();
  }
  setPiecesFilter(n: number): void { this.filters.pieces = n; this.filters.page = 1; this.applyFilters(); }
  
  onSortChange(sort: any): void {
    this.filters.sort = sort;
    this.filters.page = 1;
    this.applyFilters();
  }

  resetFilters(): void {
    this.filters = { tx: '', ville: '', prixMin: null, prixMax: null, surfMin: null, surfMax: null, pieces: 0, sort: 'recent', page: 1, categorie: '', quartier: '', equipements: [] };
    this.loadFacets();
    this.applyFilters();
  }

  goToPage(p: number): void {
    if (p < 1 || p > this.totalPages) return;
    this.filters.page = p;
    this.applyFilters();
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  getPageNumbers(): number[] {
    return Array.from({ length: this.totalPages }, (_, i) => i + 1);
  }

  formatPrice(p: number, tx: 'vente' | 'location'): string { return this.portailService.formatPrice(p, tx); }
}
