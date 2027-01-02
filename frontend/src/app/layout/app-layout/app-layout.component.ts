import { SubscriptionBannerComponent } from '../../components/subscription-banner.component';
import { UserPreferencesService } from '../../services/user-preferences.service';
import { SupportBannerComponent } from '../../components/support-banner.component';
import { Component, OnInit, OnDestroy, HostListener, computed, inject, signal } from '@angular/core';
import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition, Overlay } from '@angular/cdk/overlay';
import { AuthService } from '../../services/auth.service';
import { Account, AccountApiService } from '../../services/account-api.service';
import { AgencyThemeService } from '../../services/agency-theme.service';
import { isAccountantOnly, isManagerOrAdmin, isPlatformOnly } from '../../services/agency-role';
import { CoopApiService } from '../../services/coop-api.service';
import { FeatureService } from '../../services/feature.service';
import { StageLabelsService } from '../../services/stage-labels.service';
import { NavItem, NavigationService } from '../navigation';
import { ThemeService } from '../../services/theme.service';
import { DossierApiService } from '../../services/dossier-api.service';
import { NotificationApiService } from '../../services/notification-api.service';
import { KeyboardShortcutService } from '../../services/keyboard-shortcut.service';
import { OnboardingTourService } from '../../services/onboarding-tour.service';
import { TourDefinitionService } from '../../services/tour-definition.service';
import { Observable, Subscription, of } from 'rxjs';
import { filter, map, shareReplay, switchMap, take } from 'rxjs/operators';
import { toObservable } from '@angular/core/rxjs-interop';
import { RouterOutlet, Router, RouterLink, RouterLinkActive, NavigationEnd, ChildrenOutletContexts } from '@angular/router';
import { routeFadeSlideAnimation } from '../../animations/route-animations';
import { KeyboardShortcutsComponent } from '../../components/keyboard-shortcuts.component';
import { CommandPaletteComponent } from '../../components/command-palette.component';
import { AssistantPanelComponent } from '../../components/assistant-panel.component';
import { AssistantService } from '../../services/assistant.service';
import { DsButtonComponent, DsIconComponent } from '../../design-system';
import { initials } from '../../utils/people-view';
import { GlobalSearchBarComponent } from '../../components/global-search-bar.component';
import { ApiStatusIndicatorComponent } from '../../components/api-status-indicator.component';
import { NotificationCenterComponent } from '../../components/notification-center.component';
import { MaintainScrollDirective } from '../../directives/maintain-scroll.directive';
import { MobileBottomNavigationComponent } from '../../components/mobile-bottom-navigation.component';
import { PwaInstallPromptComponent } from '../../components/pwa-install-prompt.component';
import { AsyncPipe, CommonModule } from '@angular/common';

@Component({
    selector: 'app-layout',
    standalone: true,
    templateUrl: './app-layout.component.html',
    styleUrls: ['./app-layout.component.scss'],
    animations: [routeFadeSlideAnimation],
    imports: [
      CommonModule,
      KeyboardShortcutsComponent, 
      CommandPaletteComponent, 
      AssistantPanelComponent, 
      RouterLink, 
      RouterLinkActive, 
      DsButtonComponent, 
      DsIconComponent, 
      GlobalSearchBarComponent, 
      ApiStatusIndicatorComponent, 
      NotificationCenterComponent, 
      MaintainScrollDirective, 
      RouterOutlet, 
      MobileBottomNavigationComponent,
      PwaInstallPromptComponent,
      SubscriptionBannerComponent,
      SupportBannerComponent,
      AsyncPipe,
      CdkConnectedOverlay, 
      CdkOverlayOrigin
    ]
})
export class AppLayoutComponent implements OnInit, OnDestroy {
  /** Panneau Atlas IA ouvert : la page lui laisse sa place à droite au lieu d’être couverte. */
  readonly assistant = inject(AssistantService);
  private readonly overlay = inject(Overlay);
  private breakpointObserver = inject(BreakpointObserver);
  private authService = inject(AuthService);
  private accountApi = inject(AccountApiService);
  /** Compte affiché dans le menu utilisateur, lu à sa première ouverture. */
  readonly account = signal<Account | null>(null);
  /** Initiales de la personne connectée, pour l'avatar du menu et de la barre du haut. */
  readonly userInitials = computed(() => initials(this.account()?.name));
  /** Lien « Équipe » : manager et admin seulement (l'écran est aussi gardé par RoleGuard). */
  readonly canSeeTeam = isManagerOrAdmin(this.authService);
  /** Modérateur Atlas : aucune agence, donc ni recherche, ni notifications, ni appels d'agence. */
  readonly platformOnly = isPlatformOnly(this.authService);
  /** Comptable seul (SF-25) : ni dossiers, ni recherche ; il reçoit ses alertes comptables. */
  readonly accountantOnly = isAccountantOnly(this.authService);
  /** Ni l'un ni l'autre n'ouvre le travail de l'agence : on ne l'appelle pas. */
  readonly noAgencyWork = this.platformOnly || this.accountantOnly;
  readonly isSuperAdmin = this.authService.hasRole('SUPER_ADMIN');
  /** Menu (barre latérale et tiroir mobile), défini une seule fois dans layout/navigation.ts. */
  readonly nav = inject(NavigationService);
  /** Lien « Demandes de démo » : seulement pour l'organisation qui reçoit les demandes de démo. */
  readonly hasB2bDemos = this.nav.hasB2bDemos;
  /**
   * Lien « Coop » : module actif (sinon l'API répond 403) et, pour un agent, au moins un
   * groupement ; le manager et l'admin le voient pour créer le premier.
   */
  readonly hasCoop = this.nav.hasCoop;
  /** Dossiers en attente, pour le badge du menu. */
  readonly dossiersPending = signal(0);
  private relancesLoadedAt = 0;
  readonly features = inject(FeatureService);
  private readonly stageLabels = inject(StageLabelsService);
  private readonly featuresReady$ = toObservable(this.features.ready);
  private coopApi = inject(CoopApiService);
  public themeService = inject(ThemeService);
  private agencyTheme = inject(AgencyThemeService);
  private dossierApiService = inject(DossierApiService);
  /** Interroge le serveur dès sa création : pas créé pour un compte sans agence. */
  private notificationApiService = this.platformOnly ? null : inject(NotificationApiService);
  private keyboardShortcutService = inject(KeyboardShortcutService);
  private userPreferences = this.platformOnly ? null : inject(UserPreferencesService);
  private onboardingTourService = inject(OnboardingTourService);
  private tourDefinitionService = inject(TourDefinitionService);
  private router = inject(Router);
  private contexts = inject(ChildrenOutletContexts);

  sidebarOpen = signal(true);
  mobileSidebarOpen = signal(false);
  private isHandset = signal(false);
  /** État que le bouton du menu bascule réellement : tiroir sur mobile, barre latérale sinon. */
  menuExpanded = computed(() => this.isHandset() ? this.mobileSidebarOpen() : this.sidebarOpen());

  helpPanelOpen = false;
  notificationMenuOpen = false;
  userMenuOpen = false;
  toursSubmenuOpen = false;

  readonly userMenuScrollStrategy = this.overlay.scrollStrategies.reposition();
  readonly notificationMenuScrollStrategy = this.overlay.scrollStrategies.reposition();
  readonly helpPanelScrollStrategy = this.overlay.scrollStrategies.reposition();

  readonly toolbarDropdownPositions: ConnectedPosition[] = [
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 8 },
    { originX: 'end', originY: 'top', overlayX: 'end', overlayY: 'bottom', offsetY: -8 }
  ];

  isHandset$: Observable<boolean>;
  isMobile$: Observable<boolean>;
  isDarkTheme$: Observable<boolean>;
  dossiersPendingCount$: Observable<number>;
  unreadNotificationCount$: Observable<number>;
  tourCompletionPercentage = 0;

  private subscriptions = new Subscription();

  constructor() {
    this.isHandset$ = this.breakpointObserver.observe([Breakpoints.Handset])
      .pipe(
        map(result => result.matches),
        shareReplay()
      );

    this.isMobile$ = this.breakpointObserver.observe([Breakpoints.XSmall, Breakpoints.Small])
      .pipe(
        map(result => result.matches),
        shareReplay()
      );

    this.isDarkTheme$ = this.themeService.currentTheme$.pipe(
      map(theme => theme === 'dark')
    );

    this.dossiersPendingCount$ = this.noAgencyWork ? of(0) : this.dossierApiService.getPendingCount();
    this.unreadNotificationCount$ = this.notificationApiService?.getUnreadCount() ?? of(0);
  }

  /** La page Atlas IA a déjà sa zone de question. */
  get onAssistantPage(): boolean {
    return (this.router.url ?? '').startsWith('/pro/assistant');
  }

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
    if (!this.platformOnly) this.loadAgencyContext();
    // Touches et activation choisies dans les préférences, sur chaque appareil.
    if (this.userPreferences) this.subscriptions.add(this.userPreferences.getPreferences().subscribe(p => this.keyboardShortcutService.applySettings(p?.shortcuts)));
    this.subscriptions.add(
      this.isHandset$.subscribe(isHandset => {
        this.isHandset.set(isHandset);
        this.sidebarOpen.set(!isHandset);
        if (!isHandset) {
          this.mobileSidebarOpen.set(false);
        }
      })
    );

    this.subscriptions.add(
      this.router.events.subscribe(event => {
        if (event instanceof NavigationEnd) {
          this.mobileSidebarOpen.set(false);
          if (!this.noAgencyWork) this.refreshRelances();
        }
      })
    );
    
    this.updateTourProgress();
  }

  /** Ce que l'espace demande pour une agence : couleurs, modules, compteurs du menu. */
  private loadAgencyContext(): void {
    // Marque blanche (SF-13) : l'application prend les couleurs de l'agence.
    this.accountApi.me().pipe(take(1)).subscribe({
      next: a => {
        this.agencyTheme.set(a?.brandColor, a?.accentColor);
        this.nav.agencyVerified.set(!!a?.agencyVerified);
        if (a?.atlasTeam && !this.accountantOnly) this.loadDemoCount();
      },
      // Compte illisible : ne pas cacher la bourse à une agence qui y a peut-être droit.
      error: () => this.nav.agencyVerified.set(true),
    });
    this.features.load();
    // Le comptable n'a que ses couleurs et les modules : dossiers, relances et coop lui sont fermés.
    if (this.accountantOnly) return;
    // Libellés des étapes tels que l'agence les a écrits : un seul jeu pour tous les écrans.
    this.stageLabels.load();
    this.subscriptions.add(this.dossiersPendingCount$.subscribe({ next: (n) => this.dossiersPending.set(n ?? 0), error: () => this.dossiersPending.set(0) }));
    this.refreshRelances();
    this.subscriptions.add(
      // Module coupé : ne pas demander (403 à chaque page).
      this.featuresReady$.pipe(
        filter(ready => ready),
        take(1),
        switchMap(() => this.features.isEnabled('module.coop_habitat') ? this.coopApi.groupCount() : of(-1)),
      ).subscribe({
        next: count => this.hasCoop.set(count > 0 || (count === 0 && this.canSeeTeam)),
        error: () => this.hasCoop.set(false),
      })
    );
  }

  /** Entrée « Demandes de démo » : le serveur la refuse (403) à toute autre organisation. */
  private loadDemoCount(): void {
    this.subscriptions.add(
      this.dossierApiService.countByCaseType('CRM_LEAD_B2B_DEMO').subscribe({
        next: count => this.hasB2bDemos.set(count > 0),
        error: () => this.hasB2bDemos.set(false),
      })
    );
  }

  ngOnDestroy(): void {
    this.subscriptions.unsubscribe();
    this.agencyTheme.clear();
  }

  toggleSidebar(): void {
    this.isHandset$.pipe(take(1)).subscribe(isHandset => {
      if (isHandset) {
        this.mobileSidebarOpen.update(v => !v);
      } else {
        this.sidebarOpen.update(v => !v);
      }
    });
  }

  closeMobileSidebar(): void {
    this.mobileSidebarOpen.set(false);
  }

  /** Bouton « Plus » de la barre du bas : ouvre le menu complet. */
  openMobileMenu(): void {
    this.mobileSidebarOpen.set(true);
  }

  /** Nombre affiché à côté d'une entrée du menu, ou 0. */
  badgeOf(item: NavItem): number {
    if (item.badge === 'dossiers') return this.dossiersPending();
    if (item.badge === 'relances') return this.nav.relancesCount();
    if (item.badge === 'validations') return this.nav.validationsCount();
    return 0;
  }

  /** Nom accessible : le libellé, plus le nombre en attente s'il y en a. */
  navLabel(item: NavItem): string {
    const n = this.badgeOf(item);
    if (!n) return item.label;
    return item.badge === 'relances' ? `${item.label}, ${n} à traiter` : `${item.label}, ${n} en attente`;
  }

  /** Badges des relances et des passages à valider : relus au plus une fois par minute, au fil de la navigation. */
  private refreshRelances(): void {
    const now = Date.now();
    if (now - this.relancesLoadedAt < 60_000) return;
    this.relancesLoadedAt = now;
    this.nav.loadRelancesCount();
    this.nav.loadValidationsCount();
  }

  toggleUserMenu(event?: Event): void {
    if (event) {
      event.stopPropagation();
    }
    const next = !this.userMenuOpen;
    this.closeAllMenus();
    if (next) {
      this.userMenuOpen = true;
      if (!this.account() && !this.platformOnly) {
        this.accountApi.me().pipe(take(1)).subscribe({ next: a => this.account.set(a), error: () => undefined });
      }
    }
  }

  /** Ouvre une rubrique des paramètres depuis le menu utilisateur. */
  openSettings(section: 'profil' | 'preferences'): void {
    this.closeUserMenu();
    this.router.navigate(['/pro/parametres', section]);
  }

  closeUserMenu(): void {
    this.userMenuOpen = false;
    this.toursSubmenuOpen = false;
  }

  toggleToursSubmenu(): void {
    this.toursSubmenuOpen = !this.toursSubmenuOpen;
  }

  toggleNotificationMenu(event?: Event): void {
    if (event) {
      event.stopPropagation();
    }
    const next = !this.notificationMenuOpen;
    this.closeAllMenus();
    if (next) {
      this.notificationMenuOpen = true;
    }
  }

  closeNotificationMenu(): void {
    this.notificationMenuOpen = false;
  }

  closeAllMenus(): void {
    this.closeUserMenu();
    this.closeNotificationMenu();
    this.closeHelpPanel();
  }

  logout(): void {
    this.closeUserMenu();
    this.authService.logout();
  }

  toggleTheme(): void {
    this.closeAllMenus();
    this.themeService.toggleTheme();
  }

  showKeyboardShortcuts(): void {
    this.closeAllMenus();
    this.keyboardShortcutService.toggleShortcutHelp();
  }

  toggleHelpPanel(event?: Event): void {
    if (event) {
      event.stopPropagation();
    }
    const next = !this.helpPanelOpen;
    this.closeAllMenus();
    if (next) {
      this.helpPanelOpen = true;
    }
  }

  closeHelpPanel(): void {
    this.helpPanelOpen = false;
  }

  startTourFromHelp(tourId: any): void {
    this.closeHelpPanel();
    this.startTour(tourId);
  }

  resetAllToursFromHelp(): void {
    if (!confirm('Êtes-vous sûr de vouloir réinitialiser tous les guides interactifs ?')) {
      return;
    }
    this.onboardingTourService.resetAllTours();
    this.updateTourProgress();
    this.closeHelpPanel();
  }

  startTour(tourId: any): void {
    const currentUrl = this.router.url;
    
    if (tourId === 'dossier-creation' && !currentUrl.includes('/dossiers/create')) {
      this.router.navigate(['/dossiers/create']).then(() => {
        setTimeout(() => this.onboardingTourService.startManualTour(tourId), 500);
      });
    } else if (tourId === 'dossier-detail' && !currentUrl.match(/\/dossiers\/\d+/)) {
      return;
    } else {
      this.onboardingTourService.startManualTour(tourId);
    }
  }

  isTourCompleted(tourId: string): boolean {
    return this.onboardingTourService.isTourCompleted(tourId);
  }

  updateTourProgress(): void {
    const tours = this.tourDefinitionService.getCoreTours();
    const completedCount = tours.filter(tour => this.isTourCompleted(tour.id)).length;
    this.tourCompletionPercentage = tours.length > 0 
      ? Math.round((completedCount / tours.length) * 100)
      : 0;
  }

  startQuickTour(tourId: string): void {
    const tour = this.tourDefinitionService.getTour(tourId);
    if (!tour) {
      return;
    }

    this.closeUserMenu();
    if (tour.requiredRoute && !this.router.url.includes(tour.requiredRoute)) {
      this.router.navigate([tour.requiredRoute]).then(() => {
        setTimeout(() => {
          this.onboardingTourService.startManualTour(tourId as any);
        }, 500);
      });
    } else {
      this.onboardingTourService.startManualTour(tourId as any);
    }
  }

  viewAllTours(): void {
    this.router.navigate(['/tours']);
  }

  skipAllTours(): void {
    if (confirm('Êtes-vous sûr de vouloir ignorer tous les guides interactifs ?')) {
      const tours = this.tourDefinitionService.getCoreTours();
      tours.forEach(tour => {
        this.onboardingTourService.resetTour(tour.id);
      });
      this.updateTourProgress();
    }
  }

  restartAllTours(): void {
    if (confirm('Êtes-vous sûr de vouloir redémarrer tous les guides interactifs ?')) {
      this.onboardingTourService.resetAllTours();
      this.updateTourProgress();
    }
  }

  getRouteAnimationData() {
    return this.contexts.getContext('primary')?.route?.snapshot?.data?.['animation'];
  }

  @HostListener('window:keydown', ['$event'])
  handleKeyboardEvent(event: KeyboardEvent): void {
    // Échap ferme le menu mobile (le fond cliquable n'est pas joignable au clavier).
    if (event.key === 'Escape' && this.mobileSidebarOpen()) {
      this.closeMobileSidebar();
      return;
    }
    this.keyboardShortcutService.handleKeyDown(event);
  }
}
