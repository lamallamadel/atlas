import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { Observable, Subject, catchError, debounceTime, map, of, switchMap } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AgendaEntry,
  AppointmentApiService,
  AppointmentResponse,
  AppointmentStatus,
} from '../services/appointment-api.service';
import { AuthService } from '../services/auth.service';
import { agencyRoleOf, isManagerOrAdmin } from '../services/agency-role';
import { DossierApiService } from '../services/dossier-api.service';
import { TeamApiService, TeamMember, canPlanFor } from '../services/team-api.service';
import { WriteActionDirective } from '../directives/write-action.directive';
import { OUTSIDE_HOURS, agendaCode, agendaMessage, durationOptions, lastDay, localIso, minutesBetween } from '../utils/agenda';
import { addMinutesLocal, defaultStart } from './annonce-visit-planner.component';
import {
  DsButtonComponent,
  DsCheckboxComponent,
  DsDialogActionsComponent,
  DsDialogContentComponent,
  DsDialogHeaderComponent,
  DsInputComponent,
  DsRadioGroupComponent,
  DsSelectComponent,
  DsSelectOption,
  DsTextareaComponent,
  DsToastService,
} from '../design-system';

/** Ce que le formulaire ouvre : un rendez-vous, un créneau personnel, ou une nouvelle saisie. */
export interface AppointmentFormData {
  appointment?: AppointmentResponse;
  block?: AgendaEntry;
  /** Dossier connu (page du dossier) ; absent, le client se choisit dans le formulaire. */
  dossierId?: number;
  startTime?: string;
  endTime?: string;
}

interface Client {
  id: number;
  name: string;
  phone?: string | null;
  email?: string | null;
}

const DEFAULT_DURATION = 60;

const STATUS_LABELS: Record<string, string> = {
  SCHEDULED: 'Planifié',
  CONFIRMED: 'Confirmé',
  RESCHEDULED: 'Reporté',
  COMPLETED: 'Terminé',
  CANCELLED: 'Annulé',
  NO_SHOW: 'Client absent',
};

/**
 * Planifie ou modifie un rendez-vous, ou un créneau personnel. Le formulaire enregistre lui-même et
 * ne se ferme qu'une fois l'agenda d'accord : un refus garde la saisie. Il se ferme sur `true` quand
 * l'agenda a changé.
 */
@Component({
  selector: 'app-appointment-form-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './appointment-form-dialog.component.html',
  styleUrls: ['./appointment-form-dialog.component.css'],
  imports: [
    FormsModule,
    WriteActionDirective,
    DsButtonComponent,
    DsCheckboxComponent,
    DsDialogActionsComponent,
    DsDialogContentComponent,
    DsDialogHeaderComponent,
    DsInputComponent,
    DsRadioGroupComponent,
    DsSelectComponent,
    DsTextareaComponent,
  ],
})
export class AppointmentFormDialogComponent implements OnInit {
  readonly data = (inject<AppointmentFormData | null>(DIALOG_DATA, { optional: true }) ?? {}) as AppointmentFormData;
  private readonly dialogRef = inject<DialogRef<boolean>>(DialogRef);
  private readonly api = inject(AppointmentApiService);
  private readonly dossiers = inject(DossierApiService);
  private readonly team = inject(TeamApiService);
  private readonly auth = inject(AuthService);
  private readonly toast = inject(DsToastService);

  readonly editing = !!(this.data.appointment || this.data.block);
  readonly management = isManagerOrAdmin(this.auth);
  /** Le genre et le client ne se choisissent qu'en partant de l'agenda. */
  readonly choosesKind = !this.editing && !this.data.dossierId;
  /** Un rendez-vous passé garde son heure et son agent : seuls le résultat et les notes changent. */
  readonly past = !!this.data.appointment && new Date(this.data.appointment.startTime) < new Date();

  readonly kinds = [
    { value: 'CLIENT', label: 'Client' },
    { value: 'PERSONAL', label: 'Personnel' },
  ];
  readonly kind = signal<'CLIENT' | 'PERSONAL'>(this.data.block ? 'PERSONAL' : 'CLIENT');
  readonly personal = computed(() => this.kind() === 'PERSONAL');

  // Saisie
  readonly title = signal('');
  readonly client = signal<Client | null>(null);
  readonly query = signal('');
  readonly found = signal<Client[] | null>(null);
  readonly day = signal('');
  readonly time = signal('');
  readonly duration = signal(DEFAULT_DURATION);
  readonly endDay = signal('');
  readonly endTime = signal('');
  readonly location = signal('');
  readonly assignedTo = signal('');
  readonly notes = signal('');
  readonly status = signal<string>(AppointmentStatus.SCHEDULED);
  /** À distance : Meet ou Teams créé par l'agenda relié, ou lien tapé (SF-16). */
  readonly remote = signal(false);
  readonly meetingUrl = signal('');
  /** Inviter le client : décoché par défaut, à chaque rendez-vous (R-AGD-04). */
  readonly inviteClient = signal(false);
  /** Le client a un e-mail : sans lui, la case est grisée. */
  readonly clientEmail = signal(false);
  /** Lien donné par l'agenda (ou tapé) déjà enregistré. */
  readonly savedLink = this.data.appointment?.remote ? this.data.appointment?.meetingUrl ?? null : null;
  /** Supprimé dans l'agenda du membre : « À confirmer ». */
  readonly removedFromCalendar = !!this.data.appointment?.calendarRemovedAt;

  readonly minDay = localIso(new Date()).slice(0, 10);
  readonly maxDay = localIso(lastDay()).slice(0, 10);

  readonly durations = signal<DsSelectOption[]>([]);
  readonly statuses = signal<DsSelectOption[]>([]);
  readonly assignees = signal<DsSelectOption[]>([]);

  readonly saving = signal(false);
  readonly refusal = signal<string | null>(null);
  /** Question posée avant d'aller plus loin : horaire inhabituel, annulation, suppression. */
  readonly asking = signal<'HOURS' | 'CANCEL' | null>(null);

  /** Ce qui manque pour enregistrer : dit au clic, le bouton ne reste jamais grisé sans raison. */
  readonly missing = computed<string | null>(() => {
    if (this.personal()) {
      if (!this.title().trim()) return 'Donnez un titre à ce créneau.';
    } else if (this.choosesKind && !this.client()) {
      return this.query().trim()
        ? 'Cliquez sur le client dans la liste proposée sous son nom.'
        : 'Choisissez un client : tapez son nom ou son téléphone, puis cliquez sur lui dans la liste.';
    }
    if (!this.day() || !this.time()) return 'Choisissez une date et une heure.';
    return this.personal() && (!this.endDay() || !this.endTime()) ? 'Choisissez la fin du créneau.' : null;
  });
  readonly canSave = computed(() => !this.saving() && !this.missing());
  /** Annuler vaut pour un rendez-vous encore prévu ; supprimer, pour un créneau personnel. */
  readonly canCancel = !!this.data.block
    || (!!this.data.appointment && !this.past && this.data.appointment.status !== AppointmentStatus.CANCELLED);

  private readonly searches = new Subject<string>();

  constructor() {
    this.searches
      .pipe(
        debounceTime(250),
        switchMap(q =>
          q.length < 2
            ? of(null)
            : this.dossiers.list({ q, size: 6 }).pipe(
                map(p => p.content.map(d => ({ id: d.id, name: d.leadName?.trim() || `Dossier n° ${d.id}`, phone: d.leadPhone }))),
                catchError(() => of([] as Client[])),
              ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(list => this.found.set(list));
  }

  ngOnInit(): void {
    const a = this.data.appointment;
    const start = (a?.startTime ?? this.data.block?.startTime ?? this.data.startTime ?? defaultStart()).slice(0, 16);
    const end = (a?.endTime ?? this.data.block?.endTime ?? this.data.endTime ?? addMinutesLocal(start, DEFAULT_DURATION)).slice(0, 16);
    this.day.set(start.slice(0, 10));
    this.time.set(start.slice(11));
    this.endDay.set(end.slice(0, 10));
    this.endTime.set(end.slice(11));
    this.title.set(this.data.block?.title ?? '');
    this.location.set(a?.location ?? '');
    this.notes.set(a?.notes ?? '');
    this.status.set(a?.status ?? AppointmentStatus.SCHEDULED);
    this.assignedTo.set(a?.ownerId ?? a?.assignedTo ?? this.auth.getUserId() ?? '');
    this.remote.set(!!a?.remote);
    this.meetingUrl.set(a?.remote && a.meetingUrl ? a.meetingUrl : '');
    this.inviteClient.set(!!a?.inviteClient);
    if (a) {
      this.clientEmail.set(!!a.clientEmailKnown);
    } else if (this.data.dossierId) {
      this.dossiers.getById(this.data.dossierId, true).subscribe({
        next: d => this.clientEmail.set(!!d.leadEmail?.trim()),
        error: () => this.clientEmail.set(false),
      });
    }

    // Une durée hors de la liste (glissée dans le calendrier, ancien rendez-vous) y est ajoutée.
    const minutes = minutesBetween(start, end);
    const shown = !a && minutes > 240 ? DEFAULT_DURATION : minutes;
    this.duration.set(shown);
    this.durations.set(durationOptions(shown));
    const offered = [...new Set<string>([a?.status ?? AppointmentStatus.SCHEDULED, AppointmentStatus.SCHEDULED, AppointmentStatus.COMPLETED,
      ...(this.past ? [AppointmentStatus.NO_SHOW, AppointmentStatus.CANCELLED] : [])])];
    this.statuses.set(offered.map(s => ({ value: s, label: STATUS_LABELS[s] ?? s })));

    if (this.management) {
      this.team.members().subscribe({
        next: members => this.assignees.set(this.toOptions(members)),
        error: () => this.assignees.set(this.toOptions([])),
      });
    }
  }

  /** Un manager ne planifie pas pour l'administrateur ; personne ne suit un dossier comme comptable. */
  private toOptions(members: TeamMember[]): DsSelectOption[] {
    const me = this.auth.getUserId();
    const manager = agencyRoleOf(this.auth) === 'MANAGER';
    const options = members
      .filter(m => m.userId === me || canPlanFor(m, manager))
      .map(m => ({ value: m.userId, label: m.name }));
    const current = this.assignedTo();
    if (current && !options.some(o => o.value === current)) {
      options.push({ value: current, label: this.data.appointment?.assignedToName || (current === me ? 'Moi' : 'Agent actuel') });
    }
    return options;
  }

  search(text: string): void {
    this.query.set(text);
    this.searches.next(text.trim());
  }

  choose(c: Client | null): void {
    this.client.set(c);
    this.touched();
    this.clientEmail.set(!!c?.email?.trim());
    if (!c?.email?.trim()) this.inviteClient.set(false);
    this.query.set('');
    this.found.set(null);
  }

  /** La saisie a changé : le refus précédent ne vaut plus. */
  touched(): void {
    this.refusal.set(null);
    this.asking.set(null);
  }

  close(): void {
    this.dialogRef.close();
  }

  save(confirmOutsideHours = false): void {
    if (this.saving()) return;
    const missing = this.missing();
    if (missing) {
      this.asking.set(null);
      this.refusal.set(missing);
      return;
    }
    const start = `${this.day()}T${this.time()}`;
    if (this.personal()) {
      const body = { title: this.title().trim(), startTime: `${start}:00`, endTime: `${this.endDay()}T${this.endTime()}:00` };
      const id = this.data.block?.blockId;
      this.run(id ? this.api.updateBlock(id, body) : this.api.createBlock(body), id ? 'Créneau personnel enregistré' : 'Créneau personnel ajouté');
      return;
    }
    const common = {
      location: this.location().trim(),
      notes: this.notes().trim(),
      ...(confirmOutsideHours ? { confirmOutsideHours } : {}),
      ...this.remoteFields(),
    };
    const a = this.data.appointment;
    // Seule la direction choisit l'agent ; sinon le serveur garde ou prend la personne connectée.
    const owner = this.management && this.assignedTo() && this.assignedTo() !== a?.ownerId ? { assignedTo: this.assignedTo() } : {};
    const when = { startTime: `${start}:00`, endTime: `${addMinutesLocal(start, this.duration())}:00` };
    if (a) {
      this.run(
        this.api.update(a.id, { ...(this.past ? {} : { ...when, ...owner }), ...common, status: this.status() as AppointmentStatus }),
        'Rendez-vous enregistré',
      );
    } else {
      const dossierId = this.data.dossierId ?? this.client()!.id;
      this.run(this.api.create({ dossierId, ...when, ...owner, ...common }), 'Rendez-vous planifié');
    }
  }

  /** À distance et invitation ; un lien vide laisse l'agenda relié en créer un. */
  private remoteFields(): { remote: boolean; meetingUrl?: string; inviteClient: boolean } {
    const invite = this.inviteClient() && this.clientEmail();
    if (!this.remote()) return { remote: false, inviteClient: invite };
    return { remote: true, meetingUrl: this.meetingUrl().trim(), inviteClient: invite };
  }

  /** Supprimé dans l'agenda : l'agent le garde tel quel, il revient dans son agenda. */
  keep(): void {
    this.run(this.api.update(this.data.appointment!.id, {}), 'Rendez-vous gardé : il revient dans votre agenda');
  }

  /** Copie le lien de visioconférence. */
  copyLink(url: string): void {
    navigator.clipboard?.writeText(url).then(
      () => this.toast.success('Lien copié'),
      () => this.toast.error('Copie impossible : sélectionnez le lien à la main.'),
    );
  }

  /** Après confirmation : le rendez-vous est annulé, ou le créneau personnel supprimé. */
  cancel(): void {
    const block = this.data.block?.blockId;
    if (block) this.run(this.api.deleteBlock(block), 'Créneau personnel supprimé');
    else this.run(this.api.update(this.data.appointment!.id, { status: AppointmentStatus.CANCELLED }), 'Rendez-vous annulé');
  }

  private run(call: Observable<unknown>, done: string): void {
    this.saving.set(true);
    this.touched();
    call.subscribe({
      next: () => {
        this.toast.success(done);
        this.dialogRef.close(true);
      },
      error: (e: HttpErrorResponse) => {
        this.saving.set(false);
        if (this.management && agendaCode(e) === OUTSIDE_HOURS) this.asking.set('HOURS');
        else this.refusal.set(agendaMessage(e, 'L’agenda n’a pas pu être enregistré. Réessayez dans un instant.'));
      },
    });
  }
}
