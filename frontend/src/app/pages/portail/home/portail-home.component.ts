import { Component, OnInit, AfterViewInit, inject } from '@angular/core';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { Router, RouterLink } from '@angular/router';
import { PortailService, City, Listing } from '../../../services/portail.service';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import { 
  DsButtonComponent, 
  DsIconComponent, 
  DsSelectComponent, 
  DsSelectOption
} from '../../../design-system';
import { PortalAssistantComponent } from '../assistant/portal-assistant.component';

/** En dessous, un nombre se tait plutôt que d'afficher un chiffre qui ne rassure pas. */
export const MIN_LISTINGS_SHOWN = 50;
export const MIN_AGENCIES_SHOWN = 10;

@Component({
    selector: 'app-portail-home',
    standalone: true,
    templateUrl: './portail-home.component.html',
    styleUrls: ['./portail-home.component.scss'],
    imports: [
      CommonModule,
      FormsModule, 
      RouterLink,
      DsButtonComponent,
      DsIconComponent,
      DsSelectComponent,
      TranslatePipe,
      PortalAssistantComponent
    ]
})
export class PortailHomeComponent implements OnInit, AfterViewInit {
  /** Villes qui ont des annonces ; null tant que l'API n'a pas répondu. */
  cities: City[] | null = null;
  readonly placeholders = [1, 2, 3, 4, 5, 6];
  /** Annonces publiées (null tant que l'API n'a pas répondu, ou si elle échoue). */
  listingCount: number | null = null;
  agencyCount: number | null = null;
  recentListings: Listing[] = [];
  heroTab: 'vente' | 'location' = 'vente';
  heroVille = '';
  heroBudget = '';

  private readonly i18n = inject(PortalI18nService);

  villeOptions: DsSelectOption[] = [
    { value: '', label: this.i18n.t('Toutes les villes') },
    // Complété par les villes qui ont réellement des annonces (voir ngOnInit).
  ];

  readonly budgetOptions: DsSelectOption[] = [
    { value: '', label: this.i18n.t('Pas de limite') },
    ...[500000, 1000000, 2000000, 3000000, 5000000].map(n => ({
      value: String(n),
      label: this.i18n.t('{n} MAD', { n: this.i18n.num(n) }),
    })),
  ];

  constructor(public portailService: PortailService, private router: Router) {}

  ngOnInit(): void {
    this.portailService.getFacets().subscribe({
      next: f => {
        this.villeOptions = [
          this.villeOptions[0],
          ...f.cities.map(c => ({ value: c, label: this.i18n.t(c) })),
        ];
      },
      error: () => { /* la recherche reste possible dans toutes les villes */ },
    });
    this.portailService.getOverview().subscribe({
      next: o => {
        this.listingCount = o.listings;
        this.agencyCount = o.verifiedAgencies;
        this.cities = o.cities.map(c => ({
          name: c.name,
          count: c.count,
          icon: PortailService.CITY_ICONS[c.name] ?? '🏠',
        }));
        // La section des villes vient d'apparaître : elle doit être observée elle aussi.
        setTimeout(() => this.initReveals(), 0);
      },
      // Sans chiffres réels, l'accueil n'en affiche aucun.
      error: () => { this.cities = []; },
    });
    this.portailService.searchAnnonces({
      tx: '', ville: '', prixMin: null, prixMax: null,
      surfMin: null, surfMax: null, pieces: 0, sort: 'recent', page: 1
    }).subscribe(res => {
      this.recentListings = res.content.slice(0, 8);
    });
  }

  ngAfterViewInit(): void {
    // Animate elements on scroll
    setTimeout(() => this.initReveals(), 100);
  }

  private initReveals(): void {
    const els = document.querySelectorAll('.at-reveal');
    if (typeof IntersectionObserver === 'undefined') {
      // Navigateur sans observateur : tout s'affiche, rien ne reste caché.
      els.forEach(el => el.classList.add('visible'));
      return;
    }
    const obs = new IntersectionObserver(entries => {
      entries.forEach(e => { if (e.isIntersecting) { e.target.classList.add('visible'); obs.unobserve(e.target); } });
    }, { threshold: 0.1 });
    els.forEach(el => { if (!el.classList.contains('visible')) obs.observe(el); });
  }

  /** Phrase d'accroche : le nombre d'annonces seulement s'il est réel et parlant. */
  get heroSubtitle(): { key: string; n?: string } {
    return this.listingCount !== null && this.listingCount >= MIN_LISTINGS_SHOWN
      ? { key: '{n} annonces en ligne. Agences et particuliers. Vente et location au Maroc.', n: this.i18n.num(this.listingCount) }
      : { key: 'Agences et particuliers. Vente et location au Maroc.' };
  }

  get prosPitch(): { key: string; n?: string } {
    return this.agencyCount !== null && this.agencyCount >= MIN_AGENCIES_SHOWN
      ? { key: 'Rejoignez les {n} agences vérifiées qui diffusent et gèrent leurs annonces sur Atlas Immobilier.', n: this.i18n.num(this.agencyCount) }
      : { key: 'Diffusez et gérez vos annonces immobilières sur Atlas Immobilier.' };
  }

  setHeroTab(tab: 'vente' | 'location'): void { this.heroTab = tab; }

  submitSearch(): void {
    const q: any = { tx: this.heroTab };
    if (this.heroVille)  q['ville'] = this.heroVille;
    if (this.heroBudget) q['prixMax'] = this.heroBudget;
    this.router.navigate(['/recherche'], { queryParams: q });
  }

  navigateToSearch(ville?: string): void {
    const q: any = {};
    if (ville) q['ville'] = ville;
    this.router.navigate(['/recherche'], { queryParams: q });
  }

  formatPrice(p: number, tx: 'vente' | 'location'): string { return this.portailService.formatPrice(p, tx); }
}
