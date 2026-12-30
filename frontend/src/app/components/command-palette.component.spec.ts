import {
  ComponentFixture,
  TestBed} from '@angular/core/testing';
import { Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';
import { of, BehaviorSubject, Subject } from 'rxjs';
import { NavigationEnd } from '@angular/router';

import { CommandPaletteComponent } from './command-palette.component';
import { KeyboardShortcutService } from '../services/keyboard-shortcut.service';
import { SearchApiService } from '../services/search-api.service';
import { RecentNavigationService } from '../services/recent-navigation.service';
import { AssistantService } from '../services/assistant.service';
import { AuthService } from '../services/auth.service';

describe('CommandPaletteComponent', () => {
  let component: CommandPaletteComponent;
  let fixture: ComponentFixture<CommandPaletteComponent>;
  let mockRouter: AngularVitestPartialMock<Router>;
  let mockKeyboardService: any;
  let mockSearchService: AngularVitestPartialMock<SearchApiService>;
  let mockRecentNavService: AngularVitestPartialMock<RecentNavigationService>;
  let visibleSubject: BehaviorSubject<boolean>;

  beforeEach(async () => {
    visibleSubject = new BehaviorSubject<boolean>(false);

    mockRouter = {
      navigate: vi.fn().mockName('Router.navigate'),
      url: '/',
      events: of(new NavigationEnd(1, '/', '/'))};

    mockKeyboardService = {
      commandPaletteVisible$: visibleSubject.asObservable(),
      closeCommandPalette: vi.fn(),
      toggleShortcutHelp: vi.fn()};

    mockSearchService = {
      autocomplete: vi.fn().mockName('SearchApiService.autocomplete')};
    mockSearchService.autocomplete.mockReturnValue(
      of({
        results: [],
        totalHits: 0,
        elasticsearchAvailable: true})
    );

    mockRecentNavService = {
      getRecentItems: vi
        .fn()
        .mockName('RecentNavigationService.getRecentItems')};
    mockRecentNavService.getRecentItems.mockReturnValue([]);

    const mockAssistantService = {
      openPanel: vi.fn().mockName('AssistantService.openPanel')};

    await TestBed.configureTestingModule({
      imports: [
        FormsModule,
        BrowserAnimationsModule,
        CommandPaletteComponent],
      providers: [
        { provide: Router, useValue: mockRouter },
        { provide: KeyboardShortcutService, useValue: mockKeyboardService },
        { provide: SearchApiService, useValue: mockSearchService },
        { provide: RecentNavigationService, useValue: mockRecentNavService },
        { provide: AssistantService, useValue: mockAssistantService },
        // Agent : le menu de la palette suit ses droits (pas de « Suivi des envois »)
        { provide: AuthService, useValue: { hasRole: (r: string) => r === 'AGENT' } }]}).compileComponents();

    fixture = TestBed.createComponent(CommandPaletteComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should initialize global commands', () => {
    expect(component.globalCommands.length).toBeGreaterThan(0);
    const createDossierCmd = component.globalCommands.find(
      (c) => c.id === 'create-dossier'
    );
    expect(createDossierCmd).toBeDefined();
    expect(createDossierCmd?.label).toContain('dossier');
  });

  it('should show palette when visible$ emits true', async () => {
    visibleSubject.next(true);

    fixture.detectChanges();

    await new Promise<void>((resolve) => setTimeout(resolve, 150));
    expect(component.commandInput()).toBeDefined();
    // Ouverte sans rien taper : les pages et actions sont déjà là.
    expect(component.filteredItems.length).toBeGreaterThan(0);
  });

  it('should filter commands based on search query', async () => {
    component.searchQuery = 'dossier';
    component.onSearchChange();
    await new Promise<void>((resolve) => setTimeout(resolve, 400));

    const filteredIds = component.filteredItems
      .filter((item: any) => 'action' in item)
      .map((item: any) => item.id);

    expect(filteredIds).toContain('create-dossier');
    expect(filteredIds).toContain('nav-dossiers');
  });

  it('should handle arrow down key navigation', () => {
    component.filteredItems = component.globalCommands;
    component.selectedIndex = 0;

    const event = new KeyboardEvent('keydown', { key: 'ArrowDown' });
    vi.spyOn(event, 'preventDefault');

    component.onKeyDown(event);

    expect(event.preventDefault).toHaveBeenCalled();
    expect(component.selectedIndex).toBe(1);
  });

  it('should handle arrow up key navigation', () => {
    component.filteredItems = component.globalCommands;
    component.selectedIndex = 2;

    const event = new KeyboardEvent('keydown', { key: 'ArrowUp' });
    vi.spyOn(event, 'preventDefault');

    component.onKeyDown(event);

    expect(event.preventDefault).toHaveBeenCalled();
    expect(component.selectedIndex).toBe(1);
  });

  it('should not go below index 0 with arrow up', () => {
    component.filteredItems = component.globalCommands;
    component.selectedIndex = 0;

    const event = new KeyboardEvent('keydown', { key: 'ArrowUp' });
    component.onKeyDown(event);

    expect(component.selectedIndex).toBe(0);
  });

  it('should execute command on Enter key', () => {
    const mockCommand = component.globalCommands[0];
    vi.spyOn(mockCommand, 'action');

    component.filteredItems = [mockCommand];
    component.selectedIndex = 0;

    const event = new KeyboardEvent('keydown', { key: 'Enter' });
    component.onKeyDown(event);

    expect(mockCommand.action).toHaveBeenCalled();
  });

  it('should close palette on Escape key', () => {
    const event = new KeyboardEvent('keydown', { key: 'Escape' });
    component.onKeyDown(event);

    expect(mockKeyboardService.closeCommandPalette).toHaveBeenCalled();
  });

  it('should close palette when executing item', () => {
    const mockCommand = component.globalCommands[0];
    component.executeItem(mockCommand);

    expect(mockKeyboardService.closeCommandPalette).toHaveBeenCalled();
  });

  it('should group items by category', () => {
    component.filteredItems = component.globalCommands;
    const grouped = component.getGroupedItems();

    expect(grouped.length).toBeGreaterThan(0);

    const navigationGroup = grouped.find((g) => g.category === 'Navigation');
    expect(navigationGroup).toBeDefined();
    expect(navigationGroup!.items.length).toBeGreaterThan(0);
  });

  it('should get correct icon for different item types', () => {
    const command = component.globalCommands[0];
    expect(component.getItemIcon(command)).toBe(command.icon);

    const searchResult = {
      id: 1,
      type: 'ANNONCE',
      title: 'Test',
      description: '',
      relevanceScore: 1,
      createdAt: '',
      updatedAt: ''};
    expect(component.getItemIcon(searchResult)).toBe('megaphone');

    const recentItem = {
      id: '1',
      type: 'dossier' as const,
      title: 'Recent',
      route: '/dossiers/1',
      timestamp: Date.now()};
    expect(component.getItemIcon(recentItem)).toBe('folder');
  });

  it('should reset state when closing', () => {
    component.searchQuery = 'test';
    component.selectedIndex = 5;
    component.isSearching = true;

    component['resetState']();

    expect(component.searchQuery).toBe('');
    expect(component.selectedIndex).toBe(0);
    expect(component.isSearching).toBe(false);
  });

  it('should navigate to correct route for search results', () => {
    const annonceResult = {
      id: 1,
      type: 'ANNONCE',
      title: 'Test',
      description: '',
      relevanceScore: 1,
      createdAt: '',
      updatedAt: ''};

    component.executeItem(annonceResult);
    expect(mockRouter.navigate).toHaveBeenCalledWith(['/pro/annonces/1']);
  });

  it('should call search service when query length >= 2', async () => {
    component.searchQuery = 'te';
    component.onSearchChange();

    await new Promise<void>((resolve) => setTimeout(resolve, 400));

    expect(mockSearchService.autocomplete).toHaveBeenCalledWith('te');
  });

  it('should show recent items when no query', () => {
    const recentItems = [
      {
        id: '1',
        type: 'dossier' as const,
        title: 'Recent Dossier',
        route: '/dossiers/1',
        timestamp: Date.now()}];

    mockRecentNavService.getRecentItems.mockReturnValue(recentItems);
    component.searchQuery = '';
    component['updateFilteredItems']();

    expect(component.filteredItems.length).toBeGreaterThan(0);
  });

  it('propose les pages du menu avec les mêmes libellés, selon le rôle', async () => {
    component.searchQuery = 'agenda';
    component.onSearchChange();
    await new Promise<void>((resolve) => setTimeout(resolve, 400));
    const labels = component.filteredItems.map((i) => (i as { label?: string }).label);
    expect(labels).toContain('Agenda');
    component.searchQuery = 'envois';
    component.onSearchChange();
    await new Promise<void>((resolve) => setTimeout(resolve, 400));
    const ids = component.filteredItems.map((i) => (i as { id?: unknown }).id);
    expect(ids).not.toContain('nav-envois');
  });
});
