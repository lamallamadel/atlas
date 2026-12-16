import { ChangeDetectionStrategy, Component, Input, OnChanges, inject, signal } from '@angular/core';
import { DsButtonComponent, DsCardComponent, DsIconComponent } from '../../design-system';
import { FeatureService } from '../../services/feature.service';
import {
  NEXT_ACTIONS_FEATURE,
  NextAction,
  NextActionFeedback,
  NextActionsApiService,
} from '../../services/next-actions-api.service';

const ICONS: Record<string, string> = {
  LEAD_UNANSWERED: 'phone',
  STAGE_STALLED: 'clock',
  PRICE_ABOVE_REFERENCE: 'trending-up',
};

/**
 * « À faire maintenant » sur la fiche dossier : suggestions fondées sur les dossiers clos de
 * l'agence. Rien ne s'affiche tant que l'agence est en observation ou n'a pas de suggestion.
 */
@Component({
  selector: 'app-dossier-next-actions',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, DsIconComponent],
  template: `
    @if (actions().length) {
      <ds-card [pad]="true" elevation="xs" class="na-card">
        <div class="na-head">
          <h3 class="na-title" id="na-title">À faire maintenant</h3>
          <p class="na-note">D’après les dossiers clos de l’agence sur 12 mois.</p>
        </div>
        <ul class="na-list" aria-labelledby="na-title">
          @for (a of actions(); track a.id) {
            <li class="na-item">
              <span class="na-icon" aria-hidden="true"><ds-icon [name]="icon(a)" [size]="16"></ds-icon></span>
              <div class="na-body">
                <div class="na-text">
                <p class="na-item__title">{{ a.title }}</p>
                <p class="na-item__text">{{ a.message }}</p>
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
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; }
    .na-card { display: block; border-inline-start: 3px solid var(--ds-primary); }
    .na-head { display: flex; flex-wrap: wrap; align-items: baseline; gap: var(--ds-space-1) var(--ds-space-4); margin-bottom: var(--ds-space-2); }
    .na-title { margin: 0; font-size: var(--ds-text-sm); font-weight: 700; color: var(--ds-marine); }
    .na-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .na-item { display: grid; grid-template-columns: 32px 1fr; gap: var(--ds-space-3); align-items: center; }
    .na-body { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-6); }
    .na-text { flex: 1 1 320px; min-width: 0; }
    .na-icon { display: inline-flex; align-items: center; justify-content: center; width: 32px; height: 32px; border-radius: var(--ds-radius-md); background: var(--ds-primary-subtle); color: var(--ds-primary); }
    .na-item__title { margin: 0; font-weight: 600; color: var(--ds-text); font-size: var(--ds-text-sm); }
    .na-item__text { margin: var(--ds-space-1) 0 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); line-height: 1.5; }
    .na-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .na-note { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class DossierNextActionsComponent implements OnChanges {
  @Input({ required: true }) dossierId!: number;

  private readonly api = inject(NextActionsApiService);
  private readonly features = inject(FeatureService);

  readonly actions = signal<NextAction[]>([]);
  readonly busy = signal<number | null>(null);

  ngOnChanges(): void {
    this.actions.set([]);
    if (!this.dossierId || !this.features.isEnabled(NEXT_ACTIONS_FEATURE)) return;
    this.api.forDossier(this.dossierId).subscribe({
      next: list => this.actions.set(list),
      error: () => this.actions.set([]),
    });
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
