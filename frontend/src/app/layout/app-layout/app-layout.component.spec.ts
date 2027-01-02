import { BillingApiService } from '../../services/billing-api.service';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { NO_ERRORS_SCHEMA, signal } from '@angular/core';
import { BreakpointObserver } from '@angular/cdk/layout';
import { of } from 'rxjs';

import { AppLayoutComponent } from './app-layout.component';
import { AuthService } from '../../services/auth.service';
import { Account, AccountApiService } from '../../services/account-api.service';
import { ThemeService } from '../../services/theme.service';
import { CoopApiService } from '../../services/coop-api.service';
import { DossierApiService } from '../../services/dossier-api.service';
import { NotificationApiService } from '../../services/notification-api.service';
import { KeyboardShortcutService } from '../../services/keyboard-shortcut.service';
import { OnboardingTourService } from '../../services/onboarding-tour.service';
import { TourDefinitionService } from '../../services/tour-definition.service';
import { CommonTestingModule } from '../../testing/common-testing.module';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';

@Component({
  selector: 'app-global-search-bar',
  template: '',
  standalone: true,
  imports: [RouterTestingModule, CommonTestingModule]})
class GlobalSearchBarStubComponent {}

describe('AppLayoutComponent', () => {
  let component: AppLayoutComponent;
  let fixture: ComponentFixture<AppLayoutComponent>;
  let mockAuthService: AngularVitestPartialMock<AuthService>;
  let mockThemeService: AngularVitestPartialMock<ThemeService>;
  let mockBreakpointObserver: AngularVitestPartialMock<BreakpointObserver>;
  let mockKeyboardShortcutService: AngularVitestPartialMock<KeyboardShortcutService>;
  let mockOnboardingTourService: AngularVitestPartialMock<OnboardingTourService>;
  let mockTourDefinitionService: AngularVitestPartialMock<TourDefinitionService>;

  beforeEach(async () => {
    mockAuthService = {
      logout: vi.fn().mockName('AuthService.logout'),
      hasRole: vi.fn().mockName('AuthService.hasRole').mockReturnValue(false)};
    mockThemeService = {
      toggleTheme: vi.fn().mockName('ThemeService.toggleTheme'),
      getCurrentTheme: vi.fn().mockName('ThemeService.getCurrentTheme'),
      currentTheme$: of('light')};
    mockBreakpointObserver = {
      observe: vi.fn().mockName('BreakpointObserver.observe')};
    mockBreakpointObserver.observe.mockReturnValue(
      of({ matches: false, breakpoints: {} })
    );

    mockKeyboardShortcutService = {
      handleKeyDown: vi.fn().mockName('KeyboardShortcutService.handleKeyDown'),
      toggleShortcutHelp: vi
        .fn()
        .mockName('KeyboardShortcutService.toggleShortcutHelp'),
      getPreferences: vi
        .fn()
        .mockName('KeyboardShortcutService.getPreferences'),
      getShortcutsByCategory: vi
        .fn()
        .mockName('KeyboardShortcutService.getShortcutsByCategory'),
      closeShortcutHelp: vi
        .fn()
        .mockName('KeyboardShortcutService.closeShortcutHelp')};
    mockKeyboardShortcutService.getPreferences.mockReturnValue({
      keyboardShortcutsEnabled: true,
      showShortcutHints: true});
    mockKeyboardShortcutService.getShortcutsByCategory.mockReturnValue([]);
    (mockKeyboardShortcutService as any).preferences$ = of({
      keyboardShortcutsEnabled: true,
      showShortcutHints: true});
    (mockKeyboardShortcutService as any).shortcutHelpVisible$ = of(false);
    (mockKeyboardShortcutService as any).commandPaletteVisible$ = of(false);

    mockOnboardingTourService = {
      startManualTour: vi
        .fn()
        .mockName('OnboardingTourService.startManualTour'),
      resetAllTours: vi.fn().mockName('OnboardingTourService.resetAllTours'),
      isTourCompleted: vi
        .fn()
        .mockName('OnboardingTourService.isTourCompleted'),
      resetTour: vi.fn().mockName('OnboardingTourService.resetTour')};
    mockOnboardingTourService.resetAllTours.mockImplementation(() => {});
    mockTourDefinitionService = {
      getCoreTours: vi.fn().mockName('TourDefinitionService.getCoreTours'),
      getTour: vi.fn().mockName('TourDefinitionService.getTour')};
    mockTourDefinitionService.getCoreTours.mockReturnValue([]);

    const mockDossierApiService = {
      getPendingCount: vi.fn().mockName('DossierApiService.getPendingCount')};
    mockDossierApiService.getPendingCount.mockReturnValue(of(0));
    (mockDossierApiService as Record<string, unknown>)['countByCaseType'] = vi.fn().mockReturnValue(of(0));
    const mockNotificationApiService = {
      getUnreadCount: vi.fn().mockName('NotificationApiService.getUnreadCount'),
      list: vi.fn().mockName('NotificationApiService.list')};
    mockNotificationApiService.getUnreadCount.mockReturnValue(of(0));
    (mockNotificationApiService as any).unreadCount$ = of(0);
    mockNotificationApiService.list.mockReturnValue(of([]));

    await TestBed.configureTestingModule({
      imports: [
        RouterTestingModule,
        CommonTestingModule,
        BrowserAnimationsModule,
        AppLayoutComponent,
        GlobalSearchBarStubComponent],
      providers: [
        { provide: AuthService, useValue: mockAuthService },
        {
          provide: AccountApiService,
          useValue: { me: vi.fn().mockReturnValue(of({ name: 'Samira Bennis', email: 'samira@port.ma', agencyName: 'Agence du Port' })) },
        },
        { provide: ThemeService, useValue: mockThemeService },
        { provide: BreakpointObserver, useValue: mockBreakpointObserver },
        { provide: DossierApiService, useValue: mockDossierApiService },
        { provide: CoopApiService, useValue: { groupCount: vi.fn().mockReturnValue(of(0)) } },
        { provide: BillingApiService, useValue: { status: vi.fn().mockReturnValue(of(null)) } },
        {
          provide: NotificationApiService,
          useValue: mockNotificationApiService},
        {
          provide: KeyboardShortcutService,
          useValue: mockKeyboardShortcutService},
        { provide: OnboardingTourService, useValue: mockOnboardingTourService },
        { provide: TourDefinitionService, useValue: mockTourDefinitionService }],
      schemas: [NO_ERRORS_SCHEMA]}).compileComponents();

    fixture = TestBed.createComponent(AppLayoutComponent);
    component = fixture.componentInstance;

    // Mock the viewChild signal
    const drawerSpy = {
      close: vi.fn().mockName('MatSidenav.close'),
      open: vi.fn().mockName('MatSidenav.open'),
      toggle: vi.fn().mockName('MatSidenav.toggle')};
    (component as any).drawer = signal(drawerSpy);

    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('ne compte les demandes de démo que pour l’équipe Atlas', () => {
    const count = vi.spyOn(TestBed.inject(DossierApiService), 'countByCaseType').mockReturnValue(of(2));
    count.mockClear();
    const me = vi.spyOn(TestBed.inject(AccountApiService), 'me');
    const reopen = (account: object) => {
      me.mockReturnValue(of(account as Account));
      const f = TestBed.createComponent(AppLayoutComponent);
      f.detectChanges();
      const shown = f.componentInstance.hasB2bDemos();
      f.destroy();
      return shown;
    };
    // Une agence : le serveur refuserait (403), l'écran ne demande rien.
    expect(reopen({ name: 'Samira Bennis', atlasTeam: false })).toBe(false);
    expect(count).not.toHaveBeenCalled();
    expect(reopen({ name: 'Équipe Atlas', atlasTeam: true })).toBe(true);
    expect(count).toHaveBeenCalledWith('CRM_LEAD_B2B_DEMO');
  });

  it('should toggle user menu', () => {
    expect(component.userMenuOpen).toBe(false);
    component.toggleUserMenu();
    expect(component.userMenuOpen).toBe(true);
    expect(component.account()?.name).toBe('Samira Bennis');
    component.toggleUserMenu();
    expect(component.userMenuOpen).toBe(false);
  });

  it('should close user menu', () => {
    component.userMenuOpen = true;
    component.closeUserMenu();
    expect(component.userMenuOpen).toBe(false);
  });

  it('should logout and close user menu', () => {
    component.userMenuOpen = true;
    component.logout();
    expect(component.userMenuOpen).toBe(false);
    expect(mockAuthService.logout).toHaveBeenCalled();
  });

  it('should observe handset breakpoint', async () => {
    component.isHandset$.subscribe((isHandset) => {
      expect(isHandset).toBe(false);
    });
  });

  it('should observe mobile breakpoint', async () => {
    component.isMobile$.subscribe((isMobile) => {
      expect(isMobile).toBe(false);
    });
  });

  it('should close mobile sidebar when mobileSidebarOpen is set to false', () => {
    component.mobileSidebarOpen.set(true);
    expect(component.mobileSidebarOpen()).toBe(true);

    component.mobileSidebarOpen.set(false);
    expect(component.mobileSidebarOpen()).toBe(false);
  });

  it('should toggle theme when toggleTheme is called', () => {
    component.toggleTheme();
    expect(mockThemeService.toggleTheme).toHaveBeenCalled();
  });

  it('should observe dark theme state', async () => {
    component.isDarkTheme$.subscribe((isDark) => {
      expect(isDark).toBe(false);
    });
  });

  it('ouvre le menu complet depuis le bouton « Plus » de la barre du bas', () => {
    component.openMobileMenu();
    expect(component.mobileSidebarOpen()).toBe(true);
  });

  it('affiche le menu par groupes, avec le même libellé partout', () => {
    const el: HTMLElement = fixture.nativeElement;
    const link = el.querySelector('a[data-nav="agenda"]') as HTMLAnchorElement;
    expect(link.getAttribute('aria-label')).toBe('Agenda');
    expect(link.getAttribute('title')).toContain('Agenda');
    expect(link.textContent?.trim()).toBe('Agenda');
    expect(el.querySelector('#nav-group-activite')?.textContent?.trim()).toBe('Activité');
    // Rôle non agence dans ce test : ni pilotage ni administration
    expect(el.querySelector('a[data-nav="envois"]')).toBeNull();
    expect(el.querySelector('a[data-nav="regles"]')).toBeNull();
  });

  it('annonce le nombre de dossiers en attente dans le nom du lien', () => {
    component.dossiersPending.set(3);
    fixture.detectChanges();
    const link = fixture.nativeElement.querySelector('a[data-nav="dossiers"]') as HTMLAnchorElement;
    expect(link.getAttribute('aria-label')).toBe('Dossiers, 3 en attente');
    expect(link.querySelector('.nav-badge')?.textContent?.trim()).toBe('3');
  });

  it('compte les passages qui attendent le manager', () => {
    component.nav.validationsCount.set(2);
    expect(component.navLabel({ id: 'validations', label: 'Passages à valider', route: '/pro/validations', icon: 'check', hint: '', badge: 'validations' }))
      .toBe('Passages à valider, 2 en attente');
  });

  it('nomme le badge des relances par ce qui attend l’agent', () => {
    component.nav.relancesCount.set(4);
    expect(component.navLabel({ id: 'relances', label: 'Relances et visites', route: '/pro/relances', icon: 'clock', hint: '', badge: 'relances' }))
      .toBe('Relances et visites, 4 à traiter');
  });
});
