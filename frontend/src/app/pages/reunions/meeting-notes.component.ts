import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, input, model, output, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { Observable, filter } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import {
  DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsDialogService, DsInputComponent, DsSelectComponent, DsToastService,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AgencyAccessService } from '../../services/agency-access.service';
import { MeetingAction, MeetingDecision, MeetingView, MeetingsApiService } from '../../services/meetings-api.service';
import { localIso } from '../../utils/agenda';
import { dateText, meetingMessage } from '../../utils/meeting-view';

export interface MeetingChange {
  meetingId: number;
  part: (v: MeetingView) => Partial<MeetingView>;
}

/** Ignoré si l'écran montre déjà une autre réunion. */
export function withChange(v: MeetingView | null, c: MeetingChange): MeetingView | null {
  return v?.meeting.id === c.meetingId ? { ...v, ...c.part(v) } : v;
}

/** Décisions, actions et points traités : les mêmes cartes dans la salle et au compte rendu. */
@Component({
  selector: 'app-meeting-notes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [NgTemplateOutlet, FormsModule, DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsInputComponent, DsSelectComponent, WriteActionDirective],
  template: `
    @if (view(); as v) {
      @if (agendaFirst()) { <ng-container [ngTemplateOutlet]="points"></ng-container> }
      <ds-card>
        <h2 class="mr-title" tabindex="-1" id="mr-decisions">Décisions</h2>
        @if (v.decisions.length) {
          <ul class="mr-list">
            @for (d of v.decisions; track d.id) {
              <li>
                <span class="mr-text">{{ d.text }}</span>
                @if (v.canNote) { <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Retirer la décision : ' + d.text" [disabled]="busy()" (dsClick)="removeDecision(d)">Retirer</ds-button> }
              </li>
            }
          </ul>
        } @else { <p class="pro-muted">Aucune décision notée.</p> }
        @if (v.canNote) {
          <form class="mr-form" (ngSubmit)="addDecision()">
            <ds-input label="Nouvelle décision" name="mr-decision" inputId="mr-decision" [ngModel]="decision()" (ngModelChange)="decision.set($event)"></ds-input>
            <ds-button appWriteAction nativeType="submit" [disabled]="busy() || !decision().trim()">Noter</ds-button>
          </form>
        }
      </ds-card>

      <ds-card>
        <h2 class="mr-title" tabindex="-1" id="mr-actions">Actions</h2>
        @if (v.actions.length) {
          <ul class="mr-list">
            @for (a of v.actions; track a.id) {
              <li>
                <ds-avatar [name]="a.assigneeName" size="sm" aria-hidden="true"></ds-avatar>
                <span class="mr-text">{{ a.title }}<span class="pro-muted mr-sub">{{ a.assigneeName }} · pour le {{ due(a.dueDate) }}</span></span>
                @if (a.sent) { <ds-badge size="sm" status="success">Dans les tâches</ds-badge> }
                @else if (v.canNote) { <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Retirer l’action : ' + a.title" [disabled]="busy()" (dsClick)="removeAction(a)">Retirer</ds-button> }
              </li>
            }
          </ul>
        } @else { <p class="pro-muted">Aucune action notée.</p> }
        @if (v.canNote) {
          <form class="mr-form" (ngSubmit)="addAction()">
            <ds-input class="mr-wide" label="Nouvelle action" name="mr-action" inputId="mr-action" [ngModel]="title()" (ngModelChange)="title.set($event)"></ds-input>
            <ds-select label="Responsable" placeholder="Choisir" name="mr-who" [options]="people()" [ngModel]="assignee()" (ngModelChange)="assignee.set($event)"></ds-select>
            <ds-input label="Échéance" type="date" name="mr-due" [ngModel]="dueDate()" (ngModelChange)="dueDate.set($event)"></ds-input>
            <ds-button appWriteAction nativeType="submit" [disabled]="busy() || !title().trim()">Ajouter l’action</ds-button>
          </form>
        }
      </ds-card>
      @if (!agendaFirst()) { <ng-container [ngTemplateOutlet]="points"></ng-container> }
      <ng-template #points>
        <ds-card>
          <h2 class="mr-title">Ordre du jour</h2>
          @if (v.agenda.length) {
            <ul class="mr-list">
              @for (p of v.agenda; track p.id) {
                <li>
                  @if (v.canNote) { <ds-checkbox class="mr-text" [label]="p.title" [checked]="p.done" [disabled]="readOnly()" (checkedChange)="setDone(p.id, $event)"></ds-checkbox> }
                  @else { <span class="mr-text">{{ p.title }}</span> }
                  <ds-badge size="sm" [status]="p.done ? 'success' : 'neutral'">{{ p.done ? 'Traité' : 'Non traité' }}</ds-badge>
                </li>
              }
            </ul>
          } @else { <p class="pro-muted">Aucun point à l’ordre du jour.</p> }
        </ds-card>
      </ng-template>
    }
  `,
  styles: [`
    :host { display: contents; }
    .mr-title { margin: 0 0 10px; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; }
    .mr-title:focus { outline: none; }
    .mr-list { list-style: none; margin: 0; padding: 0; }
    .mr-list li { display: flex; align-items: center; gap: var(--ds-space-3); padding: 10px 0; }
    .mr-list li + li { border-top: 1px solid var(--ds-divider); }
    .mr-text { flex: 1; min-width: 0; overflow-wrap: anywhere; }
    .mr-sub { display: block; margin-top: 2px; }
    .mr-form { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); margin-top: 14px; }
    .mr-form ds-input, .mr-form ds-select { flex: 1 1 150px; min-width: 0; }
    .mr-form .mr-wide { flex-basis: 100%; }
  `],
})
export class MeetingNotesComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);
  private readonly destroyed = inject(DestroyRef);
  private readonly host: HTMLElement = inject(ElementRef<HTMLElement>).nativeElement;
  readonly readOnly = inject(AgencyAccessService).readOnly;

  readonly view = input.required<MeetingView | null>();
  /** À appliquer par l'écran, qui sait quelle réunion il montre au moment où la réponse arrive. */
  readonly changed = output<MeetingChange>();
  readonly busy = model(false);
  readonly refusal = model<string | null>(null);
  readonly agendaFirst = input(false);
  /** Enregistré par Atlas. */
  readonly saved = output<void>();
  /** Refusé : quelqu'un d'autre a changé la réunion, il faut la relire. */
  readonly stale = output<void>();

  readonly decision = signal('');
  readonly title = signal('');
  readonly assignee = signal<string | null>(null);
  readonly dueDate = signal('');
  readonly people = computed(() => (this.view()?.participants ?? []).map((p) => ({ value: p.userId, label: p.name })));
  readonly due = dateText;

  setDone(itemId: number, done: boolean): void {
    const mark = (value: boolean) => this.change((v) => ({ agenda: v.agenda.map((p) => (p.id === itemId ? { ...p, done: value } : p)) }));
    mark(done);
    this.run((id) => this.api.setDone(id, itemId, done), () => undefined, () => mark(!done));
  }

  addDecision(): void {
    const text = this.decision().trim();
    if (!text || this.busy()) return;
    this.run((id) => this.api.addDecision(id, text), (d) => {
      this.change((v) => ({ decisions: [...v.decisions.filter((x) => x.id !== d.id), d] }));
      this.decision.set('');
      this.toasts.success('Décision notée');
      this.focus('mr-decision');
    });
  }

  removeDecision(d: MeetingDecision): void {
    this.confirm('Retirer cette décision\u00a0?', d.text, () =>
      this.run((id) => this.api.removeDecision(id, d.id), () => {
        this.change((v) => ({ decisions: v.decisions.filter((x) => x.id !== d.id) }));
        this.focus('mr-decisions');
      }));
  }

  addAction(): void {
    const title = this.title().trim();
    if (!title || this.busy()) return;
    const assigneeId = this.assignee();
    if (!assigneeId || !this.dueDate()) { this.refusal.set('Choisissez un responsable et une échéance.'); return; }
    if (this.dueDate() < localIso(new Date()).slice(0, 10)) { this.refusal.set('Choisissez une échéance à partir d’aujourd’hui.'); return; }
    this.run((id) => this.api.addAction(id, { title, assigneeId, dueDate: this.dueDate() }), (a) => {
      this.change((v) => ({ actions: [...v.actions.filter((x) => x.id !== a.id), a] }));
      this.clearAction();
      this.toasts.success('Action notée');
      this.focus('mr-action');
    });
  }

  removeAction(a: MeetingAction): void {
    this.confirm('Retirer cette action\u00a0?', a.title, () =>
      this.run((id) => this.api.removeAction(id, a.id), () => {
        this.change((v) => ({ actions: v.actions.filter((x) => x.id !== a.id) }));
        this.focus('mr-actions');
      }));
  }

  private clearAction(): void {
    this.title.set('');
    this.assignee.set(null);
    this.dueDate.set('');
  }

  private confirm(title: string, message: string, then: () => void): void {
    this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '440px',
      data: { title, message, confirmLabel: 'Retirer', cancelLabel: 'Garder', icon: 'close' },
    }).closed.pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe(then);
  }

  private change(part: (v: MeetingView) => Partial<MeetingView>): void {
    this.changed.emit({ meetingId: this.view()!.meeting.id, part });
  }

  /** Le bouton cliqué vient de disparaître ou de se désactiver. */
  private focus(id: string): void {
    this.host.querySelector<HTMLElement>(`#${id}`)?.focus();
  }

  private run<T>(call: (id: number) => Observable<T>, done: (r: T) => void, undo?: () => void): void {
    const id = this.view()!.meeting.id;
    // La page montre peut-être déjà une autre réunion quand la réponse arrive.
    const here = () => this.view()?.meeting.id === id;
    this.busy.set(true);
    this.refusal.set(null);
    call(id).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (r) => {
        if (!here()) return;
        this.busy.set(false);
        done(r);
        this.saved.emit();
      },
      error: (e: HttpErrorResponse) => {
        if (!here()) return;
        this.busy.set(false);
        undo?.();
        this.refusal.set(meetingMessage(e, 'Le changement n’a pas pu être enregistré. Réessayez dans un instant.'));
        if ([403, 404, 409].includes(e.status)) this.stale.emit();
      },
    });
  }
}
