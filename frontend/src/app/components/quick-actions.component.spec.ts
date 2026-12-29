import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { QuickActionsComponent } from './quick-actions.component';
import { QuickActionsService } from '../services/quick-actions.service';
import { CallsApiService } from '../services/calls-api.service';
import { KeyboardShortcutService } from '../services/keyboard-shortcut.service';
import { MessageApiService } from '../services/message-api.service';
import { AppointmentApiService } from '../services/appointment-api.service';
import { DossierApiService } from '../services/dossier-api.service';
import {
  DossierResponse,
  DossierStatus} from '../services/dossier-api.service';
import { of } from 'rxjs';
import { DsDialogService, DsToastService } from '../design-system';
import { AgencyAccessService } from '../services/agency-access.service';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';

describe('QuickActionsComponent', () => {
  let component: QuickActionsComponent;
  let fixture: ComponentFixture<QuickActionsComponent>;
  let mockQuickActionsService: AngularVitestPartialMock<QuickActionsService>;
  let mockKeyboardShortcutService: AngularVitestPartialMock<KeyboardShortcutService>;
  let mockMessageApiService: AngularVitestPartialMock<MessageApiService>;
  let mockAppointmentApiService: AngularVitestPartialMock<AppointmentApiService>;
  let mockDossierApiService: AngularVitestPartialMock<DossierApiService>;

  const mockDossier: DossierResponse = {
    id: 1,
    orgId: 'org-1',
    status: DossierStatus.NEW,
    leadName: 'John Doe',
    leadPhone: '+33612345678',
    leadSource: 'Website',
    score: 80,
    annonceId: undefined,
    parties: [],
    createdAt: '2024-01-01T10:00:00Z',
    updatedAt: '2024-01-01T10:00:00Z'};

  beforeEach(async () => {
    mockQuickActionsService = {
      addRecentAction: vi.fn().mockName('QuickActionsService.addRecentAction'),
      getRecentActions: vi
        .fn()
        .mockName('QuickActionsService.getRecentActions')};
    mockQuickActionsService.recentActions$ = of([]);


    mockKeyboardShortcutService = {
      registerShortcut: vi
        .fn()
        .mockName('KeyboardShortcutService.registerShortcut')};

    mockMessageApiService = {
      create: vi.fn().mockName('MessageApiService.create')};
    mockAppointmentApiService = {
      create: vi.fn().mockName('AppointmentApiService.create')};
    mockDossierApiService = {
      patchStatus: vi.fn().mockName('DossierApiService.patchStatus')};

    await TestBed.configureTestingModule({
      imports: [
        NoopAnimationsModule,
        QuickActionsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: QuickActionsService, useValue: mockQuickActionsService },
        {
          provide: KeyboardShortcutService,
          useValue: mockKeyboardShortcutService},
        { provide: MessageApiService, useValue: mockMessageApiService },
        { provide: AppointmentApiService, useValue: mockAppointmentApiService },
        { provide: DossierApiService, useValue: mockDossierApiService }]}).compileComponents();

    fixture = TestBed.createComponent(QuickActionsComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('dossier', mockDossier);
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('en lecture seule, dit pourquoi au lieu d’ouvrir un message qui serait perdu', () => {
    TestBed.inject(AgencyAccessService).markReadOnly({ hasRole: () => false });
    const open = vi.spyOn(TestBed.inject(DsDialogService), 'open');
    const warn = vi.spyOn(TestBed.inject(DsToastService), 'warning');
    component.sendMessage();
    component.scheduleAppointment();
    expect(open).not.toHaveBeenCalled();
    expect(warn.mock.calls[0][0]).toContain('lecture seule');
  });

  it('should toggle menu', () => {
    expect(component.menuOpen).toBe(false);
    component.toggleMenu();
    expect(component.menuOpen).toBe(true);
    component.toggleMenu();
    expect(component.menuOpen).toBe(false);
  });

  it('should close menu', () => {
    component.menuOpen = true;
    component.closeMenu();
    expect(component.menuOpen).toBe(false);
  });

  it('should register keyboard shortcuts on init', () => {
    fixture.detectChanges();
    expect(mockKeyboardShortcutService.registerShortcut).toHaveBeenCalledTimes(
      5
    );
  });

  it('dials from the agent phone and asks the dossier page to log the call', () => {
    fixture.detectChanges();
    const dial = vi.spyOn(component, 'dial').mockImplementation(() => undefined);
    component.callClient();
    expect(dial).toHaveBeenCalledWith('tel:+33612345678');
    expect(TestBed.inject(CallsApiService).logRequested()).toBe(1);
  });

  it('should format action timestamp correctly', () => {
    const timestamp = new Date(Date.now() - 5 * 60 * 1000).toISOString();
    const formatted = component.formatActionTimestamp(timestamp);
    expect(formatted).toContain('5 min');
  });
});
