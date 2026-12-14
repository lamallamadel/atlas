import { MediaEmbedComponent } from '../../components/media-embed/media-embed.component';
import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { DsToastService } from '../../design-system/index';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { ActivatedRoute, Router } from '@angular/router';
import { AnnonceApiService, AnnonceResponse, AnnonceStatus } from '../../services/annonce-api.service';
import { RecentNavigationService } from '../../services/recent-navigation.service';
import { DateFormatPipe } from '../../pipes/date-format.pipe';
import { conditionSentences, isRentType, categoryLabel, conditionLabel, featureLabel, typeLabel } from '../../utils/annonce-referentials';
import { ListingMapComponent } from '../../components/listing-map/listing-map.component';
import { PriceFormatPipe } from '../../pipes/price-format.pipe';
import { AnnonceAiBadgesComponent } from '../../components/annonce-ai-badges.component';
import { AnnonceVisionPanelComponent } from '../../components/annonce-vision-panel.component';
import { AnnonceBuyerMatchesComponent } from '../../components/annonce-buyer-matches.component';
import { AnnoncePublicationPanelComponent } from '../../components/annonce-publication-panel.component';
import { AnnonceReportsPanelComponent } from '../../components/annonce-reports-panel.component';
import {
  DsButtonComponent,
  DsBadgeComponent,
  DsCardComponent,
  DsSkeletonComponent,
  DsEmptyStateComponent,
} from '../../design-system/index';

@Component({
  selector: 'app-annonce-detail',
  templateUrl: './annonce-detail.component.html',
  styleUrls: ['./annonce-detail.component.css'],
  imports: [
    MediaEmbedComponent,
    DateFormatPipe,
    PriceFormatPipe,
    DsButtonComponent,
    DsBadgeComponent,
    DsCardComponent,
    DsSkeletonComponent,
    DsEmptyStateComponent,
    AnnonceAiBadgesComponent,
    AnnonceVisionPanelComponent,
    AnnonceBuyerMatchesComponent,
    AnnoncePublicationPanelComponent,
    AnnonceReportsPanelComponent,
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
    return a ? [a.address, a.district, a.city].filter(Boolean).join(', ') || 'Position du bien' : '';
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

  annonce: AnnonceResponse | null = null;
  loading = false;
  error: string | null = null;

  AnnonceStatus = AnnonceStatus;

  /** Fiche imprimable en cours de préparation. */
  printing = false;
  private printFrame: HTMLIFrameElement | null = null;
  private readonly toast = inject(DsToastService);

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

    this.loading = true;
    this.error = null;

    this.annonceApiService.getById(annonceId).subscribe({
      next: (response) => {
        this.annonce = response;
        this.loading = false;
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
