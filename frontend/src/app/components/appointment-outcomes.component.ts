import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent, DsInputComponent, DsToastService } from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { AppointmentApiService, AppointmentResponse, AppointmentStatus } from '../services/appointment-api.service';
import { agendaMessage } from '../utils/agenda';
import { appointmentTitle, formatSlot } from '../utils/appointment-labels';

/** Rendez-vous montrés à la fois : les plus récents d'abord. */
const SHOWN = 3;

/** Rendez-vous terminés dont personne n'a dit s'ils ont eu lieu, le plus récent d'abord. */
export function withoutOutcome(list: AppointmentResponse[], now = new Date()): AppointmentResponse[] {
  return list
    .filter(a => a.status !== AppointmentStatus.COMPLETED && a.status !== AppointmentStatus.CANCELLED
      && a.status !== AppointmentStatus.NO_SHOW && new Date(a.endTime) < now)
    .sort((a, b) => b.startTime.localeCompare(a.startTime));
}

/** « Comment ça s'est passé ? » : un rendez-vous passé reçoit sa suite au lieu de rester « Planifié ». */
@Component({
  selector: 'app-appointment-outcomes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, DsInputComponent, FormsModule, RouterLink, WriteActionDirective],
  template: `
    @if (waiting().length) {
      <ds-card elevation="xs" [pad]="true">
        <section aria-labelledby="ao-title" data-testid="appointment-outcomes">
          <h2 class="ao-title" id="ao-title">Comment ça s’est passé ?</h2>
          <p class="ao-muted">{{ waiting().length > 1 ? waiting().length + ' rendez-vous passés attendent leur suite.' : 'Un rendez-vous passé attend sa suite.' }}</p>
          <ul class="ao-list">
            @for (a of shown(); track a.id) {
              <li class="ao-item">
                <div class="ao-who">
                  <a [routerLink]="['/pro/dossiers', a.dossierId]">{{ title(a) }}</a>
                  <span class="ao-muted">{{ slot(a.startTime) }}@if (a.location) { · {{ a.location }} }</span>
                </div>
                <ds-input class="ao-note" [label]="'Compte rendu (facultatif)'" [name]="'note-' + a.id"
                          [ngModel]="notes()[a.id] || ''" (ngModelChange)="setNote(a.id, $event)"></ds-input>
                <div class="ao-actions">
                  <ds-button appWriteAction size="sm" variant="marine" prefixIcon="check" [loading]="busy() === a.id" [disabled]="busy() !== null"
                             [ariaLabel]="'A eu lieu : ' + title(a)" (dsClick)="close(a, done)">A eu lieu</ds-button>
                  <ds-button appWriteAction size="sm" variant="ghost" [disabled]="busy() !== null"
                             [ariaLabel]="'Client absent : ' + title(a)" (dsClick)="close(a, absent)">Client absent</ds-button>
                  <ds-button appWriteAction size="sm" variant="ghost" [disabled]="busy() !== null"
                             [ariaLabel]="'N’a pas eu lieu : ' + title(a)" (dsClick)="close(a, cancelled)">N’a pas eu lieu</ds-button>
                </div>
              </li>
            }
          </ul>
          @if (waiting().length > shown().length) {
            <ds-button size="sm" variant="ghost" (dsClick)="all.set(true)">Voir les {{ waiting().length }} rendez-vous</ds-button>
          }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    .ao-title { margin: 0; font: 600 18px/1.3 var(--ds-font-display, serif); color: var(--ds-text); }
    .ao-muted { margin: 0; font-size: 13px; color: var(--ds-text-muted); }
    .ao-list { list-style: none; margin: var(--ds-space-3) 0 0; padding: 0; }
    .ao-item { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); padding: var(--ds-space-3) 0; border-top: 1px solid var(--ds-divider); }
    .ao-who { flex: 1 1 200px; display: flex; flex-direction: column; align-items: flex-start; gap: 2px; align-self: center; }
    .ao-who a { justify-content: flex-start; min-width: 0; color: var(--ds-marine); font-weight: 600; }
    .ao-note { flex: 2 1 220px; }
    .ao-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
  `],
})
export class AppointmentOutcomesComponent {
  readonly appointments = input.required<AppointmentResponse[]>();
  readonly updated = output<AppointmentResponse>();

  private readonly api = inject(AppointmentApiService);
  private readonly toast = inject(DsToastService);

  readonly done = AppointmentStatus.COMPLETED;
  readonly cancelled = AppointmentStatus.CANCELLED;
  readonly absent = AppointmentStatus.NO_SHOW;
  readonly title = appointmentTitle;
  readonly slot = formatSlot;
  readonly all = signal(false);
  readonly busy = signal<number | null>(null);
  readonly notes = signal<Record<number, string>>({});
  readonly waiting = computed(() => withoutOutcome(this.appointments()));
  readonly shown = computed(() => (this.all() ? this.waiting() : this.waiting().slice(0, SHOWN)));

  setNote(id: number, text: string): void {
    this.notes.update(n => ({ ...n, [id]: text }));
  }

  close(a: AppointmentResponse, status: AppointmentStatus): void {
    if (this.busy() !== null) return;
    this.busy.set(a.id);
    const note = (this.notes()[a.id] ?? '').trim();
    this.api.update(a.id, {
      status,
      ...(note ? { notes: [a.notes, `Compte rendu : ${note}`].filter(Boolean).join('\n') } : {}),
    }).subscribe({
      next: r => {
        this.busy.set(null);
        this.toast.success(status === AppointmentStatus.COMPLETED ? 'Rendez-vous terminé'
          : status === AppointmentStatus.NO_SHOW ? 'Absence du client notée' : 'Rendez-vous annulé : il n’a pas eu lieu');
        this.updated.emit(r);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(null);
        this.toast.error(agendaMessage(e, 'La suite n’a pas pu être enregistrée. Réessayez dans un instant.'));
      },
    });
  }
}
