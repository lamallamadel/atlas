import {
  ComponentFixture,
  TestBed} from '@angular/core/testing';
import { ReactiveFormsModule } from '@angular/forms';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { BehaviorSubject, defer, map, of, throwError, timer } from 'rxjs';
import { SettingsPageComponent } from './settings-page.component';
import { UserPreferencesService } from '../services/user-preferences.service';
import { ThemeService } from '../services/theme.service';
import { NotificationService } from '../services/notification.service';
import { KeyboardShortcutService } from '../services/keyboard-shortcut.service';
import { AuthService } from '../services/auth.service';
import { DEFAULT_PREFERENCES } from '../models/user-preferences.model';

describe('SettingsPageComponent', () => {
  let component: SettingsPageComponent;
  let fixture: ComponentFixture<SettingsPageComponent>;
  let mockUserPreferencesService: AngularVitestPartialMock<UserPreferencesService>;
  let mockThemeService: AngularVitestPartialMock<ThemeService>;
  let mockNotificationService: AngularVitestPartialMock<NotificationService>;
  let mockAuthService: AngularVitestPartialMock<AuthService>;

  beforeEach(async () => {
    mockUserPreferencesService = {
      getPreferences: vi.fn().mockName('UserPreferencesService.getPreferences'),
      updatePreferences: vi
        .fn()
        .mockName('UserPreferencesService.updatePreferences'),
      resetToDefaults: vi
        .fn()
        .mockName('UserPreferencesService.resetToDefaults')};
    mockThemeService = {
      setTheme: vi.fn().mockName('ThemeService.setTheme')};
    mockNotificationService = {
      success: vi.fn().mockName('NotificationService.success'),
      error: vi.fn().mockName('NotificationService.error'),
      warning: vi.fn().mockName('NotificationService.warning'),
      info: vi.fn().mockName('NotificationService.info')};
    mockAuthService = {
      getUserRoles: vi.fn().mockName('AuthService.getUserRoles')};

    mockUserPreferencesService.getPreferences.mockReturnValue(
      of(DEFAULT_PREFERENCES)
    );
    mockUserPreferencesService.updatePreferences.mockReturnValue(
      of({ category: 'ui', preferences: {} })
    );
    mockUserPreferencesService.resetToDefaults.mockReturnValue(
      of(DEFAULT_PREFERENCES)
    );
    mockAuthService.getUserRoles.mockReturnValue([]);

    await TestBed.configureTestingModule({
      imports: [
        ReactiveFormsModule,
        NoopAnimationsModule,
        SettingsPageComponent],
      providers: [
        {
          provide: UserPreferencesService,
          useValue: mockUserPreferencesService},
        { provide: ThemeService, useValue: mockThemeService },
        { provide: NotificationService, useValue: mockNotificationService },
        { provide: AuthService, useValue: mockAuthService }]}).compileComponents();

    fixture = TestBed.createComponent(SettingsPageComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should initialize forms on init', () => {
    fixture.detectChanges();

    expect(component.preferencesForm).toBeDefined();
    expect(component.notificationsForm).toBeDefined();
    expect(component.appearanceForm).toBeDefined();
    expect(component.shortcutsForm).toBeDefined();
  });

  it('should load preferences on init', () => {
    fixture.detectChanges();

    expect(mockUserPreferencesService.getPreferences).toHaveBeenCalled();
    expect(component.loading).toBe(false);
  });

  it('should check user roles and show appropriate tabs', () => {
    mockAuthService.getUserRoles.mockReturnValue(['ROLE_ADMIN']);
    fixture.detectChanges();

    expect(component.isAdmin).toBe(true);
    expect(component.tabs.length).toBeGreaterThan(4);
  });

  it('should save all preferences', async () => {
    fixture.detectChanges();

    component.onSave();

    await fixture.whenStable();

    expect(mockUserPreferencesService.updatePreferences).toHaveBeenCalled();
    expect(mockNotificationService.success).toHaveBeenCalledWith(
      'Préférences enregistrées avec succès'
    );
  });

  it('should handle save errors', async () => {
    fixture.detectChanges();

    mockUserPreferencesService.updatePreferences.mockReturnValue(
      throwError(() => new Error('Save error'))
    );

    component.onSave();

    await fixture.whenStable();

    expect(mockNotificationService.error).toHaveBeenCalledWith(
      "Erreur lors de l'enregistrement des préférences"
    );
  });

  it('should cancel changes and restore original values', () => {
    fixture.detectChanges();

    component.preferencesForm.patchValue({ language: 'en' });

    component.onCancel();

    expect(mockNotificationService.info).toHaveBeenCalledWith(
      'Modifications annulées'
    );
  });

  it('should restore default preferences', async () => {
    fixture.detectChanges();

    vi.spyOn(window, 'confirm').mockReturnValue(true);

    component.onRestoreDefaults();

    await fixture.whenStable();

    expect(mockUserPreferencesService.resetToDefaults).toHaveBeenCalled();
    expect(mockNotificationService.success).toHaveBeenCalledWith(
      'Paramètres par défaut restaurés'
    );
  });

  it('should detect unsaved changes', () => {
    fixture.detectChanges();

    expect(component.hasUnsavedChanges()).toBe(false);

    component.preferencesForm.patchValue({ language: 'en' });

    expect(component.hasUnsavedChanges()).toBe(true);
  });

  it('should validate forms correctly', () => {
    fixture.detectChanges();

    expect(component.areFormsValid()).toBe(true);

    component.preferencesForm.patchValue({ language: '' });

    expect(component.areFormsValid()).toBe(false);
  });

  it('should update theme preview on theme change', async () => {
    fixture.detectChanges();

    component.appearanceForm.patchValue({ theme: 'dark' });
    await new Promise<void>((resolve) => setTimeout(resolve, 160));

    expect(component.previewTheme).toBe('dark');
  });

  it('should format preview date correctly', () => {
    component.previewDateFormat = 'dd/MM/yyyy';
    const formatted = component.getFormattedPreviewDate();

    expect(formatted).toMatch(/\d{2}\/\d{2}\/\d{4}/);
  });

  it('should format preview time correctly', () => {
    component.previewTimeFormat = 'HH:mm';
    const formatted = component.getFormattedPreviewTime();

    expect(formatted).toMatch(/\d{2}:\d{2}/);
  });

  it('should handle tab changes', () => {
    component.onTabChange('notifications');

    expect(component.selectedTab()).toBe('notifications');
  });

  it('should not save if forms are invalid', () => {
    fixture.detectChanges();

    component.preferencesForm.patchValue({ language: '' });

    component.onSave();

    expect(mockNotificationService.warning).toHaveBeenCalledWith(
      'Veuillez corriger les erreurs dans le formulaire'
    );
    expect(mockUserPreferencesService.updatePreferences).not.toHaveBeenCalled();
  });

  it('should handle loading preferences error', () => {
    mockUserPreferencesService.getPreferences.mockReturnValue(
      throwError(() => new Error('Load error'))
    );

    fixture.detectChanges();

    expect(mockNotificationService.error).toHaveBeenCalledWith(
      'Erreur lors du chargement des préférences'
    );
  });

  it('enregistre les raccourcis, en dirhams et à l’heure du Maroc, sans catégorie que le serveur refuse', async () => {
    mockUserPreferencesService.getPreferences.mockReturnValue(of({ ui: {}, formats: {}, shortcuts: {} }));
    mockAuthService.getUserRoles.mockReturnValue(['ADMIN']);
    const apply = vi.spyOn(TestBed.inject(KeyboardShortcutService), 'applySettings');
    fixture.detectChanges();
    component.shortcutsForm.patchValue({ keyboardShortcutsEnabled: false });
    component.onSave();
    await fixture.whenStable();
    expect(mockNotificationService.success).toHaveBeenCalled();
    const calls = mockUserPreferencesService.updatePreferences.mock.calls;
    expect(calls.map((c: unknown[]) => c[0])).toEqual(['ui', 'notifications', 'formats', 'shortcuts']);
    expect(calls[2][1]).toEqual(expect.objectContaining({ currency: 'MAD', timezone: 'Africa/Casablanca' }));
    expect(apply).toHaveBeenCalledWith(expect.objectContaining({ keyboardShortcutsEnabled: false }));
  });

  it('n’envoie la catégorie suivante qu’une fois la précédente gardée', async () => {
    let running = 0;
    let most = 0;
    mockUserPreferencesService.updatePreferences.mockImplementation(() => defer(() => {
      most = Math.max(most, ++running);
      return timer(5).pipe(map(() => { running--; return { category: 'ui', preferences: {} }; }));
    }));
    fixture.detectChanges();
    component.onSave();
    await vi.waitFor(() => expect(mockNotificationService.success).toHaveBeenCalled());
    expect(most).toBe(1);
  });

  it('une relecture du serveur n’efface pas un choix pas encore enregistré', () => {
    const server = new BehaviorSubject<any>({ shortcuts: { keyboardShortcutsEnabled: true } });
    mockUserPreferencesService.getPreferences.mockReturnValue(server);
    fixture.detectChanges();
    component.shortcutsForm.patchValue({ keyboardShortcutsEnabled: false });
    server.next({ shortcuts: { keyboardShortcutsEnabled: true, searchShortcut: 's' }, formats: { currency: 'EUR' } });
    expect(component.shortcutsForm.value).toEqual(expect.objectContaining({ keyboardShortcutsEnabled: false, searchShortcut: 's' }));
    // Le reste suit le serveur : un enregistrement ne le remet pas aux valeurs par défaut.
    expect(component.appearanceForm.value.currency).toBe('EUR');
    expect(component.hasUnsavedChanges()).toBe(true);
  });

  it('« Annuler » remet aussi le thème et la devise', () => {
    fixture.detectChanges();
    const before = component.appearanceForm.value;
    component.appearanceForm.patchValue({ currency: 'USD', theme: 'dark' });
    component.onCancel();
    expect(component.appearanceForm.value).toEqual(before);
    expect(component.hasUnsavedChanges()).toBe(false);
  });
});
