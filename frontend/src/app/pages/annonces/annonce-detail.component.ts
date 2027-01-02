import { MediaEmbedComponent } from '../../components/media-embed/media-embed.component';
import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { DsToastService } from '../../design-system/index';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AnnonceApiService, AnnonceResponse, AnnonceStatus } from '../../services/annonce-api.service';
import { RecentNavigationService } from '../../services/recent-navigation.service';
import { AsyncPipe } from '@angular/common';
import { DateFormatPipe } from '../../pipes/date-format.pipe';
import { MemberNamePipe } from '../../pipes/member-name.pipe';
import { conditionSentences, isRentType, categoryLabel, conditionLabel, featureLabel, typeLabel } from '../../utils/annonce-referentials';
import { ListingMapComponent } from '../../components/listing-map/listing-map.component';
import { EntrustedPropertyComponent } from '../../components/deals/entrusted-property.component';
import { ListingActivityComponent } from '../../components/listing-activity.component';
import { ListingThumbComponent } from '../../components/listing-thumb.component';
import { ListingTrustComponent } from '../../components/listing-trust.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AnnonceVisionPanelComponent } from '../../components/annonce-vision-panel.component';
import { AnnonceBuyerMatchesComponent } from '../../components/annonce-buyer-matches.component';
import { AnnoncePublicationPanelComponent } from '../../components/annonce-publication-panel.component';
import { AnnonceReportsPanelComponent } from '../../components/annonce-reports-panel.component';
import { ListingCopyComponent } from '../../components/listing-copy.component';
import { AnnonceListingAlertsPanelComponent } from '../../components/annonce-listing-alerts-panel.component';
import { ListingAlertApiService, SYNDICATION_FEATURE } from '../../services/listing-alert-api.service';
import { AnnonceValuationPanelComponent } from '../../components/annonce-valuation-panel.component';
import { ValuationApiService, VALUATION_FEATURE } from '../../services/valuation-api.service';
import { FeatureService } from '../../services/feature.service';
import {
  DsButtonComponent,
  DsBadgeComponent,
  DsCardComponent,
  DsSkeletonComponent,
  DsEmptyStateComponent,
  DsTabsComponent,
  DsIconComponent,
  DsTab,
  DsBadgeStatus,
  EntityDetailLayoutComponent,
} from '../../design-system/index';

@Component({
  selector: 'app-annonce-detail',
  templateUrl: './annonce-detail.component.html',
  styleUrls: ['./annonce-detail.component.css'],
  imports: [
    AsyncPipe,
    MediaEmbedComponent,
    DateFormatPipe,
    MemberNamePipe,
    RouterLink,
    DsTabsComponent,
    DsIconComponent,
    EntityDetailLayoutComponent,
    WriteActionDirective,
    EntrustedPropertyComponent,
    ListingActivityComponent,
    ListingThumbComponent,
    ListingTrustComponent,
    DsButtonComponent,
    DsBadgeComponent,
    DsCardComponent,
    DsSkeletonComponent,
    DsEmptyStateComponent,
    AnnonceVisionPanelComponent,
    AnnonceBuyerMatchesComponent,
    AnnoncePublicationPanelComponent,
    AnnonceReportsPanelComponent,
    ListingCopyComponent, AnnonceListingAlertsPanelComponent,
    AnnonceValuationPanelComponent,
    ListingMapComponent,
  ],
})
export class AnnonceDetailComponent implements OnInit, OnDestroy {
  readonly statusLabel = annonceStatusLabel;
  readonly categoryLabel = categoryLabel;
  readonly typeLabel = typeLabel;
  readonly featureLabel = featureLabel;
  readonly conditionLabel = conditionLabel;

  get hasPoint(): boolean {
    const a = this.annonce;
    return !!a && typeof a.latitude === 'number' && typeof a.longitude === 'number';
  }

  get mapLabel(): string {
    const a = this.annonce;
    if (!a) return '';
    const address = a.address ?? '';
    // Le quartier et la ville sont souvent déjà dans l'adresse.
    const rest = [a.district, a.city].filter((x): x is string => !!x && !address.toLowerCase().includes(x.toLowerCase()));
    return [address, ...rest].filter(Boolean).join(', ') || 'Position du bien';
  }

  /** Conditions de location renseignées (vide pour une vente). */
  get conditions(): string[] {
    const a = this.annonce;
    return a && isRentType(a.type) ? conditionSentences(a.rulesJson) : [];
  }

  /** Caractéristiques renseignées uniquement (rien n'est affiché pour une valeur absente). */
  get facts(): { label: string; value: string }[] {
    const a = this.annonce;
    if (!a) return [];
    const out: { label: string; value: string }[] = [];
    const add = (label: string, v: unknown, suffix = '') => {
      if (v !== null && v !== undefined && v !== '') out.push({ label, value: `${v}${suffix}` });
    };
    add('Type', typeLabel(a.type));
    add('Surface', a.surface, ' m²');
    add('Terrain', a.landSurface, ' m²');
    add('Pièces', a.rooms);
    add('Chambres', a.bedrooms);
    add('Salles de bain', a.bathrooms);
    if (a.floor !== null && a.floor !== undefined) {
      add('Étage', a.floor === 0 ? 'Rez-de-chaussée' : a.floor, a.totalFloors ? ` sur ${a.totalFloors}` : '');
    }
    add('Construit en', a.yearBuilt);
    if (a.furnished !== null && a.furnished !== undefined) add('Ameublement', a.furnished ? 'Meublé' : 'Non meublé');
    add('État', conditionLabel(a.propertyCondition));
    return out;
  }

  /** Le nombre de signalements de visiteurs à traiter s'affiche sur « Publication ». */
  tabs: DsTab[] = [
    { value: 'acheteurs', label: 'Acheteurs' },
    { value: 'bien', label: 'Le bien' },
    { value: 'photos', label: 'Photos et description' },
    { value: 'publication', label: 'Publication' },
  ];
  tab = '';

  /** L'onglet reste dans l'adresse : un lien ou un retour y ramène. */
  selectTab(tab: string): void {
    this.tab = tab;
    this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: tab }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /**
   * Onglet « Alertes » (SF-33, lot 3), montré quand le module de l'agent de diffusion est ouvert à
   * l'agence et que le serveur répond : son chiffre est le nombre d'alertes à traiter. Un lien qui
   * demande cet onglet l'ouvre dès qu'il existe.
   */
  loadAlerts(annonceId: number): void {
    if (!this.features.isEnabled(SYNDICATION_FEATURE)) return;
    this.listingAlerts.list({ annonceId, status: 'OPEN' }).subscribe({
      next: view => {
        if (this.annonce?.id !== annonceId) return;
        const entry: DsTab = { value: 'alertes', label: 'Alertes', badge: view.alerts.length || undefined };
        const known = this.tabs.some(t => t.value === 'alertes');
        this.tabs = known ? this.tabs.map(t => (t.value === 'alertes' ? entry : t)) : [...this.tabs, entry, { value: 'textes', label: 'Textes' }];
        if (!known && this.route.snapshot.queryParamMap?.get('onglet') === 'alertes') this.tab = 'alertes';
      },
      error: () => undefined,
    });
  }

  /**
   * Onglet « Estimation » (SF-33, lot 4), montré quand le module « Estimation du bien » est ouvert à
   * l'agence et que le serveur répond. Il se place avant « Alertes », quel que soit l'ordre des
   * réponses.
   */
  loadValuation(annonceId: number): void {
    if (!this.features.isEnabled(VALUATION_FEATURE)) return;
    this.valuations.page(annonceId).subscribe({
      next: () => {
        if (this.annonce?.id !== annonceId || this.tabs.some(t => t.value === 'estimation')) return;
        const entry: DsTab = { value: 'estimation', label: 'Estimation' };
        const at = this.tabs.findIndex(t => t.value === 'alertes');
        this.tabs = at < 0 ? [...this.tabs, entry] : [...this.tabs.slice(0, at), entry, ...this.tabs.slice(at)];
        if (this.route.snapshot.queryParamMap?.get('onglet') === 'estimation') this.tab = 'estimation';
      },
      error: () => undefined,
    });
  }

  /** En ligne : ses acheteurs d'abord. Hors ligne : ce qui manque pour la publier. */
  private openTab(a: AnnonceResponse, sameListing: boolean): void {
    const asked = this.route.snapshot.queryParamMap?.get('onglet');
    if (asked && this.tabs.some(t => t.value === asked)) this.tab = asked;
    else if (!sameListing || !this.tab) this.tab = a.status === AnnonceStatus.PUBLISHED ? 'acheteurs' : 'publication';
  }

  get price(): string {
    return formatAnnoncePrice(this.annonce) || 'Prix à remplir';
  }

  get badge(): DsBadgeStatus {
    const s = this.annonce?.status;
    return s === AnnonceStatus.PUBLISHED ? 'active' : s === AnnonceStatus.SUSPENDED ? 'paused' : s === AnnonceStatus.ARCHIVED ? 'archived' : 'draft';
  }

  /** L'essentiel du bien à côté des acheteurs. */
  get summary(): { label: string; value: string }[] {
    const a = this.annonce!;
    const size = [a.surface ? `${a.surface} m²` : '', a.rooms ? `${a.rooms} pièces` : '', a.bedrooms ? `${a.bedrooms} chambres` : ''].filter(Boolean).join(', ');
    return [
      { label: 'Quartier', value: [a.district, a.city].filter(Boolean).join(', ') },
      { label: 'Surface', value: size },
      { label: 'Équipements', value: (a.features ?? []).map(f => featureLabel(f)).join(', ') },
      { label: 'Référence', value: `n° ${a.id}` },
    ].filter(x => x.value);
  }

  /** Photo importée, quand l'annonce n'a pas de lien de photo. */
  photo: string | null = null;
  annonce: AnnonceResponse | null = null;
  loading = false;
  error: string | null = null;

  AnnonceStatus = AnnonceStatus;

  /** Fiche imprimable en cours de préparation. */
  printing = false;
  private printFrame: HTMLIFrameElement | null = null;
  private readonly toast = inject(DsToastService);
  private readonly listingAlerts = inject(ListingAlertApiService);
  private readonly features = inject(FeatureService);
  private readonly valuations = inject(ValuationApiService);

  constructor(
    private annonceApiService: AnnonceApiService,
    private route: ActivatedRoute,
    private router: Router,
    private recentNavigationService: RecentNavigationService,
  ) {}

  ngOnInit(): void {
    // paramMap (et non snapshot) : le lien « Voir l'annonce #… » du doublon
    // réutilise ce composant, il faut recharger quand l'id change.
    this.route.paramMap.subscribe(() => this.loadAnnonce());
  }

  loadAnnonce(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) { this.error = 'ID d\'annonce invalide'; return; }
    const annonceId = parseInt(id, 10);
    if (isNaN(annonceId)) { this.error = 'ID d\'annonce invalide'; return; }

    // Même annonce relue après une action : l'écran reste en place.
    const same = this.annonce?.id === annonceId;
    this.loading = !same;
    this.error = null;

    this.annonceApiService.getById(annonceId).subscribe({
      next: (response) => {
        this.annonce = response;
        this.loading = false;
        if (!same) this.tabs = this.tabs.filter(t => t.value !== 'alertes' && t.value !== 'textes' && t.value !== 'estimation');
        this.openTab(response, same);
        this.photo = null;
        this.annonceApiService.getPublication(annonceId).subscribe({
          next: p => (this.tabs = this.tabs.map(t => (t.value === 'publication' ? { ...t, badge: p.openReports || undefined } : t))),
          error: () => undefined,
        });
        this.loadAlerts(annonceId);
        if (!same) this.loadValuation(annonceId);
        if (!response.photos?.length) {
          this.annonceApiService.work([annonceId]).subscribe({ next: w => (this.photo = w[0]?.photo ?? null), error: () => undefined });
        }
        this.recentNavigationService.addRecentItem({
          id: String(response.id),
          type: 'annonce',
          title: response.title,
          subtitle: response.city
            ? `${response.city} - ${formatAnnoncePrice(response)}`
            : undefined,
          route: `/pro/annonces/${response.id}`,
        });
      },
      error: (err) => {
        this.error = err.status === 404
          ? 'Annonce introuvable'
          : 'Échec du chargement de l\'annonce. Veuillez réessayer.';
        this.loading = false;
      },
    });
  }

  /**
   * Lot 4 : fiche annonce aux couleurs de l'agence (logo, coordonnées). Le serveur rend un document
   * autonome ; il est imprimé depuis un cadre caché (« Enregistrer en PDF » dans la fenêtre
   * d'impression).
   */
  printSheet(): void {
    if (!this.annonce || this.printing) return;
    this.printing = true;
    this.annonceApiService.printableSheet(this.annonce.id).subscribe({
      next: (html) => {
        this.removePrintFrame();
        const frame = document.createElement('iframe');
        frame.title = 'Fiche annonce à imprimer';
        frame.setAttribute('aria-hidden', 'true');
        frame.tabIndex = -1;
        frame.style.cssText = 'position:fixed;inset-inline-end:0;bottom:0;width:0;height:0;border:0;visibility:hidden';
        frame.onload = () => {
          this.printing = false;
          const win = frame.contentWindow;
          if (!win) return;
          // Photos et logo incorporés : la fiche est complète dès le chargement.
          win.focus();
          win.print();
        };
        frame.srcdoc = html;
        document.body.appendChild(frame);
        this.printFrame = frame;
      },
      error: () => {
        this.printing = false;
        this.toast.error('La fiche n’a pas pu être préparée. Réessayez.');
      },
    });
  }

  ngOnDestroy(): void {
    this.removePrintFrame();
  }

  private removePrintFrame(): void {
    this.printFrame?.remove();
    this.printFrame = null;
  }

  editAnnonce(): void {
    if (this.annonce) this.router.navigate(['/pro/annonces', this.annonce.id, 'edit']);
  }

  goBack(): void {
    this.router.navigate(['/pro/annonces']);
  }
}
