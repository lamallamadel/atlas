import { ChangeDetectionStrategy, Component, Input, OnChanges, SimpleChanges, inject, input, output, signal } from '@angular/core';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import type { DossierSummaryNext } from '../../services/dossier-api.service';
import { FeatureService } from '../../services/feature.service';
import {
  NEXT_ACTIONS_FEATURE,
  NextAction,
  NextActionFeedback,
  NextActionsApiService,
} from '../../services/next-actions-api.service';
import { summaryNextTitle, summaryNextWhen } from '../../utils/dossier-summary';

const ICONS: Record<string, string> = {
  LEAD_UNANSWERED: 'phone',
  STAGE_STALLED: 'clock',
  PRICE_ABOVE_REFERENCE: 'trending-up',
};

/**
 * « Prochaine action » de la fiche dossier (SF-03 EX-CRM-056, décision D12) : la prochaine échéance
 * planifiée (rendez-vous ou tâche) d'abord, les suggestions fondées sur les dossiers clos de
 * l'agence ensuite. Une seule carte, à la place de « Prochain rendez-vous » et « À faire
 * maintenant ». Sans rien de prévu, elle le dit et propose d'en créer une.
 */
@Component({
  selector: 'app-dossier-next-actions',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="na" aria-labelledby="na-title">
        <div class="na-head">
          <h2 class="na-title" id="na-title">Prochaine action</h2>
          @if (next(); as n) {
            <ds-badge [status]="n.late ? 'error' : 'info'" size="sm" [showDot]="false">{{ when(n) }}</ds-badge>
          }
        </div>
        @if (next(); as n) {
          <div class="na-next">
            <span class="na-icon" aria-hidden="true"><ds-icon [name]="n.kind === 'TASK' ? 'tasks' : 'calendar'" [size]="16"></ds-icon></span>
            <div class="na-text">
              <p class="na-strong">{{ title(n) }}</p>
              @if (note()) { <p class="na-muted">{{ note() }}</p> }
            </div>
          </div>
          <div class="na-actions">
            @if (n.kind === 'TASK') {
              <ds-button appWriteAction size="sm" variant="ghost" prefixIcon="check" (dsClick)="done.emit(n)">Marquer comme faite</ds-button>
            } @else {
              <ds-button size="sm" variant="ghost" (dsClick)="open.emit(n)">Voir les rendez-vous</ds-button>
            }
          </div>
        } @else if (closed()) {
          <p class="na-muted">Dossier clôturé.</p>
        } @else {
          <p class="na-muted">Aucune action prévue. Un dossier ouvert sans prochaine action finit par être oublié.</p>
          <div class="na-actions">
            <ds-button appWriteAction size="sm" variant="ghost" prefixIcon="plus" (dsClick)="task.emit()">Nouvelle tâche</ds-button>
            <ds-button appWriteAction size="sm" variant="ghost" prefixIcon="plus" (dsClick)="appointment.emit()">Nouveau rendez-vous</ds-button>
          </div>
        }
        @if (actions().length) {
          <h3 class="na-sub" id="na-suggested">Suggestions</h3>
          <ul class="na-list" aria-labelledby="na-suggested">
            @for (a of actions(); track a.id) {
              <li class="na-item">
                <span class="na-icon" aria-hidden="true"><ds-icon [name]="icon(a)" [size]="16"></ds-icon></span>
                <div class="na-body">
                  <div class="na-text">
                    <p class="na-strong">{{ a.title }}</p>
                    <p class="na-muted">{{ a.message }}</p>
                  </div>
                  <div class="na-actions">
                    <ds-button size="sm" variant="marine" [disabled]="busy() === a.id" (dsClick)="answer(a, 'DONE')"
                      [ariaLabel]="'C’est fait : ' + a.title">C’est fait</ds-button>
                    <ds-button size="sm" variant="ghost" [disabled]="busy() === a.id" (dsClick)="answer(a, 'NOT_RELEVANT')"
                      [ariaLabel]="'Pas pertinent : ' + a.title">Pas pertinent</ds-button>
                  </div>
                </div>
              </li>
            }
          </ul>
          <p class="na-note">D’après les dossiers clos de l’agence sur 12 mois.</p>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    :host { display: block; }
    .na { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .na-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .na-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .na-sub { margin: var(--ds-space-2) 0 0; padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-divider); font-size: 12px; font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .na-next { display: grid; grid-template-columns: 32px minmax(0, 1fr); gap: var(--ds-space-3); align-items: start; }
    .na-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .na-item { display: grid; grid-template-columns: 32px minmax(0, 1fr); gap: var(--ds-space-3); align-items: start; }
    .na-body { display: flex; flex-direction: column; gap: var(--ds-space-2); min-width: 0; }
    .na-text { min-width: 0; }
    .na-icon { display: inline-flex; align-items: center; justify-content: center; width: 32px; height: 32px; border-radius: var(--ds-radius-md); background: var(--ds-primary-subtle); color: var(--ds-primary); }
    .na-strong { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.5; color: var(--ds-text); overflow-wrap: anywhere; }
    .na-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); overflow-wrap: anywhere; }
    .na-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .na-note { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class DossierNextActionsComponent implements OnChanges {
  @Input({ required: true }) dossierId!: number;
  /** Prochaine échéance planifiée du dossier (résumé par type) ; absente quand rien n'est prévu. */
  readonly next = input<DossierSummaryNext | null>(null);
  /** Ce qui accompagne l'échéance : les notes du rendez-vous. */
  readonly note = input<string | null>(null);
  /** Dossier gagné ou perdu : plus rien à prévoir. */
  readonly closed = input(false);

  readonly task = output<void>();
  readonly appointment = output<void>();
  /** Tâche planifiée marquée comme faite. */
  readonly done = output<DossierSummaryNext>();
  /** Ouvrir les rendez-vous du dossier. */
  readonly open = output<DossierSummaryNext>();

  private readonly api = inject(NextActionsApiService);
  private readonly features = inject(FeatureService);

  readonly actions = signal<NextAction[]>([]);
  readonly busy = signal<number | null>(null);

  ngOnChanges(changes: SimpleChanges): void {
    if (!changes['dossierId']) return;
    this.actions.set([]);
    if (!this.dossierId || !this.features.isEnabled(NEXT_ACTIONS_FEATURE)) return;
    this.api.forDossier(this.dossierId).subscribe({
      next: list => this.actions.set(list),
      error: () => this.actions.set([]),
    });
  }

  title(next: DossierSummaryNext): string {
    return summaryNextTitle(next);
  }

  /** « En retard · Hier », « Demain à 09:00 », « Sans échéance ». */
  when(next: DossierSummaryNext): string {
    return summaryNextWhen(next);
  }

  icon(a: NextAction): string {
    return ICONS[a.rule] ?? 'info';
  }

  answer(a: NextAction, value: NextActionFeedback): void {
    this.busy.set(a.id);
    this.api.feedback(a.id, value).subscribe({
      next: () => { this.actions.update(list => list.filter(x => x.id !== a.id)); this.busy.set(null); },
      error: () => this.busy.set(null),
    });
  }
}
