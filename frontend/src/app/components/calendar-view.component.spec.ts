import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NO_ERRORS_SCHEMA } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Router, provideRouter } from '@angular/router';
import { BreakpointObserver } from '@angular/cdk/layout';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import dayGridPlugin from '@fullcalendar/daygrid';
import timeGridPlugin from '@fullcalendar/timegrid';
import listPlugin from '@fullcalendar/list';
import interactionPlugin from '@fullcalendar/interaction';

import { CalendarViewComponent, statusClass } from './calendar-view.component';
import { AppointmentFormDialogComponent } from './appointment-form-dialog.component';
import { AgendaEntry, AppointmentApiService, AppointmentResponse, AppointmentStatus } from '../services/appointment-api.service';
import { AuthService } from '../services/auth.service';
import { CalendarSyncService } from '../services/calendar-sync.service';
import { NotificationService } from '../services/notification.service';
import { DsDialogService } from '../design-system';
import { localIso } from '../utils/agenda';

const inDays = (days: number, hour: number) => {
  const d = new Date();
  return localIso(new Date(d.getFullYear(), d.getMonth(), d.getDate() + days, hour));
};
const visit = (id: number, ownerId: string, p: Partial<AppointmentResponse> = {}): AppointmentResponse =>
  ({ id, ownerId, dossierId: 100 + id, leadName: `Client ${id}`, location: 'Agence', status: AppointmentStatus.SCHEDULED, editable: true,
    startTime: inDays(id, 10), endTime: inDays(id, 11), ...p }) as AppointmentResponse;
const entryOf = (a: AppointmentResponse, userName: string): AgendaEntry =>
  ({ kind: 'APPOINTMENT', startTime: a.startTime, endTime: a.endTime, userId: a.ownerId, userName, appointment: a });

const MINE = visit(1, 'moi');
const DONE = visit(2, 'moi', { status: AppointmentStatus.COMPLETED });
const ENTRIES: AgendaEntry[] = [
  entryOf(MINE, 'Moi'), entryOf(DONE, 'Moi'),
  { kind: 'PERSONAL', blockId: 5, title: 'Médecin', userId: 'moi', userName: 'Moi', startTime: inDays(3, 8), endTime: inDays(3, 9) },
  { kind: 'BUSY', userId: 'chef', userName: 'Nadia Chef', startTime: inDays(1, 10), endTime: inDays(1, 11) },
];

describe('CalendarViewComponent', () => {
  let component: CalendarViewComponent;
  let fixture: ComponentFixture<CalendarViewComponent>;
  let role: string;
  let api: Record<'agenda' | 'list' | 'update' | 'updateBlock', ReturnType<typeof vi.fn>>;
  let toast: Record<'success' | 'error', ReturnType<typeof vi.fn>>;
  let dialog: { open: ReturnType<typeof vi.fn> };
  let sync: { downloadICalendar: ReturnType<typeof vi.fn> };
  let closed: Subject<unknown>;

  const events = () => component.calendarOptions.events as { id: string; title: string; editable: boolean; extendedProps: Record<string, unknown> }[];
  const el = () => fixture.nativeElement as HTMLElement;
  const button = (name: string) => [...el().querySelectorAll('button')].find(b => b.textContent!.trim().startsWith(name))!;
  const moved = (entry: AgendaEntry) => ({
    event: { start: new Date(2027, 0, 5, 14, 0), end: new Date(2027, 0, 5, 15, 0), extendedProps: { entry } }, revert: vi.fn(),
  });

  beforeEach(async () => {
    role = 'AGENT';
    closed = new Subject();
    api = {
      agenda: vi.fn().mockReturnValue(of(ENTRIES)), list: vi.fn().mockReturnValue(of({ content: [] })),
      update: vi.fn().mockReturnValue(of({})), updateBlock: vi.fn().mockReturnValue(of({})),
    };
    toast = { success: vi.fn(), error: vi.fn() };
    dialog = { open: vi.fn().mockReturnValue({ closed }) };
    sync = { downloadICalendar: vi.fn() };
    await TestBed.configureTestingModule({
      schemas: [NO_ERRORS_SCHEMA],
      imports: [CalendarViewComponent],
      providers: [
        provideRouter([]),
        { provide: AppointmentApiService, useValue: api },
        { provide: NotificationService, useValue: toast },
        { provide: DsDialogService, useValue: dialog },
        { provide: CalendarSyncService, useValue: sync },
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === role } },
        { provide: BreakpointObserver, useValue: { observe: () => of({ matches: false, breakpoints: {} }), isMatched: () => false } },
      ],
    }).compileComponents();
  });

  /** FullCalendar est dessiné sans ses imports dynamiques. */
  function create(): void {
    fixture = TestBed.createComponent(CalendarViewComponent);
    component = fixture.componentInstance;
    component.calendarOptions.plugins = [dayGridPlugin, timeGridPlugin, listPlugin, interactionPlugin];
    component.calendarLoaded = true;
    component.loadAppointments();
  }

  afterEach(() => fixture?.destroy());

  it('ouvre la semaine en cours, sur mes rendez-vous et mes créneaux personnels', () => {
    create();
    const [from, to] = api.agenda.mock.calls[0] as string[];
    expect(new Date(from).getDay()).toBe(1);
    expect(from).toMatch(/T00:00:00$/);
    expect(new Date(to).getTime()).toBeGreaterThan(Date.now());
    expect(events().map(e => e.id)).toEqual(['a1', 'a2', 'p5']);
  });

  it('« Toute l’agence » montre un collègue « Occupé », sans pouvoir l’ouvrir ni le déplacer', () => {
    create();
    component.setMine(false);
    const busy = events().find(e => e.title.startsWith('Occupé'))!;
    expect(busy.title).toBe('Occupé · Nadia Chef');
    expect(busy.editable).toBe(false);
    expect(busy.extendedProps['look']).toBe('fc-event-busy');
    component.handleEventClick({ event: busy } as never);
    expect(dialog.open).not.toHaveBeenCalled();
  });

  it('relit l’agenda quand la période change, une fois par période', () => {
    create();
    api.agenda.mockClear();
    const view = { calendar: {} };
    const arg = { start: new Date(2027, 0, 4), end: new Date(2027, 0, 11), view };
    component.calendarOptions.datesSet(arg);
    component.calendarOptions.datesSet(arg);
    expect(api.agenda).toHaveBeenCalledTimes(1);
    expect(api.agenda).toHaveBeenCalledWith('2027-01-04T00:00:00', '2027-01-11T00:00:00');
  });

  it('filtre par agent et par statut', () => {
    create();
    expect(component.availableAssignees).toEqual(['moi', 'chef']);
    component.onFilterByAssignedToChange('chef');
    expect(component.mine).toBe(false);
    expect(events()).toHaveLength(1);
    component.setMine(true);
    component.onFilterByStatusChange(AppointmentStatus.COMPLETED);
    expect(events().map(e => e.id)).toEqual(['a2']);
  });

  it('ne propose ni le passé ni au-delà de 3 mois', () => {
    create();
    const allow = component.calendarOptions.selectAllow as (s: { start: Date; end: Date }) => boolean;
    const at = (days: number) => ({ start: new Date(inDays(days, 10)), end: new Date(inDays(days, 11)) });
    expect(allow(at(1))).toBe(true);
    expect(allow(at(-1))).toBe(false);
    expect(allow(at(100))).toBe(false);
  });

  it('ouvre le formulaire sur le créneau choisi, puis relit l’agenda', () => {
    create();
    const unselect = vi.fn();
    component.handleDateSelect({ allDay: false, start: new Date(2027, 0, 5, 14), end: new Date(2027, 0, 5, 15), view: { calendar: { unselect } } } as never);
    expect(dialog.open).toHaveBeenCalledWith(AppointmentFormDialogComponent, { width: '600px', data: { startTime: '2027-01-05T14:00:00', endTime: '2027-01-05T15:00:00' } });
    api.agenda.mockClear();
    closed.next(true);
    expect(api.agenda).toHaveBeenCalled();
  });

  it('ouvre un rendez-vous ou un créneau personnel', () => {
    create();
    component.handleEventClick({ event: events()[0] } as never);
    expect(dialog.open.mock.lastCall![1].data).toEqual({ appointment: MINE });
    component.handleEventClick({ event: events()[2] } as never);
    expect(dialog.open.mock.lastCall![1].data).toEqual({ block: ENTRIES[2] });
  });

  it('déplace à l’heure locale, sans renvoyer le reste', () => {
    create();
    component.move(moved(ENTRIES[0]) as never);
    expect(api.update).toHaveBeenCalledWith(1, { startTime: '2027-01-05T14:00:00', endTime: '2027-01-05T15:00:00' });
    component.move(moved(ENTRIES[2]) as never);
    expect(api.updateBlock).toHaveBeenCalledWith(5, { title: 'Médecin', startTime: '2027-01-05T14:00:00', endTime: '2027-01-05T15:00:00' });
  });

  it('remet le rendez-vous à son heure et dit pourquoi', () => {
    create();
    api.update.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 409, error: { detail: 'AGENDA_CONFLICT: ce créneau est déjà pris.' } })));
    const info = moved(ENTRIES[0]);
    component.move(info as never);
    expect(info.revert).toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledWith('Ce créneau est déjà pris.');
  });

  it('hors horaires, la direction confirme le déplacement ; l’agent est refusé', () => {
    const outside = () => throwError(() => new HttpErrorResponse({ status: 409, error: { detail: 'AGENDA_OUTSIDE_HOURS: trop tard.' } }));
    create();
    api.update.mockReturnValue(outside());
    const refused = moved(ENTRIES[0]);
    component.move(refused as never);
    expect(refused.revert).toHaveBeenCalled();
    fixture.destroy();

    role = 'MANAGER';
    create();
    component.move(moved(ENTRIES[0]) as never);
    api.update.mockReturnValue(of({}));
    closed.next(true);
    expect(api.update.mock.lastCall![1].confirmOutsideHours).toBe(true);
  });

  it('demande la suite des rendez-vous passés, quelle que soit la semaine affichée', async () => {
    api.list.mockReturnValue(of({ content: [visit(8, 'moi', { startTime: inDays(-30, 10), endTime: inDays(-30, 11) }), visit(9, 'a2')] }));
    create();
    component.refreshCalendar();
    expect(component.scoped.map(a => a.id)).toEqual([8]);
    component.setMine(false);
    expect(component.scoped.map(a => a.id)).toEqual([8, 9]);
  });

  it('exporte mes rendez-vous lisibles, jamais les heures « Occupé »', () => {
    api.list.mockReturnValue(of({ content: [MINE, visit(9, 'a2')] }));
    create();
    component.exportToICal();
    expect(sync.downloadICalendar).toHaveBeenCalledWith([MINE], expect.stringMatching(/\.ics$/));
  });

  it('dit quand l’agenda n’a pas pu être chargé', () => {
    api.agenda.mockReturnValue(throwError(() => new Error('réseau')));
    create();
    expect(toast.error).toHaveBeenCalledWith('L’agenda n’a pas pu être chargé. Vérifiez votre connexion, puis actualisez.');
    expect(component.isLoading).toBe(false);
  });

  it('à l’écran : filtre, passe en liste, ouvre un nouveau rendez-vous', async () => {
    create();
    await component.ngOnInit();
    fixture.detectChanges();
    const calendar = el().querySelector('full-calendar');
    expect(calendar).not.toBeNull();
    button('Terminés').click();
    fixture.detectChanges();
    expect(el().querySelector('full-calendar')).toBe(calendar);
    button('Liste').click();
    fixture.detectChanges();
    expect(el().querySelector('app-calendar-list-view')).not.toBeNull();
    button('Nouveau rendez-vous').click();
    expect(dialog.open).toHaveBeenCalledWith(AppointmentFormDialogComponent, { width: '600px', data: {} });
  });

  it('s’ouvre en liste sur téléphone', async () => {
    vi.spyOn(TestBed.inject(BreakpointObserver), 'observe').mockReturnValue(of({ matches: true, breakpoints: {} }));
    create();
    await component.ngOnInit();
    expect(component.calendarOptions.initialView).toBe('listWeek');
  });

  it('marque chaque statut par une classe', () => {
    expect(statusClass(AppointmentStatus.SCHEDULED)).toBe('fc-event-scheduled');
    expect(statusClass(AppointmentStatus.COMPLETED)).toBe('fc-event-completed');
    expect(statusClass(AppointmentStatus.CANCELLED)).toBe('fc-event-cancelled');
  });

  describe('réunions et absences', () => {
    const meeting = (userId: string): AgendaEntry => ({ kind: 'MEETING', meetingId: 7, title: 'Point d’équipe', userId, userName: userId, startTime: inDays(1, 9), endTime: inDays(1, 10) });
    const absence: AgendaEntry = { kind: 'ABSENCE', userId: 'nadia', userName: 'Nadia', startTime: '2030-01-02T00:00:00', endTime: '2030-01-05T00:00:00' };

    beforeEach(() => {
      api.agenda.mockReturnValue(of([meeting('omar'), meeting('moi'), absence]));
      create();
    });

    it('montre ma réunion par son titre, sans la laisser glisser', () => {
      expect(events()).toHaveLength(1);
      expect(events()[0]).toMatchObject({ title: 'Point d’équipe', editable: false });
      expect(component.calendarOptions.allDaySlot).toBe(false);
    });

    it('montre une réunion une seule fois pour toute l’agence, et l’absence en journée entière sans motif', () => {
      component.setMine(false);
      expect(events().map(e => e.title)).toEqual(['Point d’équipe', 'Absent · Nadia']);
      expect(events()[0].extendedProps['userId']).toBe('moi');
      expect(events()[1]).toMatchObject({ allDay: true, start: '2030-01-02', end: '2030-01-05', editable: false });
      expect(component.calendarOptions.allDaySlot).toBe(true);
    });

    it('ouvre la réunion au clic, et rien pour une absence', () => {
      const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      component.handleEventClick({ event: { extendedProps: { entry: meeting('moi') } } } as never);
      expect(go).toHaveBeenCalledWith(['/pro/reunions', 7]);
      component.handleEventClick({ event: { extendedProps: { entry: absence } } } as never);
      expect(dialog.open).not.toHaveBeenCalled();
    });
  });
});
