import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { KeyboardShortcutService } from './keyboard-shortcut.service';

describe('KeyboardShortcutService', () => {
  let service: KeyboardShortcutService;
  let routerSpy: AngularVitestPartialMock<Router>;

  beforeEach(() => {
    localStorage.clear();
    const routerMock = {
      navigate: vi.fn().mockName('Router.navigate')};

    TestBed.configureTestingModule({
      providers: [
        KeyboardShortcutService,
        { provide: Router, useValue: routerMock }]});

    service = TestBed.inject(KeyboardShortcutService);
    routerSpy = TestBed.inject(Router) as AngularVitestPartialMock<Router>;
  });

  it('leaves Enter and Space to the focused link or button (WCAG 2.1.1)', () => {
    for (const html of ['<a href="#x">lien</a>', '<button>bouton</button>', '<div role="button" tabindex="0">div</div>']) {
      const host = document.createElement('div');
      host.innerHTML = html;
      document.body.appendChild(host);
      const target = host.firstElementChild as HTMLElement;
      for (const key of ['Enter', ' ']) {
        const event = new KeyboardEvent('keydown', { key, cancelable: true });
        Object.defineProperty(event, 'target', { value: target });
        expect(service.handleKeyDown(event)).toBe(false);
        expect(event.defaultPrevented).toBe(false);
      }
      host.remove();
    }
  });

  it('still opens the selected list item with Enter outside interactive elements', () => {
    const event = new KeyboardEvent('keydown', { key: 'Enter', cancelable: true });
    Object.defineProperty(event, 'target', { value: document.body });
    expect(service.handleKeyDown(event)).toBe(true);
    expect(event.defaultPrevented).toBe(true);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should load default preferences', () => {
    const prefs = service.getPreferences();
    expect(prefs.keyboardShortcutsEnabled).toBe(true);
    expect(prefs.showShortcutHints).toBe(true);
  });

  it('should save and load preferences', () => {
    const newPrefs = {
      keyboardShortcutsEnabled: false,
      showShortcutHints: false};

    service.savePreferences(newPrefs);
    const loaded = service.getPreferences();

    expect(loaded.keyboardShortcutsEnabled).toBe(false);
    expect(loaded.showShortcutHints).toBe(false);
  });

  it('should register default shortcuts', () => {
    const shortcuts = service.getAllShortcuts();
    expect(shortcuts.length).toBeGreaterThan(0);
  });

  it('should get shortcuts by category', () => {
    const navShortcuts = service.getShortcutsByCategory('navigation');
    expect(navShortcuts.length).toBeGreaterThan(0);
    navShortcuts.forEach((s) => expect(s.category).toBe('navigation'));
  });

  it('should toggle command palette visibility', () => {
    let visible = false;
    service.commandPaletteVisible$.subscribe((v) => (visible = v));

    service.toggleCommandPalette();
    expect(visible).toBe(true);

    service.toggleCommandPalette();
    expect(visible).toBe(false);
  });

  it('should toggle shortcut help visibility', () => {
    let visible = false;
    service.shortcutHelpVisible$.subscribe((v) => (visible = v));

    service.toggleShortcutHelp();
    expect(visible).toBe(true);

    service.toggleShortcutHelp();
    expect(visible).toBe(false);
  });

  it('should reset list navigation', () => {
    let activeIndex = 0;
    service.activeListItem$.subscribe((i) => (activeIndex = i));

    service.setActiveListItem(5);
    expect(activeIndex).toBe(5);

    service.resetListNavigation();
    expect(activeIndex).toBe(-1);
  });

  it('Échap ne relance pas la touche', () => {
    let seen = 0;
    const listener = (e: KeyboardEvent) => { seen++; service.handleKeyDown(e); };
    document.addEventListener('keydown', listener);
    try {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    } finally {
      document.removeEventListener('keydown', listener);
    }
    expect(seen).toBe(1);
  });

  it('applique les réglages gardés : touche choisie et désactivation', () => {
    const press = (init: KeyboardEventInit) => {
      const e = new KeyboardEvent('keydown', init);
      Object.defineProperty(e, 'target', { value: document.body });
      return service.handleKeyDown(e);
    };
    // Le navigateur envoie « k » en minuscule avec Ctrl.
    expect(press({ key: 'k', ctrlKey: true })).toBe(true);
    service.applySettings({ commandPaletteShortcut: 'Ctrl+p', navigateDossiersShortcut: 'g+a' });
    expect(press({ key: 'k', ctrlKey: true })).toBe(false);
    expect(press({ key: 'p', ctrlKey: true })).toBe(true);
    // Touche déjà prise par les annonces : rien ne change.
    expect(service.getAllShortcuts().filter(s => s.key === 'g+a')).toHaveLength(1);
    expect(service.getAllShortcuts().some(s => s.key === 'g+d')).toBe(true);

    service.applySettings({ keyboardShortcutsEnabled: false });
    expect(press({ key: 'p', ctrlKey: true })).toBe(false);

    // Paramètres par défaut restaurés : le serveur ne renvoie plus rien pour les raccourcis.
    service.applySettings({ navigateAnnouncesShortcut: 'g+x' });
    service.applySettings({ navigateAnnouncesShortcut: 'g+x', navigateDossiersShortcut: 'g+a' });
    service.applySettings({});
    expect(press({ key: 'k', ctrlKey: true })).toBe(true);
    expect(service.getAllShortcuts().filter(s => ['g+a', 'g+d', 'g+x'].includes(s.key)).map(s => s.key).sort()).toEqual(['g+a', 'g+d']);
  });
});
