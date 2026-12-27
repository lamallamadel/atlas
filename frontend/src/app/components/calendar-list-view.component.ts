import { Component, OnChanges, OnDestroy, OnInit, SimpleChanges, input, output } from '@angular/core';
import { AppointmentApiService, AppointmentResponse, AppointmentStatus } from '../services/appointment-api.service';
import { Subject, takeUntil } from 'rxjs';
import { NotificationService } from '../services/notification.service';
import { DsDialogService } from '../design-system';
import { AppointmentFormDialogComponent, AppointmentFormData } from './appointment-form-dialog.component';
import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';
import { DsSkeletonComponent } from '../design-system/primitives/ds-skeleton/ds-skeleton.component';
import { DsEmptyStateComponent } from '../design-system/primitives/ds-empty-state/ds-empty-state.component';
import { DsBadgeComponent, DsBadgeStatus } from '../design-system/primitives/ds-badge/ds-badge.component';
import { DsIconComponent } from '../design-system/icons/ds-icon.component';
import { appointmentTitle, assigneeLabel, isMine } from '../utils/appointment-labels';

interface AppointmentGroup {
  date: Date;
  dateLabel: string;
  appointments: AppointmentResponse[];
}

@Component({
    selector: 'app-calendar-list-view',
    templateUrl: './calendar-list-view.component.html',
    styleUrls: ['./calendar-list-view.component.css'],
    imports: [
      DsSkeletonComponent,
      DsEmptyStateComponent,
      DsBadgeComponent,
      DsIconComponent,
    ],
})
export class CalendarListViewComponent implements OnInit, OnChanges, OnDestroy {
  readonly filterByAssignedTo = input<string | null>(null);
  readonly filterByStatus = input<AppointmentStatus | null>(null);
  /** Seulement les rendez-vous de cette personne ; null : toute l'agence. */
  readonly onlyUser = input<string | null>(null);
  readonly startDate = input<Date>();
  readonly endDate = input<Date>();
  
  readonly appointmentClick = output<AppointmentResponse>();
  readonly appointmentUpdated = output<AppointmentResponse>();
  readonly appointmentDeleted = output<number>();

  private destroy$ = new Subject<void>();
  
  appointments: AppointmentResponse[] = [];
  groupedAppointments: AppointmentGroup[] = [];
  isLoading = false;
  isMobile = false;
  expandedGroups = new Set<string>();

  readonly statusLabels: Record<string, string> = {
    [AppointmentStatus.SCHEDULED]: 'Planifié',
    [AppointmentStatus.COMPLETED]: 'Terminé',
    [AppointmentStatus.CANCELLED]: 'Annulé',
    CONFIRMED: 'Confirmé',
    RESCHEDULED: 'Reporté'
  };

  constructor(
    private appointmentService: AppointmentApiService,
    private notificationService: NotificationService,
    private dialog: DsDialogService,
    private breakpointObserver: BreakpointObserver
  ) {}

  ngOnInit(): void {
    this.breakpointObserver
      .observe([Breakpoints.Handset])
      .pipe(takeUntil(this.destroy$))
      .subscribe(result => {
        this.isMobile = result.matches;
      });

    this.loadAppointments();
  }

  /** Un filtre de l'agenda a changé : la liste est relue. */
  ngOnChanges(changes: SimpleChanges): void {
    if (Object.values(changes).some(c => !c.firstChange)) this.loadAppointments();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadAppointments(): void {
    this.isLoading = true;
    const params: any = { 
      size: 1000,
      sort: 'startTime,asc'
    };
    
    const filterByStatus = this.filterByStatus();
    if (filterByStatus) {
      params.status = filterByStatus;
    }

    const filterByAssignedTo = this.filterByAssignedTo();
    if (filterByAssignedTo) {
      params.assignedTo = filterByAssignedTo;
    }

    const startDate = this.startDate();
    if (startDate) {
      params.startTimeFrom = startDate.toISOString();
    }

    const endDate = this.endDate();
    if (endDate) {
      params.startTimeTo = endDate.toISOString();
    }

    this.appointmentService.list(params)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (response) => {
          const user = this.onlyUser();
          this.appointments = user ? response.content.filter(a => isMine(a, user)) : response.content;
          this.groupAppointmentsByDate();
          this.isLoading = false;
        },
        error: (error) => {
          console.error('Error loading appointments:', error);
          this.notificationService.error('L’agenda n’a pas pu être chargé. Vérifiez votre connexion, puis actualisez.');
          this.isLoading = false;
        }
      });
  }

  private groupAppointmentsByDate(): void {
    const groups = new Map<string, AppointmentResponse[]>();

    this.appointments.forEach(apt => {
      const date = new Date(apt.startTime);
      date.setHours(0, 0, 0, 0);
      const dateKey = date.toISOString();

      if (!groups.has(dateKey)) {
        groups.set(dateKey, []);
      }
      groups.get(dateKey)!.push(apt);
    });

    this.groupedAppointments = Array.from(groups.entries())
      .map(([dateKey, appointments]) => {
        const date = new Date(dateKey);
        return {
          date,
          dateLabel: this.formatDateLabel(date),
          appointments: appointments.sort((a, b) => 
            new Date(a.startTime).getTime() - new Date(b.startTime).getTime()
          )
        };
      })
      .sort((a, b) => a.date.getTime() - b.date.getTime());

    this.groupedAppointments.forEach(group => {
      this.expandedGroups.add(group.dateLabel);
    });
  }

  private formatDateLabel(date: Date): string {
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    
    const tomorrow = new Date(today);
    tomorrow.setDate(tomorrow.getDate() + 1);

    const yesterday = new Date(today);
    yesterday.setDate(yesterday.getDate() - 1);

    const dateOnly = new Date(date);
    dateOnly.setHours(0, 0, 0, 0);

    if (dateOnly.getTime() === today.getTime()) {
      return "Aujourd'hui";
    } else if (dateOnly.getTime() === tomorrow.getTime()) {
      return 'Demain';
    } else if (dateOnly.getTime() === yesterday.getTime()) {
      return 'Hier';
    } else {
      return date.toLocaleDateString('fr-FR', { 
        weekday: 'long', 
        year: 'numeric', 
        month: 'long', 
        day: 'numeric' 
      });
    }
  }

  formatTime(dateString: string): string {
    const date = new Date(dateString);
    return date.toLocaleTimeString('fr-FR', { 
      hour: '2-digit', 
      minute: '2-digit' 
    });
  }

  getDuration(start: string, end: string): string {
    const startDate = new Date(start);
    const endDate = new Date(end);
    const durationMs = endDate.getTime() - startDate.getTime();
    const durationMinutes = Math.floor(durationMs / 60000);
    
    if (durationMinutes < 60) {
      return `${durationMinutes} min`;
    } else {
      const hours = Math.floor(durationMinutes / 60);
      const minutes = durationMinutes % 60;
      return minutes > 0 ? `${hours}h ${minutes}min` : `${hours}h`;
    }
  }

  getStatusLabel(status: AppointmentStatus): string {
    return this.statusLabels[status] || status;
  }

  getAppointmentBadgeStatus(status: AppointmentStatus): DsBadgeStatus {
    switch (status) {
      case AppointmentStatus.COMPLETED:
        return 'success';
      case AppointmentStatus.CANCELLED:
        return 'archived';
      case AppointmentStatus.SCHEDULED:
      default:
        return 'rdv';
    }
  }

  appointmentStatusClass(status: AppointmentStatus): string {
    return String(status).toLowerCase();
  }

  toggleGroup(dateLabel: string): void {
    if (this.expandedGroups.has(dateLabel)) {
      this.expandedGroups.delete(dateLabel);
    } else {
      this.expandedGroups.add(dateLabel);
    }
  }

  isGroupExpanded(dateLabel: string): boolean {
    return this.expandedGroups.has(dateLabel);
  }

  onAppointmentClick(appointment: AppointmentResponse): void {
    this.appointmentClick.emit(appointment);
    
    if (this.isMobile) {
      this.openAppointmentDetails(appointment);
    }
  }

  openAppointmentDetails(appointment: AppointmentResponse): void {
    const dialogRef = this.dialog.open(AppointmentFormDialogComponent, {
      width: this.isMobile ? '95vw' : '600px',
      maxWidth: this.isMobile ? '95vw' : '600px',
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
      } as AppointmentFormData
    });

    dialogRef.closed
      .pipe(takeUntil(this.destroy$))
      .subscribe(result => {
        if (result) {
          this.appointmentUpdated.emit(result);
          this.loadAppointments();
        }
      });
  }

  getAppointmentTitle(appointment: AppointmentResponse): string {
    const agent = assigneeLabel(appointment);
    return agent ? `${appointmentTitle(appointment)} · ${agent}` : appointmentTitle(appointment);
  }

  refresh(): void {
    this.loadAppointments();
  }

  get totalAppointments(): number {
    return this.appointments.length;
  }

  get upcomingAppointments(): number {
    const now = new Date();
    return this.appointments.filter(apt => 
      new Date(apt.startTime) > now && 
      apt.status === AppointmentStatus.SCHEDULED
    ).length;
  }

  trackByGroup(index: number, group: AppointmentGroup): string {
    return group.dateLabel;
  }

  trackByAppointment(index: number, appointment: AppointmentResponse): number {
    return appointment.id;
  }
}
