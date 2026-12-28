import { inject, Component, OnInit, OnDestroy, viewChild } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';

import { FullCalendarModule } from '@fullcalendar/angular';
import type { DateSelectArg, DatesSetArg, EventApi, EventClickArg, EventInput } from '@fullcalendar/core';

import { HttpErrorResponse } from '@angular/common/http';
import { AgendaEntry, AppointmentApiService, AppointmentResponse, AppointmentStatus } from '../services/appointment-api.service';
import { CalendarSyncService } from '../services/calendar-sync.service';
import { AppointmentOutcomesComponent } from './appointment-outcomes.component';
import { AuthService } from '../services/auth.service';
import { isManagerOrAdmin } from '../services/agency-role';
import { OUTSIDE_HOURS, agendaCode, agendaMessage, lastDay, localIso } from '../utils/agenda';
import { WriteActionDirective } from '../directives/write-action.directive';
import { AppointmentFormDialogComponent, AppointmentFormData } from './appointment-form-dialog.component';
import { Observable, Subject, takeUntil } from 'rxjs';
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
import { appointmentTitle, formatSlot, isMine } from '../utils/appointment-labels';
import { CalendarListViewComponent } from './calendar-list-view.component';
import { DsSkeletonComponent } from '../design-system/primitives/ds-skeleton/ds-skeleton.component';

/** Icônes de la barre FullCalendar : décoratives (le bouton porte le nom). */
export function hideToolbarIcons(root: HTMLElement | undefined): void {
  setTimeout(() => {
    root?.querySelectorAll('.fc-icon').forEach(icon => {
      icon.removeAttribute('role');
      icon.setAttribute('aria-hidden', 'true');
    });
  });
}

/** Lundi de la semaine en cours et lundi suivant : la période ouverte avant que le calendrier ne la donne. */
function thisWeek(): { from: string; to: string } {
  const now = new Date();
  const monday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - ((now.getDay() + 6) % 7));
  return { from: localIso(monday), to: localIso(new Date(monday.getFullYear(), monday.getMonth(), monday.getDate() + 7)) };
}

const LOOKS: Partial<Record<AgendaEntry['kind'], string>> = {
  BUSY: 'fc-event-busy', PERSONAL: 'fc-event-personal', MEETING: 'fc-event-meeting', ABSENCE: 'fc-event-absence',
};

/** Classe CSS du statut d'un rendez-vous dans l'agenda (couleur, ✓ ou barré). */
export function statusClass(status: AppointmentStatus | undefined): string {
  switch (status) {
    case AppointmentStatus.COMPLETED: return 'fc-event-completed';
    case AppointmentStatus.NO_SHOW:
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
      WriteActionDirective,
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
    datesSet: (arg: DatesSetArg) => {
      hideToolbarIcons((arg.view.calendar as unknown as { el?: HTMLElement }).el);
      this.showPeriod(arg.start, arg.end);
    },
    firstDay: 1,
    slotMinTime: '07:00:00',
    slotMaxTime: '21:00:00',
    slotDuration: '00:30:00',
    snapDuration: '00:15:00',
    allDaySlot: false,
    // « Toute la journée » ne tient pas dans la colonne des heures.
    allDayText: 'Jour',
    height: 'auto',
    editable: true,
    selectable: true,
    selectMirror: true,
    dayMaxEvents: true,
    weekends: true,
    nowIndicator: true,
    // Le serveur décide ; ici on évite seulement de proposer un créneau déjà pris par la même personne.
    selectAllow: (span: { start: Date; end: Date }) => span.end > new Date() && localIso(span.start).slice(0, 10) <= localIso(lastDay()).slice(0, 10),
    selectOverlap: (e: EventApi) => this.management || e.extendedProps['userId'] !== this.myId || !this.takesTime(e),
    eventOverlap: (still: EventApi, moving: EventApi | null) => still.extendedProps['userId'] !== moving?.extendedProps['userId'] || !this.takesTime(still),
    businessHours: {
      daysOfWeek: [1, 2, 3, 4, 5, 6],
      startTime: '09:00',
      endTime: '19:00'
    },
    eventClick: this.handleEventClick.bind(this),
    eventDrop: this.move.bind(this),
    eventResize: this.move.bind(this),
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
    eventClassNames: (arg: any) => ['fc-event-custom', arg.event.extendedProps['look']]
  };

  /** Lignes de l'agenda pour la période affichée. */
  entries: AgendaEntry[] = [];
  private period = thisWeek();
  /** Rendez-vous passés encore sans suite, quelle que soit la période affichée. */
  private past: AppointmentResponse[] = [];
  isLoading = false;
  /** Après le premier chargement, le calendrier reste affiché : filtrer ne ramène pas à la semaine en cours. */
  loaded = false;
  filterByAssignedTo: string | null = null;
  /** L'agenda s'ouvre sur les rendez-vous de la personne connectée ; un clic montre ceux de l'agence. */
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly myId = this.auth.getUserId();
  readonly management = isManagerOrAdmin(this.auth);
  mine = !!this.myId;
  filterByStatus: AppointmentStatus | null = null;
  availableAssignees: string[] = [];

  readonly statusFilters: DsFilterOption[] = [
    { value: '', label: 'Tous' },
    { value: AppointmentStatus.SCHEDULED, label: 'Planifiés' },
    { value: AppointmentStatus.COMPLETED, label: 'Terminés' },
    { value: AppointmentStatus.CANCELLED, label: 'Annulés' },
    { value: AppointmentStatus.NO_SHOW, label: 'Client absent' }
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
    this.loadPast();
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

  /** Le calendrier change de semaine, de jour ou de mois : l'agenda suit. */
  private showPeriod(start: Date, end: Date): void {
    const next = { from: localIso(start), to: localIso(end) };
    if (next.from === this.period.from && next.to === this.period.to) return;
    this.period = next;
    this.loadAppointments();
  }

  loadAppointments(): void {
    this.isLoading = true;
    const asked = this.period;
    this.appointmentService.agenda(asked.from, asked.to)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: entries => {
          // Une réponse en retard ne remplace pas la période affichée depuis.
          if (asked !== this.period) return;
          this.entries = entries;
          this.extractAvailableAssignees();
          this.updateCalendarEvents();
          this.isLoading = false;
          this.loaded = true;
        },
        error: () => {
          if (asked !== this.period) return;
          this.notificationService.error('L’agenda n’a pas pu être chargé. Vérifiez votre connexion, puis actualisez.');
          this.isLoading = false;
          this.loaded = true;
        }
      });
  }

  private loadPast(): void {
    this.appointmentService.list({ to: localIso(new Date()), size: 200, sort: 'startTime,desc' })
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: page => {
          this.past = page.content.filter(a => a.editable !== false);
          this.updateScope();
        },
        error: () => undefined
      });
  }

  private extractAvailableAssignees(): void {
    this.assigneeNames = new Map();
    for (const e of this.entries) {
      if (e.userId) this.assigneeNames.set(e.userId, e.userName || 'Membre');
    }
    this.availableAssignees = [...this.assigneeNames.keys()]
      .sort((a, b) => this.assigneeNames.get(a)!.localeCompare(this.assigneeNames.get(b)!, 'fr'));
  }

  setMine(mine: boolean): void {
    this.mine = mine;
    this.filterByAssignedTo = null;
    this.updateCalendarEvents();
    this.updateScope();
  }

  /** Rendez-vous passés à compléter : les miens, ou tous ceux que je peux changer. */
  scoped: AppointmentResponse[] = [];

  private updateScope(): void {
    this.scoped = this.mine && this.myId ? this.past.filter(a => isMine(a, this.myId!)) : this.past;
  }

  /** Suite donnée à un rendez-vous passé. */
  onOutcome(updated: AppointmentResponse): void {
    this.past = this.past.map(a => (a.id === updated.id ? { ...a, ...updated } : a));
    this.updateScope();
    this.loadAppointments();
  }

  updateCalendarEvents(): void {
    const shown = this.entries
      .filter(e => !this.mine || !this.myId || e.userId === this.myId)
      .filter(e => !this.filterByAssignedTo || e.userId === this.filterByAssignedTo)
      .filter(e => !this.filterByStatus || e.appointment?.status === this.filterByStatus)
      // Une réunion par participant : une seule à l'écran, la mienne si j'y suis.
      .filter((e, _, all) => e.kind !== 'MEETING' || e === (all.find(o => o.meetingId === e.meetingId && o.userId === this.myId) ?? all.find(o => o.meetingId === e.meetingId)));
    this.kinds = new Set(shown.map(e => e.kind));
    // Le bandeau des journées entières n'apparaît que s'il a quelque chose à dire.
    this.calendarOptions.allDaySlot = this.kinds.has('ABSENCE');
    this.calendarOptions.events = shown.map((e, i) => this.toEvent(e, i));
  }

  /** Sortes de lignes affichées, pour la légende. */
  kinds = new Set<AgendaEntry['kind']>();

  private toEvent(e: AgendaEntry, index: number): EventInput {
    const a = e.appointment;
    const changeable = e.kind === 'PERSONAL' || (!!a && a.editable !== false);
    const ended = new Date(e.kind === 'PERSONAL' ? e.endTime : e.startTime) < new Date();
    return {
      id: a ? `a${a.id}` : e.blockId ? `p${e.blockId}` : e.meetingId ? `m${e.meetingId}` : `b${index}`,
      title: this.titleOf(e),
      ...(e.kind === 'ABSENCE'
        ? { allDay: true, start: e.startTime.slice(0, 10), end: e.endTime.slice(0, 10) }
        : { start: e.startTime, end: e.endTime }),
      // Un rendez-vous passé garde son heure ; l'heure d'un collègue ne se déplace pas.
      editable: changeable && !ended && a?.status !== AppointmentStatus.CANCELLED,
      extendedProps: {
        entry: e,
        userId: e.userId,
        look: LOOKS[e.kind] ?? statusClass(a?.status),
      },
    };
  }

  private titleOf(e: AgendaEntry): string {
    const who = !this.mine && e.userId !== this.myId ? e.userName : null;
    if (e.kind === 'BUSY') return who ? `Occupé · ${who}` : 'Occupé';
    if (e.kind === 'ABSENCE') return who ? `Absent · ${who}` : 'Absent';
    if (e.kind === 'MEETING') return e.title!;
    if (e.kind === 'PERSONAL') return e.title ?? 'Personnel';
    return [appointmentTitle(e.appointment!), who, e.appointment!.location].filter(Boolean).join(' · ');
  }

  /** Un rendez-vous annulé libère son créneau. */
  private takesTime(event: EventApi): boolean {
    return (event.extendedProps['entry'] as AgendaEntry | undefined)?.appointment?.status !== AppointmentStatus.CANCELLED;
  }

  newAppointment(): void {
    this.openForm({});
  }

  handleDateSelect(info: DateSelectArg): void {
    // Vue mois : la sélection n'a pas d'heure, le formulaire propose l'ouverture.
    const data = info.allDay ? { startTime: `${info.startStr.slice(0, 10)}T09:00` } : { startTime: localIso(info.start), endTime: localIso(info.end) };
    if (info.allDay) Object.assign(data, { endTime: `${info.startStr.slice(0, 10)}T10:00` });
    this.openForm(data);
    info.view.calendar.unselect();
  }

  handleEventClick(info: EventClickArg): void {
    const e = info.event.extendedProps['entry'] as AgendaEntry;
    if (e.kind === 'MEETING') {
      void this.router.navigate(['/pro/reunions', e.meetingId]);
      return;
    }
    if (e.kind === 'BUSY' || e.kind === 'ABSENCE' || e.appointment?.editable === false) return;
    this.openForm(e.appointment ? { appointment: e.appointment } : { block: e });
  }

  private openForm(data: AppointmentFormData): void {
    this.dsDialogService.open<boolean>(AppointmentFormDialogComponent, { width: '600px', data }).closed
      .pipe(takeUntil(this.destroy$))
      .subscribe(changed => {
        if (changed) this.loadAppointments();
      });
  }

  /** Glissé ou étiré : le serveur accepte, ou le rendez-vous revient à son heure avec la raison. */
  move(info: { event: EventApi; revert: () => void }, confirmOutsideHours = false): void {
    const e = info.event.extendedProps['entry'] as AgendaEntry;
    const { start, end } = info.event;
    if (!start || !end) {
      info.revert();
      return;
    }
    const when = { startTime: localIso(start), endTime: localIso(end) };
    const call: Observable<unknown> = e.appointment
      ? this.appointmentService.update(e.appointment.id, { ...when, ...(confirmOutsideHours ? { confirmOutsideHours } : {}) })
      : this.appointmentService.updateBlock(e.blockId!, { title: e.title ?? '', ...when });
    call.pipe(takeUntil(this.destroy$)).subscribe({
      next: () => {
        this.notificationService.success(`${e.appointment ? 'Rendez-vous' : 'Créneau'} enregistré : ${formatSlot(when.startTime)}`);
        this.loadAppointments();
      },
      error: (err: HttpErrorResponse) => {
        if (this.management && !confirmOutsideHours && agendaCode(err) === OUTSIDE_HOURS) {
          this.confirmHours(info);
          return;
        }
        info.revert();
        this.notificationService.error(agendaMessage(err, 'Le changement n’a pas pu être enregistré. Réessayez dans un instant.'));
      }
    });
  }

  private confirmHours(info: { event: EventApi; revert: () => void }): void {
    this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '400px',
      data: {
        title: 'Garder cet horaire ?',
        message: 'Il sort des heures de l’agence (lundi au samedi, 9 h à 19 h).',
        confirmLabel: 'Garder cet horaire',
        cancelLabel: 'Revenir',
        icon: 'clock',
      }
    }).closed.pipe(takeUntil(this.destroy$)).subscribe(yes => {
      if (yes) this.move(info, true);
      else info.revert();
    });
  }

  onFilterByAssignedToChange(assignedTo: string | null): void {
    this.filterByAssignedTo = assignedTo;
    if (assignedTo) this.mine = false;
    this.updateCalendarEvents();
    this.updateScope();
  }

  onFilterByStatusChange(status: AppointmentStatus | null): void {
    this.filterByStatus = status;
    this.updateCalendarEvents();
  }

  /** Tous les rendez-vous lisibles en entier, au-delà de la période affichée ; jamais une heure « Occupé ». */
  exportToICal(): void {
    this.appointmentService.list({ size: 1000, ...(this.filterByStatus ? { status: this.filterByStatus } : {}) })
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: page => {
          const who = this.filterByAssignedTo ?? (this.mine ? this.myId : null);
          this.calendarSyncService.downloadICalendar(
            who ? page.content.filter(a => isMine(a, who)) : page.content,
            `rendez-vous_${localIso(new Date()).slice(0, 10)}.ics`
          );
          this.notificationService.success('Fichier .ics téléchargé : importez-le dans Google Agenda ou Outlook.');
        },
        error: () => this.notificationService.error('L’export n’a pas pu être préparé. Réessayez dans un instant.')
      });
  }

  refreshCalendar(): void {
    this.loadAppointments();
    this.loadPast();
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
