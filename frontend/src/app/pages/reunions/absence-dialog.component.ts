import { DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsSelectComponent, DsSelectOption, DsToastService,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { agencyRoleOf, isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { AbsenceCreated, AbsenceReason, MeetingsApiService } from '../../services/meetings-api.service';
import { TeamApiService, canPlanFor } from '../../services/team-api.service';
import { localIso } from '../../utils/agenda';
import { ABSENCE_REASONS, meetingDay, meetingMessage } from '../../utils/meeting-view';

/** Déclare une absence, puis montre ce qui était prévu ces jours-là : Atlas n'annule rien. */
@Component({
  selector: 'app-absence-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, WriteActionDirective, DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsSelectComponent],
  template: `
    <ds-dialog-header (close)="close()"><span>{{ done() ? 'Absence déclarée' : 'Déclarer une absence' }}</span></ds-dialog-header>
    <ds-dialog-content>
      @if (done(); as d) {
        <div class="ad" role="status">
          <p>Atlas n’a rien annulé. Voici ce qui reste à déplacer ou à décliner :</p>
          @if (d.appointments.length) {
            <h3>Rendez-vous</h3>
            <ul>@for (a of d.appointments; track a.id) { <li><strong>{{ day(a.start) }} à {{ a.start.slice(11, 16) }}</strong> · {{ a.title || 'Rendez-vous client' }}</li> }</ul>
          }
          @if (d.meetings.length) {
            <h3>Réunions</h3>
            <ul>@for (m of d.meetings; track $index) { <li><strong>{{ day(m.start) }} à {{ m.start.slice(11, 16) }}</strong> · {{ m.title || 'Réunion' }}</li> }</ul>
          }
        </div>
      } @else {
        <form class="ds-form-stack ad" (ngSubmit)="save()" (input)="refusal.set(null)" (change)="refusal.set(null)">
          @if (management) { <ds-select label="Personne" name="ad-person" prefixIcon="user" [options]="people()" [ngModel]="person()" (ngModelChange)="person.set($event)"></ds-select> }
          <div class="ad-days">
            <div class="ds-field">
              <label class="ds-field__label" for="ad-start">Premier jour</label>
              <div class="ds-field__wrap"><input id="ad-start" class="ds-field__input" type="date" name="ad-start" required [ngModel]="start()" (ngModelChange)="from($event)" /></div>
            </div>
            <div class="ds-field">
              <label class="ds-field__label" for="ad-end">Dernier jour</label>
              <div class="ds-field__wrap"><input id="ad-end" class="ds-field__input" type="date" name="ad-end" required [min]="start()" [ngModel]="end()" (ngModelChange)="end.set($event)" /></div>
            </div>
          </div>
          <ds-select label="Motif" name="ad-reason" [options]="reasons" [ngModel]="reason()" (ngModelChange)="reason.set($event)"></ds-select>
          <p class="ad-hint">Les collègues lisent seulement «\u00a0Absent\u00a0». Seules la personne concernée et la direction lisent le motif.</p>
          @if (refusal(); as why) { <p class="ad-alert" role="alert">{{ why }}</p> }
          <button type="submit" hidden></button>
        </form>
      }
    </ds-dialog-content>
    <ds-dialog-actions align="end">
      <ds-button [variant]="done() ? 'marine' : 'ghost'" [disabled]="saving()" (dsClick)="close()">Fermer</ds-button>
      @if (!done()) { <ds-button appWriteAction variant="marine" [loading]="saving()" [disabled]="saving()" (dsClick)="save()">Déclarer</ds-button> }
    </ds-dialog-actions>
  `,
  styles: [`
    .ad p { margin: 0; }
    .ad [hidden] { display: none; }
    .ad h3 { margin: var(--ds-space-4) 0 var(--ds-space-2); font-size: 14px; font-weight: 600; }
    .ad ul { margin: 0; padding-inline-start: 20px; }
    .ad li { padding: 4px 0; overflow-wrap: anywhere; }
    .ad-days { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--ds-space-3); }
    .ad-hint { font-size: 13px; color: var(--ds-text-muted); }
    .ad-alert { padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-error-hl); color: var(--ds-error); }
  `],
})
export class AbsenceDialogComponent {
  private readonly dialogRef = inject<DialogRef<boolean>>(DialogRef);
  private readonly api = inject(MeetingsApiService);
  private readonly toasts = inject(DsToastService);
  private readonly auth = inject(AuthService);
  private readonly me = this.auth.getUserId() ?? '';
  readonly management = isManagerOrAdmin(this.auth);

  readonly people = signal<DsSelectOption[]>([{ value: this.me, label: 'Moi' }]);
  readonly person = signal(this.me);
  readonly start = signal(localIso(new Date()).slice(0, 10));
  readonly end = signal(this.start());
  readonly reason = signal<AbsenceReason>('LEAVE');
  readonly reasons = Object.entries(ABSENCE_REASONS).map(([value, label]) => ({ value, label }));
  readonly saving = signal(false);
  readonly refusal = signal<string | null>(null);
  /** Enregistrée, avec quelque chose à déplacer. */
  readonly done = signal<AbsenceCreated | null>(null);
  readonly day = meetingDay;

  constructor() {
    if (!this.management) return;
    const manager = agencyRoleOf(this.auth) === 'MANAGER';
    inject(TeamApiService).members().subscribe({
      next: (team) => this.people.set(team.filter((m) => m.userId === this.me || canPlanFor(m, manager)).map((m) => ({ value: m.userId, label: m.name }))),
      error: () => undefined,
    });
  }

  /** La fin suit le début quand elle passerait avant lui. */
  from(day: string): void {
    this.start.set(day);
    if (this.end() < day) this.end.set(day);
  }

  close(): void { this.dialogRef.close(this.done() ? true : undefined); }

  save(): void {
    if (this.saving()) return;
    const missing = !this.start() || !this.end() ? 'Choisissez le premier et le dernier jour.' : this.end() < this.start() ? 'La fin doit suivre le début.' : null;
    this.refusal.set(missing);
    if (missing) return;
    this.saving.set(true);
    this.dialogRef.disableClose = true;
    this.api.declareAbsence({ userId: this.person(), startDate: this.start(), endDate: this.end(), reason: this.reason() }).subscribe({
      next: (d) => {
        this.saving.set(false);
        this.dialogRef.disableClose = false;
        this.toasts.success('Absence déclarée');
        if (d.appointments.length || d.meetings.length) this.done.set(d);
        else this.dialogRef.close(true);
      },
      error: (e: HttpErrorResponse) => {
        this.saving.set(false);
        this.dialogRef.disableClose = false;
        this.refusal.set(meetingMessage(e, 'L’absence n’a pas pu être enregistrée. Réessayez dans un instant.'));
      },
    });
  }
}
