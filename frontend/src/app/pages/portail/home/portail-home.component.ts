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
      TranslatePipe
    ]
})
export class PortailHomeComponent implements OnInit, AfterViewInit {
  cities: City[] = [];
  recentListings: Listing[] = [];
  heroTab: 'vente' | 'location' = 'vente';
  heroVille = '';
  heroBudget = '';

  private readonly i18n = inject(PortalI18nService);

  readonly villeOptions: DsSelectOption[] = [
    { value: '', label: this.i18n.t('Toutes les villes') },
    ...['Casablanca', 'Rabat', 'Tanger', 'Marrakech', 'Fès', 'Agadir'].map(c => ({ value: c, label: this.i18n.t(c) })),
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
    this.cities = this.portailService.CITIES;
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
    const obs = new IntersectionObserver(entries => {
      entries.forEach(e => { if (e.isIntersecting) { e.target.classList.add('visible'); obs.unobserve(e.target); } });
    }, { threshold: 0.1 });
    els.forEach(el => obs.observe(el));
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

  navigateToDetail(listing: Listing): void {
    this.router.navigate(['/annonces', listing.id]);
  }

  formatPrice(p: number, tx: 'vente' | 'location'): string { return this.portailService.formatPrice(p, tx); }
}
