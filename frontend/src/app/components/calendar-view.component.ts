import { inject, Component, OnInit, OnDestroy, viewChild } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

import { FullCalendarModule } from '@fullcalendar/angular';
import { EventInput, EventChangeArg } from '@fullcalendar/core';

import { AppointmentApiService, AppointmentResponse, AppointmentStatus, AppointmentCreateRequest, AppointmentUpdateRequest } from '../services/appointment-api.service';
import { CalendarSyncService } from '../services/calendar-sync.service';
import { AppointmentOutcomesComponent } from './appointment-outcomes.component';
import { AuthService } from '../services/auth.service';
import { isMine } from '../utils/appointment-labels';
import { AppointmentFormDialogComponent, AppointmentFormData } from './appointment-form-dialog.component';
import { Subject, takeUntil } from 'rxjs';
import { NotificationService } from '../services/notification.service';
import { ConfirmDeleteDialogComponent } from './confirm-delete-dialog.component';
import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';

import { 
  DsCardComponent, 
  DsButtonComponent, 
  DsIconComponent, 
  PageHeaderComponent, 
  DsFilterOption,
  FilterBarComponent,
  DsSelectComponent,
  DsSelectOption,
  DsDialogService
} from '../design-system';
import { appointmentTitle, assigneeLabel, formatSlot } from '../utils/appointment-labels';
import { CalendarListViewComponent } from './calendar-list-view.component';
import { DsSkeletonComponent } from '../design-system/primitives/ds-skeleton/ds-skeleton.component';

interface CalendarEvent extends EventInput {
  id: string;
  title: string;
  start: Date | string;
  end: Date | string;
  extendedProps?: {
    appointmentId: number;
    dossierId: number;
    location?: string;
    assignedTo?: string;
    notes?: string;
    status: AppointmentStatus;
  };
}

/** Icônes de la barre FullCalendar : décoratives (le bouton porte le nom). */
export function hideToolbarIcons(root: HTMLElement | undefined): void {
  setTimeout(() => {
    root?.querySelectorAll('.fc-icon').forEach(icon => {
      icon.removeAttribute('role');
      icon.setAttribute('aria-hidden', 'true');
    });
  });
}

/** Classe CSS du statut d'un rendez-vous dans l'agenda (couleur, ✓ ou barré). */
export function statusClass(status: AppointmentStatus | undefined): string {
  switch (status) {
    case AppointmentStatus.COMPLETED: return 'fc-event-completed';
    case AppointmentStatus.CANCELLED: return 'fc-event-cancelled';
    default: return 'fc-event-scheduled';
  }
}

@Component({
    selector: 'app-calendar-view',
    standalone: true,
    templateUrl: './calendar-view.component.html',
    styleUrls: ['./calendar-view.component.css'],
    imports: [
      CommonModule,
      FormsModule,
      DsCardComponent,
      PageHeaderComponent,
      DsSkeletonComponent,
      DsButtonComponent,
      DsIconComponent,
      FilterBarComponent,
      DsSelectComponent,
      FullCalendarModule,
      CalendarListViewComponent,
      AppointmentOutcomesComponent,
    ],
})
export class CalendarViewComponent implements OnInit, OnDestroy {
  readonly calendarComponent = viewChild<any>('calendar');

  private destroy$ = new Subject<void>();
  isMobile = false;
  currentView = 'timeGridWeek';
  
  /** Calendrier ou liste des rendez-vous. */
  display: 'calendar' | 'list' = 'calendar';
  filtersOpen = false;

  calendarLoaded = false;
  calendarLoading = false;

  calendarOptions: any = {
    plugins: [],
    initialView: 'timeGridWeek',
    headerToolbar: {
      left: 'prev,next today',
      center: 'title',
      right: 'dayGridMonth,timeGridWeek,timeGridDay,listWeek'
    },
    locale: 'fr',
    // Les flèches précédent/suivant sont des <span role="img"> sans nom : le bouton qui les porte est
    // déjà nommé (« Précédent », « Suivant »), l'icône est décorative.
    datesSet: (arg: { view: { calendar: { el?: HTMLElement } } }) => hideToolbarIcons(arg.view.calendar.el),
    firstDay: 1,
    slotMinTime: '07:00:00',
    slotMaxTime: '21:00:00',
    slotDuration: '00:30:00',
    snapDuration: '00:15:00',
    allDaySlot: false,
    height: 'auto',
    editable: true,
    selectable: true,
    selectMirror: true,
    dayMaxEvents: true,
    weekends: true,
    nowIndicator: true,
    selectOverlap: false,
    eventOverlap: false,
    businessHours: {
      daysOfWeek: [1, 2, 3, 4, 5],
      startTime: '09:00',
      endTime: '18:00'
    },
    eventClick: this.handleEventClick.bind(this),
    eventDrop: this.handleEventDrop.bind(this),
    eventResize: this.handleEventResize.bind(this),
    select: this.handleDateSelect.bind(this),
    events: [],
    eventTimeFormat: {
      hour: '2-digit',
      minute: '2-digit',
      meridiem: false
    },
    slotLabelFormat: {
      hour: '2-digit',
      minute: '2-digit',
      meridiem: false
    },
    // Couleur et marque du statut en CSS (tokens DS, thème clair et sombre) : calendar-view.component.css.
    eventClassNames: (arg: any) => ['fc-event-custom', statusClass(arg.event.extendedProps?.['status'])]
  };

  appointments: AppointmentResponse[] = [];
  isLoading = false;
  /** Après le premier chargement, le calendrier reste affiché : filtrer ne ramène pas à la semaine en cours. */
  loaded = false;
  filterByAssignedTo: string | null = null;
  /** L'agenda s'ouvre sur les rendez-vous de la personne connectée ; un clic montre ceux de l'agence. */
  readonly myId = inject(AuthService).getUserId();
  mine = !!this.myId;
  filterByStatus: AppointmentStatus | null = null;
  availableAssignees: string[] = [];

  readonly statusFilters: DsFilterOption[] = [
    { value: '', label: 'Tous' },
    { value: AppointmentStatus.SCHEDULED, label: 'Planifiés' },
    { value: AppointmentStatus.COMPLETED, label: 'Terminés' },
    { value: AppointmentStatus.CANCELLED, label: 'Annulés' }
  ];

  /** Nom affiché de chaque agent des rendez-vous chargés (identifiant si inconnu). */
  private assigneeNames = new Map<string, string>();

  /** Nom de l'agent choisi dans les filtres. */
  get assigneeFilterLabel(): string {
    return this.assigneeNames.get(this.filterByAssignedTo ?? '') ?? this.filterByAssignedTo ?? '';
  }

  get assigneeOptions(): DsSelectOption[] {
    return [
      { value: null, label: 'Tous les agents' },
      ...this.availableAssignees.map(a => ({ value: a, label: this.assigneeNames.get(a) ?? a }))
    ];
  }

  constructor(
    private appointmentService: AppointmentApiService,
    private calendarSyncService: CalendarSyncService,
    private dsDialogService: DsDialogService,
    private notificationService: NotificationService,
    private breakpointObserver: BreakpointObserver
  ) { }

  async ngOnInit(): Promise<void> {
    this.breakpointObserver
      .observe([Breakpoints.Handset])
      .pipe(takeUntil(this.destroy$))
      .subscribe(result => {
        this.isMobile = result.matches;
        if (this.isMobile && this.currentView !== 'listWeek') {
          // Sept colonnes ne tiennent pas sur un téléphone ; le calendrier n'est pas encore dessiné ici.
          this.calendarOptions.initialView = 'listWeek';
          this.changeView('listWeek');
        }
      });

    await this.loadCalendarPlugins();
    this.loadAppointments();
  }

  private async loadCalendarPlugins(): Promise<void> {
    if (this.calendarLoaded) {
      return;
    }

    if (this.calendarLoading) {
      return;
    }

    this.calendarLoading = true;

    try {
      const [
        { default: dayGridPlugin },
        { default: timeGridPlugin },
        { default: listPlugin },
        { default: interactionPlugin },
        { default: iCalendarPlugin },
        { default: frLocale }
      ] = await Promise.all([
        import('@fullcalendar/daygrid'),
        import('@fullcalendar/timegrid'),
        import('@fullcalendar/list'),
        import('@fullcalendar/interaction'),
        import('@fullcalendar/icalendar'),
        // Sans le pack de langue, FullCalendar garde ses boutons en anglais (today, month…).
        import('@fullcalendar/core/locales/fr')
      ]);

      this.calendarOptions.plugins = [
        dayGridPlugin,
        timeGridPlugin,
        listPlugin,
        interactionPlugin,
        iCalendarPlugin
      ];
      this.calendarOptions.locales = [frLocale];

      this.calendarLoaded = true;
      this.calendarLoading = false;
    } catch (error) {
      console.error('Failed to load FullCalendar plugins:', error);
      this.calendarLoading = false;
    }
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadAppointments(): void {
    this.isLoading = true;
    const params: any = { size: 1000 };

    if (this.filterByStatus) {
      params.status = this.filterByStatus;
    }

    this.appointmentService.list(params)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (response) => {
          this.appointments = response.content;
          this.extractAvailableAssignees();
          this.updateCalendarEvents();
          this.isLoading = false;
          this.loaded = true;
        },
        error: (error) => {
          console.error('Error loading appointments:', error);
          this.notificationService.error('L’agenda n’a pas pu être chargé. Vérifiez votre connexion, puis actualisez.');
          this.isLoading = false;
        }
      });
  }

  private extractAvailableAssignees(): void {
    this.assigneeNames = new Map();
    for (const apt of this.appointments) {
      if (apt.assignedTo) this.assigneeNames.set(apt.assignedTo, assigneeLabel(apt)!);
    }
    this.availableAssignees = [...this.assigneeNames.keys()]
      .sort((a, b) => this.assigneeNames.get(a)!.localeCompare(this.assigneeNames.get(b)!, 'fr'));
  }

  setMine(mine: boolean): void {
    this.mine = mine;
    this.filterByAssignedTo = null;
    this.updateCalendarEvents();
  }

  /** Rendez-vous montrés : les miens (ou sans agent mais créés par moi), ou ceux de l'agence. */
  scoped: AppointmentResponse[] = [];

  /** Suite donnée à un rendez-vous passé : son statut change sans recharger l'agenda. */
  onOutcome(updated: AppointmentResponse): void {
    this.appointments = this.appointments.map(a => (a.id === updated.id ? { ...a, ...updated } : a));
    this.updateCalendarEvents();
  }

  public updateCalendarEvents(): void {
    let filteredAppointments = this.mine && this.myId ? this.appointments.filter(a => isMine(a, this.myId!)) : this.appointments;
    this.scoped = filteredAppointments;

    if (this.filterByAssignedTo) {
      filteredAppointments = filteredAppointments.filter(
        apt => apt.assignedTo === this.filterByAssignedTo
      );
    }

    const events: CalendarEvent[] = filteredAppointments.map(apt => ({
      id: apt.id.toString(),
      title: this.getEventTitle(apt),
      start: apt.startTime,
      end: apt.endTime,
      extendedProps: {
        appointmentId: apt.id,
        dossierId: apt.dossierId,
        location: apt.location,
        assignedTo: apt.assignedTo,
        notes: apt.notes,
        status: apt.status
      }
    }));

    this.calendarOptions.events = events;
  }

  private getEventTitle(appointment: AppointmentResponse): string {
    return appointment.location ? `${appointmentTitle(appointment)} · ${appointment.location}` : appointmentTitle(appointment);
  }


  handleDateSelect(selectInfo: any): void {
    const calendarApi = selectInfo.view.calendar;

    const dialogRef = this.dsDialogService.open<AppointmentFormData, AppointmentFormData>(AppointmentFormDialogComponent, {
      width: '600px',
      data: {
        dossierId: 0,
        startTime: selectInfo.startStr,
        endTime: selectInfo.endStr,
        status: AppointmentStatus.SCHEDULED
      }
    });

    dialogRef.closed
      .pipe(takeUntil(this.destroy$))
      .subscribe(result => {
        if (result) {
          if (result.dossierId === 0) {
            this.notificationService.warning('Choisissez le dossier du client pour enregistrer le rendez-vous.');
            calendarApi.unselect();
            return;
          }

          this.createAppointment(result);
        }
        calendarApi.unselect();
      });
  }

  handleEventClick(clickInfo: any): void {
    const appointmentId = parseInt(clickInfo.event.id);
    const appointment = this.appointments.find(apt => apt.id === appointmentId);

    if (!appointment) {
      return;
    }

    const dialogRef = this.dsDialogService.open<AppointmentFormData, AppointmentFormData>(AppointmentFormDialogComponent, {
      width: '600px',
      data: {
        id: appointment.id,
        dossierId: appointment.dossierId,
        startTime: appointment.startTime,
        endTime: appointment.endTime,
        location: appointment.location,
        assignedTo: appointment.assignedTo,
        assignedToName: appointment.assignedToName,
        notes: appointment.notes,
        status: appointment.status
      }
    });

    dialogRef.closed
      .pipe(takeUntil(this.destroy$))
      .subscribe(result => {
        if (result) {
          this.updateAppointment(result);
        }
      });
  }

  handleEventDrop(dropInfo: any): void {
    const appointmentId = parseInt(dropInfo.event.id);
    const appointment = this.appointments.find(apt => apt.id === appointmentId);

    if (!appointment) {
      dropInfo.revert();
      return;
    }

    const newStart = dropInfo.event.start;
    const newEnd = dropInfo.event.end;

    if (!newStart || !newEnd) {
      dropInfo.revert();
      return;
    }

    const conflicts = this.detectConflicts(appointmentId, newStart, newEnd, appointment.assignedTo);

    if (conflicts.length > 0) {
      const taken = conflicts.map(c =>
        `${appointmentTitle(c)} (${this.formatTime(c.startTime)} – ${this.formatTime(c.endTime)})`
      ).join(', ');

      this.notificationService.warning(`Ce créneau est déjà pris par ${taken}. Le rendez-vous est resté à son heure.`);
      dropInfo.revert();
      return;
    }

    const oldStartTime = appointment.startTime;
    const oldEndTime = appointment.endTime;

    const optimisticUpdate = {
      ...appointment,
      startTime: newStart.toISOString(),
      endTime: newEnd.toISOString()
    };

    const index = this.appointments.findIndex(apt => apt.id === appointmentId);
    if (index !== -1) {
      this.appointments[index] = optimisticUpdate;
    }

    const updateRequest: AppointmentUpdateRequest = {
      startTime: newStart.toISOString(),
      endTime: newEnd.toISOString(),
      location: appointment.location,
      assignedTo: appointment.assignedTo,
      notes: appointment.notes,
      status: appointment.status
    };

    this.appointmentService.update(appointmentId, updateRequest)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (updated) => {
          const idx = this.appointments.findIndex(apt => apt.id === appointmentId);
          if (idx !== -1) {
            this.appointments[idx] = updated;
          }
          this.updateCalendarEvents();
          this.notificationService.success(`Rendez-vous déplacé au ${formatSlot(updated.startTime)}`);
        },
        error: (error) => {
          console.error('Error updating appointment:', error);

          if (index !== -1) {
            this.appointments[index] = {
              ...appointment,
              startTime: oldStartTime,
              endTime: oldEndTime
            };
          }

          this.updateCalendarEvents();
          this.notificationService.error('Le rendez-vous n’a pas pu être déplacé. Il est revenu à son heure : réessayez dans un instant.');
          dropInfo.revert();
        }
      });
  }


  handleEventResize(resizeInfo: EventChangeArg): void {

    const appointmentId = parseInt(resizeInfo.event.id);
    const appointment = this.appointments.find(apt => apt.id === appointmentId);

    if (!appointment) {
      resizeInfo.revert();
      return;
    }

    const newStart = resizeInfo.event.start;
    const newEnd = resizeInfo.event.end;

    if (!newStart || !newEnd) {
      resizeInfo.revert();
      return;
    }

    const conflicts = this.detectConflicts(appointmentId, newStart, newEnd, appointment.assignedTo);

    if (conflicts.length > 0) {
      this.notificationService.warning('Cette durée chevauche un autre rendez-vous. L’heure de fin n’a pas changé.');
      resizeInfo.revert();
      return;
    }

    const oldStartTime = appointment.startTime;
    const oldEndTime = appointment.endTime;

    const optimisticUpdate = {
      ...appointment,
      startTime: newStart.toISOString(),
      endTime: newEnd.toISOString()
    };

    const index = this.appointments.findIndex(apt => apt.id === appointmentId);
    if (index !== -1) {
      this.appointments[index] = optimisticUpdate;
    }

    const updateRequest: AppointmentUpdateRequest = {
      startTime: newStart.toISOString(),
      endTime: newEnd.toISOString(),
      location: appointment.location,
      assignedTo: appointment.assignedTo,
      notes: appointment.notes,
      status: appointment.status
    };

    this.appointmentService.update(appointmentId, updateRequest)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (updated) => {
          const idx = this.appointments.findIndex(apt => apt.id === appointmentId);
          if (idx !== -1) {
            this.appointments[idx] = updated;
          }
          this.updateCalendarEvents();
          this.notificationService.success('Rendez-vous enregistré');
        },
        error: (error) => {
          console.error('Error resizing appointment:', error);

          if (index !== -1) {
            this.appointments[index] = {
              ...appointment,
              startTime: oldStartTime,
              endTime: oldEndTime
            };
          }

          this.updateCalendarEvents();
          this.notificationService.error('La durée n’a pas pu être changée. Le rendez-vous a gardé son heure de fin : réessayez dans un instant.');
          resizeInfo.revert();
        }
      });
  }

  private checkConflict(appointmentId: number, start: Date, end: Date, assignedTo?: string): boolean {
    return this.detectConflicts(appointmentId, start, end, assignedTo).length > 0;
  }

  private detectConflicts(appointmentId: number, start: Date, end: Date, assignedTo?: string): AppointmentResponse[] {
    if (!assignedTo) {
      return [];
    }

    return this.appointments.filter(apt => {
      if (apt.id === appointmentId) {
        return false;
      }

      if (apt.assignedTo !== assignedTo) {
        return false;
      }

      if (apt.status === AppointmentStatus.CANCELLED) {
        return false;
      }

      const aptStart = new Date(apt.startTime);
      const aptEnd = new Date(apt.endTime);

      return (start < aptEnd && end > aptStart);
    });
  }

  private formatTime(dateString: string): string {
    return new Date(dateString).toLocaleTimeString('fr-FR', {
      hour: '2-digit',
      minute: '2-digit'
    });
  }

  createAppointment(data: AppointmentFormData): void {
    const request: AppointmentCreateRequest = {
      dossierId: data.dossierId,
      startTime: data.startTime!,
      endTime: data.endTime!,
      location: data.location,
      assignedTo: data.assignedTo,
      notes: data.notes,
      status: data.status || AppointmentStatus.SCHEDULED
    };

    this.appointmentService.create(request)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (created) => {
          this.appointments.push(created);
          this.extractAvailableAssignees();
          this.updateCalendarEvents();
          this.notificationService.success('Rendez-vous planifié');
        },
        error: (error) => {
          console.error('Error creating appointment:', error);
          this.notificationService.error('Le rendez-vous n’a pas pu être planifié. Réessayez dans un instant.');
        }
      });
  }

  updateAppointment(data: AppointmentFormData): void {
    if (!data.id) {
      return;
    }

    const request: AppointmentUpdateRequest = {
      startTime: data.startTime!,
      endTime: data.endTime!,
      location: data.location,
      assignedTo: data.assignedTo,
      notes: data.notes,
      status: data.status || AppointmentStatus.SCHEDULED
    };

    this.appointmentService.update(data.id, request)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (updated) => {
          const index = this.appointments.findIndex(apt => apt.id === data.id);
          if (index !== -1) {
            this.appointments[index] = updated;
          }
          this.extractAvailableAssignees();
          this.updateCalendarEvents();
          this.notificationService.success('Rendez-vous enregistré');
        },
        error: (error) => {
          console.error('Error updating appointment:', error);
          this.notificationService.error('Les modifications n’ont pas pu être enregistrées. Réessayez dans un instant.');
        }
      });
  }

  deleteAppointment(appointmentId: number): void {
    const appointment = this.appointments.find(apt => apt.id === appointmentId);
    const dialogRef = this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '400px',
      data: {
        title: appointment ? `Supprimer le rendez-vous du ${formatSlot(appointment.startTime)} ?` : 'Supprimer ce rendez-vous ?',
        // Vrai à ce jour : la suppression libère le créneau, aucun message ne part vers le client.
        message: 'Le client ne sera pas prévenu automatiquement. Cette action est définitive.',
        confirmLabel: 'Supprimer le rendez-vous',
        cancelLabel: 'Garder'
      }
    });

    dialogRef.closed
      .pipe(takeUntil(this.destroy$))
      .subscribe(confirmed => {
        if (confirmed) {
          this.appointmentService.delete(appointmentId)
            .pipe(takeUntil(this.destroy$))
            .subscribe({
              next: () => {
                this.appointments = this.appointments.filter(apt => apt.id !== appointmentId);
                this.extractAvailableAssignees();
                this.updateCalendarEvents();
                this.notificationService.success('Rendez-vous supprimé');
              },
              error: (error) => {
                console.error('Error deleting appointment:', error);
                this.notificationService.error('Le rendez-vous n’a pas pu être supprimé. Réessayez dans un instant.');
              }
            });
        }
      });
  }

  onFilterByAssignedToChange(assignedTo: string | null): void {
    this.filterByAssignedTo = assignedTo;
    if (assignedTo) this.mine = false;
    this.updateCalendarEvents();
  }

  onFilterByStatusChange(status: AppointmentStatus | null): void {
    this.filterByStatus = status;
    this.loadAppointments();
  }

  exportToICal(): void {
    let filteredAppointments = this.appointments;

    if (this.filterByAssignedTo) {
      filteredAppointments = filteredAppointments.filter(
        apt => apt.assignedTo === this.filterByAssignedTo
      );
    }

    if (this.filterByStatus) {
      filteredAppointments = filteredAppointments.filter(
        apt => apt.status === this.filterByStatus
      );
    }

    this.calendarSyncService.downloadICalendar(
      filteredAppointments,
      `rendez-vous_${new Date().toISOString().split('T')[0]}.ics`
    );

    this.notificationService.success('Fichier .ics téléchargé : importez-le dans Google Agenda ou Outlook.');
  }

  refreshCalendar(): void {
    this.loadAppointments();
  }

  changeView(viewType: string): void {
    this.currentView = viewType;
    const calendarApi = this.calendarComponent()?.getApi();
    if (calendarApi) {
      calendarApi.changeView(viewType);
    }
  }

  goToToday(): void {
    const calendarApi = this.calendarComponent()?.getApi();
    if (calendarApi) {
      calendarApi.today();
    }
  }

  goToPrev(): void {
    const calendarApi = this.calendarComponent()?.getApi();
    if (calendarApi) {
      calendarApi.prev();
    }
  }

  goToNext(): void {
    const calendarApi = this.calendarComponent()?.getApi();
    if (calendarApi) {
      calendarApi.next();
    }
  }
}
