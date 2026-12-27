import {
  ComponentFixture,
  TestBed} from '@angular/core/testing';
import { NO_ERRORS_SCHEMA } from '@angular/core';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import dayGridPlugin from '@fullcalendar/daygrid';
import timeGridPlugin from '@fullcalendar/timegrid';
import listPlugin from '@fullcalendar/list';
import interactionPlugin from '@fullcalendar/interaction';
import { CalendarViewComponent, statusClass } from './calendar-view.component';
import {
  AppointmentApiService,
  AppointmentStatus,
  AppointmentResponse} from '../services/appointment-api.service';
import { AuthService } from '../services/auth.service';
import { isMine } from '../utils/appointment-labels';
import { NotificationService } from '../services/notification.service';
import { CalendarSyncService } from '../services/calendar-sync.service';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';
import { BreakpointObserver } from '@angular/cdk/layout';

interface CalendarViewComponentPrivateApi {
  loadCalendarPlugins(): Promise<void>;
  checkConflict(
    appointmentId: number,
    start: Date,
    end: Date,
    assignedTo?: string | null
  ): boolean;
}

interface CalendarTestEvent {
  extendedProps: {
    assignedTo?: string;
  };
}

/** FullCalendar utilise rAF ; `whenStable()` ne se résout pas sous jsdom/Vitest. */
async function afterCalendarBindings(
  fixture: ComponentFixture<CalendarViewComponent>
): Promise<void> {
  fixture.detectChanges();
  await Promise.resolve();
  await Promise.resolve();
}

describe('CalendarViewComponent', () => {
  let component: CalendarViewComponent;
  let fixture: ComponentFixture<CalendarViewComponent>;
  let appointmentService: AngularVitestPartialMock<AppointmentApiService>;
  let toastService: AngularVitestPartialMock<NotificationService>;

  const mockAppointments: AppointmentResponse[] = [
    {
      id: 1,
      orgId: 'org1',
      dossierId: 100,
      startTime: '2024-01-15T10:00:00Z',
      endTime: '2024-01-15T11:00:00Z',
      location: 'Office A',
      assignedTo: 'John Doe',
      notes: 'Initial meeting',
      status: AppointmentStatus.SCHEDULED,
      createdAt: '2024-01-10T08:00:00Z',
      updatedAt: '2024-01-10T08:00:00Z'},
    {
      id: 2,
      orgId: 'org1',
      dossierId: 101,
      startTime: '2024-01-15T14:00:00Z',
      endTime: '2024-01-15T15:00:00Z',
      location: 'Office B',
      assignedTo: 'Jane Smith',
      notes: 'Follow-up',
      status: AppointmentStatus.COMPLETED,
      createdAt: '2024-01-10T09:00:00Z',
      updatedAt: '2024-01-15T15:00:00Z'}];

  beforeEach(async () => {
    const appointmentServiceSpy = {
      list: vi.fn().mockName('AppointmentApiService.list'),
      getById: vi.fn().mockName('AppointmentApiService.getById'),
      create: vi.fn().mockName('AppointmentApiService.create'),
      update: vi.fn().mockName('AppointmentApiService.update'),
      delete: vi.fn().mockName('AppointmentApiService.delete')};
    const toastServiceSpy = {
      success: vi.fn().mockName('NotificationService.success'),
      error: vi.fn().mockName('NotificationService.error'),
      warning: vi.fn().mockName('NotificationService.warning')};
    const calendarSyncServiceSpy = {
      downloadICalendar: vi
        .fn()
        .mockName('CalendarSyncService.downloadICalendar')};

    await TestBed.configureTestingModule({
      schemas: [NO_ERRORS_SCHEMA],
      imports: [
        BrowserAnimationsModule,
        CalendarViewComponent],
      providers: [
        { provide: AppointmentApiService, useValue: appointmentServiceSpy },
        { provide: NotificationService, useValue: toastServiceSpy },
        { provide: AuthService, useValue: { getUserId: () => null } },
        provideRouter([]),
        { provide: CalendarSyncService, useValue: calendarSyncServiceSpy },
        {
          provide: BreakpointObserver,
          useValue: {
            observe: () =>
              of({ matches: false, breakpoints: {} }),
            isMatched: () => false}},
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]}).compileComponents();

    appointmentService = TestBed.inject(
      AppointmentApiService
    ) as AngularVitestPartialMock<AppointmentApiService>;
    toastService = TestBed.inject(
      NotificationService
    ) as AngularVitestPartialMock<NotificationService>;
  });

  beforeEach(() => {
    appointmentService.list.mockReturnValue(
      of({
        content: mockAppointments,
        pageable: {
          sort: { empty: true, sorted: false, unsorted: true },
          offset: 0,
          pageNumber: 0,
          pageSize: 20,
          paged: true,
          unpaged: false},
        last: true,
        totalPages: 1,
        totalElements: 2,
        size: 20,
        number: 0,
        sort: { empty: true, sorted: false, unsorted: true },
        first: true,
        numberOfElements: 2,
        empty: false})
    );

    fixture = TestBed.createComponent(CalendarViewComponent);
    component = fixture.componentInstance;
    vi.spyOn(
      component as unknown as CalendarViewComponentPrivateApi,
      'loadCalendarPlugins'
    ).mockReturnValue(Promise.resolve());
    component.calendarOptions.plugins = [
      dayGridPlugin,
      timeGridPlugin,
      listPlugin,
      interactionPlugin];
    component.calendarLoaded = true;
    component.calendarLoading = false;
  });

  afterEach(() => {
    fixture?.destroy();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should load appointments on init', async () => {
    await afterCalendarBindings(fixture);
    expect(appointmentService.list).toHaveBeenCalledWith({ size: 1000 });
    expect(component.appointments.length).toBe(2);
    expect(component.isLoading).toBe(false);
  });

  it('should extract available assignees from appointments', async () => {
    await afterCalendarBindings(fixture);
    expect(component.availableAssignees).toContain('John Doe');
    expect(component.availableAssignees).toContain('Jane Smith');
    expect(component.availableAssignees.length).toBe(2);
  });

  it('should filter appointments by assignedTo', async () => {
    await afterCalendarBindings(fixture);
    component.onFilterByAssignedToChange('John Doe');
    const events = component.calendarOptions
      .events as unknown as CalendarTestEvent[];
    expect(events.length).toBe(1);
    expect(events[0].extendedProps.assignedTo).toBe('John Doe');
  });

  it('should filter appointments by status', () => {
    appointmentService.list.mockClear();
    appointmentService.list.mockReturnValue(
      of({
        content: [mockAppointments[0]],
        pageable: {
          sort: { empty: true, sorted: false, unsorted: true },
          offset: 0,
          pageNumber: 0,
          pageSize: 20,
          paged: true,
          unpaged: false},
        last: true,
        totalPages: 1,
        totalElements: 1,
        size: 20,
        number: 0,
        sort: { empty: true, sorted: false, unsorted: true },
        first: true,
        numberOfElements: 1,
        empty: false})
    );

    component.onFilterByStatusChange(AppointmentStatus.SCHEDULED);

    expect(appointmentService.list).toHaveBeenCalledWith({
      size: 1000,
      status: AppointmentStatus.SCHEDULED});
  });

  it('marque chaque statut par une classe (couleur et ✓ / barré en CSS)', () => {
    expect(statusClass(AppointmentStatus.SCHEDULED)).toBe('fc-event-scheduled');
    expect(statusClass(AppointmentStatus.COMPLETED)).toBe('fc-event-completed');
    expect(statusClass(AppointmentStatus.CANCELLED)).toBe('fc-event-cancelled');
  });

  it('should detect conflict between appointments', async () => {
    await afterCalendarBindings(fixture);
    const start = new Date('2024-01-15T10:30:00Z');
    const end = new Date('2024-01-15T11:30:00Z');
    const hasConflict = (
      component as unknown as CalendarViewComponentPrivateApi
    ).checkConflict(999, start, end, 'John Doe');
    expect(hasConflict).toBe(true);
  });

  it('should not detect conflict for different assignees', () => {
    fixture.detectChanges();

    const start = new Date('2024-01-15T10:30:00Z');
    const end = new Date('2024-01-15T11:30:00Z');

    const hasConflict = (
      component as unknown as CalendarViewComponentPrivateApi
    ).checkConflict(999, start, end, 'Other Person');

    expect(hasConflict).toBe(false);
  });

  it('should not detect conflict for cancelled appointments', () => {
    const cancelledAppointment: AppointmentResponse = {
      ...mockAppointments[0],
      status: AppointmentStatus.CANCELLED};
    component.appointments = [cancelledAppointment];

    const start = new Date('2024-01-15T10:30:00Z');
    const end = new Date('2024-01-15T11:30:00Z');

    const hasConflict = (
      component as unknown as CalendarViewComponentPrivateApi
    ).checkConflict(999, start, end, 'John Doe');

    expect(hasConflict).toBe(false);
  });

  it('should create appointment', () => {
    const newAppointment: AppointmentResponse = {
      id: 3,
      orgId: 'org1',
      dossierId: 102,
      startTime: '2024-01-16T10:00:00Z',
      endTime: '2024-01-16T11:00:00Z',
      location: 'Office C',
      assignedTo: 'John Doe',
      notes: 'New appointment',
      status: AppointmentStatus.SCHEDULED,
      createdAt: '2024-01-15T08:00:00Z',
      updatedAt: '2024-01-15T08:00:00Z'};

    appointmentService.create.mockReturnValue(of(newAppointment));
    fixture.detectChanges();

    const initialCount = component.appointments.length;

    component.createAppointment({
      dossierId: 102,
      startTime: '2024-01-16T10:00:00Z',
      endTime: '2024-01-16T11:00:00Z',
      location: 'Office C',
      assignedTo: 'John Doe',
      notes: 'New appointment',
      status: AppointmentStatus.SCHEDULED});

    expect(appointmentService.create).toHaveBeenCalled();
    expect(component.appointments.length).toBe(initialCount + 1);
    expect(toastService.success).toHaveBeenCalledWith(
      'Rendez-vous planifié'
    );
  });

  it('should update appointment', () => {
    const updatedAppointment: AppointmentResponse = {
      ...mockAppointments[0],
      location: 'Updated Location'};

    appointmentService.update.mockReturnValue(of(updatedAppointment));
    fixture.detectChanges();

    component.updateAppointment({
      id: 1,
      dossierId: 100,
      startTime: '2024-01-15T10:00:00Z',
      endTime: '2024-01-15T11:00:00Z',
      location: 'Updated Location',
      assignedTo: 'John Doe',
      status: AppointmentStatus.SCHEDULED});

    expect(appointmentService.update).toHaveBeenCalledWith(
      1,
      expect.any(Object)
    );
    expect(toastService.success).toHaveBeenCalledWith(
      'Rendez-vous enregistré'
    );
  });

  it('should handle error when loading appointments', async () => {
    appointmentService.list.mockReturnValue(
      throwError(() => new Error('Network error'))
    );
    await afterCalendarBindings(fixture);
    expect(toastService.error).toHaveBeenCalledWith(
      'L’agenda n’a pas pu être chargé. Vérifiez votre connexion, puis actualisez.'
    );
    expect(component.isLoading).toBe(false);
  });

  it('should export to iCal format', () => {
    fixture.detectChanges();

    vi.spyOn(document, 'createElement');
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:mock-url');
    vi.spyOn(URL, 'revokeObjectURL');

    component.exportToICal();

    expect(toastService.success).toHaveBeenCalledWith(
      'Fichier .ics téléchargé : importez-le dans Google Agenda ou Outlook.'
    );
  });

  it('should generate iCal content correctly', () => {
    fixture.detectChanges();
    component.appointments = [mockAppointments[0]];
    component.exportToICal();
    expect(toastService.success).toHaveBeenCalledWith(
      'Fichier .ics téléchargé : importez-le dans Google Agenda ou Outlook.'
    );
  });

  it('should refresh calendar', () => {
    fixture.detectChanges();
    appointmentService.list.mockClear();

    component.refreshCalendar();

    expect(appointmentService.list).toHaveBeenCalled();
  });

  describe('écran', () => {
    const el = () => fixture.nativeElement as HTMLElement;
    const button = (name: string) => [...el().querySelectorAll('button')].find(b => b.textContent!.trim().startsWith(name))!;

    beforeEach(async () => {
      await component.ngOnInit();
      fixture.changeDetectorRef.markForCheck();
      fixture.detectChanges();
    });

    it('filtre par statut sans faire disparaître le calendrier', () => {
      const calendar = el().querySelector('full-calendar');
      expect(calendar).not.toBeNull();
      appointmentService.list.mockClear();
      button('Terminés').click();
      fixture.detectChanges();
      expect(appointmentService.list).toHaveBeenCalledWith({ size: 1000, status: AppointmentStatus.COMPLETED });
      expect(el().querySelector('full-calendar')).toBe(calendar);
    });

    it('passe du calendrier à la liste, relue quand un filtre change', () => {
      button('Liste').click();
      fixture.detectChanges();
      expect(el().querySelector('app-calendar-list-view')).not.toBeNull();
      expect(button('Liste').getAttribute('aria-pressed')).toBe('true');
      appointmentService.list.mockClear();
      button('Annulés').click();
      fixture.detectChanges();
      expect(appointmentService.list).toHaveBeenCalledWith({ size: 1000, sort: 'startTime,asc', status: AppointmentStatus.CANCELLED });
    });

    it('montre l’agent choisi, et l’enlève d’un clic', () => {
      component.onFilterByAssignedToChange('John Doe');
      fixture.changeDetectorRef.markForCheck();
      fixture.detectChanges();
      const chip = el().querySelector<HTMLButtonElement>('.pro-chip')!;
      expect(chip.textContent).toContain('Agent : John Doe');
      chip.click();
      fixture.detectChanges();
      expect(component.filterByAssignedTo).toBeNull();
      expect(el().querySelector('.pro-chip')).toBeNull();
    });
  });

  it('s’ouvre en liste sur téléphone', async () => {
    vi.spyOn(TestBed.inject(BreakpointObserver), 'observe').mockReturnValue(of({ matches: true, breakpoints: {} }));
    await component.ngOnInit();
    expect(component.calendarOptions.initialView).toBe('listWeek');
  });

  it('s’ouvre sur mes rendez-vous, puis montre ceux de l’agence', () => {
    vi.spyOn(TestBed.inject(AuthService), 'getUserId').mockReturnValue('John Doe');
    const c = TestBed.createComponent(CalendarViewComponent).componentInstance;
    c.loadAppointments();
    expect(c.mine).toBe(true);
    expect((c.calendarOptions.events as unknown[]).length).toBe(1);
    c.setMine(false);
    expect((c.calendarOptions.events as unknown[]).length).toBe(2);
    // Sans agent : à celui qui l'a créé.
    expect(isMine({ createdBy: 'John Doe' }, 'John Doe')).toBe(true);
    c.setMine(true);
    c.onFilterByAssignedToChange('Jane Smith');
    expect(c.mine).toBe(false);
  });
});
