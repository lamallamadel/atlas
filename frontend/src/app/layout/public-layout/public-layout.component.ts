import { Component, OnInit, OnDestroy, HostListener, ViewEncapsulation, inject } from '@angular/core';
import { PortalI18nService } from '../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../i18n/t.pipe';
import { isVitrineArabicPage } from '../../i18n/vitrine-messages.ar';
import { Router, NavigationEnd, RouterLink, RouterOutlet } from '@angular/router';
import { Subscription } from 'rxjs';
import { filter } from 'rxjs/operators';
import { TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../../pages/vitrine/shared/vitrine-trial';
import { PublicFooterComponent } from './public-footer.component';

@Component({
    selector: 'app-public-layout',
    templateUrl: './public-layout.component.html',
    styleUrls: ['./public-layout.component.scss'],
    encapsulation: ViewEncapsulation.None,
    imports: [RouterLink, RouterOutlet, TranslatePipe, PublicFooterComponent]
})
export class PublicLayoutComponent implements OnInit, OnDestroy {

  isDark = false;
  mobileMenuOpen = false;
  scrolled = false;
  currentRoute = '';

  private routerSub!: Subscription;
  readonly i18n = inject(PortalI18nService);
  /** Vitrine : bouton « Essai gratuit » seulement quand l'essai libre-service est ouvert (au lancement). */
  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;

  constructor(private router: Router) {}

  /**
   * Lien « Passer au contenu » : focus sur le contenu principal sans changer d'URL (avec
   * <base href="/">, un simple href="#…" renverrait vers la racine du site).
   */
  skipToContent(event: Event, id: string): void {
    event.preventDefault();
    const target = document.getElementById(id);
    target?.focus();
    target?.scrollIntoView({ block: 'start' });
  }

  ngOnInit(): void {
    // Detect system preference
    const saved = localStorage.getItem('atlasia-theme');
    if (saved) {
      this.isDark = saved === 'dark';
    } else {
      this.isDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    }
    this.applyTheme();

    // Track current route for active nav
    this.currentRoute = this.router.url;
    this.i18n.setActive(this.isTranslatedPage());
    this.routerSub = this.router.events.pipe(
      filter(e => e instanceof NavigationEnd)
    ).subscribe((e: any) => {
      this.currentRoute = e.urlAfterRedirects;
      this.mobileMenuOpen = false;
      this.i18n.setActive(this.isTranslatedPage());
    });
  }

  ngOnDestroy(): void {
    this.routerSub?.unsubscribe();
    this.i18n.setActive(false);
  }

  /** Pages du portail public : pas l’espace propriétaire, l’espace client ni la vitrine. */
  isPortalPage(): boolean {
    return !/^\/(biz|proprietaire|p\/|espace-client)/.test(this.currentRoute);
  }

  /**
   * Pages traduites en arabe : le portail et toute la vitrine sauf les pages légales (voir
   * {@link isVitrineArabicPage}). Le bouton de langue n'apparaît que sur ces pages.
   */
  isTranslatedPage(): boolean {
    return this.isPortalPage() || isVitrineArabicPage(this.currentRoute);
  }

  /** Page légale de la vitrine, restée en français, alors que l'arabe est choisi : une note le dit. */
  frenchOnlyVitrinePage(): boolean {
    return this.isVitrine() && this.i18n.lang() === 'ar' && !isVitrineArabicPage(this.currentRoute);
  }

  toggleLang(): void {
    this.i18n.setLang(this.i18n.lang() === 'ar' ? 'fr' : 'ar');
  }

  @HostListener('window:scroll', [])
  onScroll(): void {
    this.scrolled = window.scrollY > 30;
  }

  toggleTheme(): void {
    this.isDark = !this.isDark;
    localStorage.setItem('atlasia-theme', this.isDark ? 'dark' : 'light');
    this.applyTheme();
  }

  toggleMobileMenu(): void {
    this.mobileMenuOpen = !this.mobileMenuOpen;
  }

  closeMobileMenu(): void {
    this.mobileMenuOpen = false;
  }

  private applyTheme(): void {
    document.documentElement.setAttribute('data-theme', this.isDark ? 'dark' : 'light');
  }

  isPortail(): boolean {
    return !this.currentRoute.startsWith('/biz');
  }

  isVitrine(): boolean {
    return this.currentRoute.startsWith('/biz');
  }

  isActive(prefix: string): boolean {
    return this.currentRoute.startsWith(prefix);
  }

  navigateToBiz(): void {
    this.router.navigate(['/biz']);
  }
}
