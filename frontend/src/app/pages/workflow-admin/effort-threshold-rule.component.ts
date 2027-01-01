import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { DOSSIER_FINANCE_FEATURE, DossierFinanceApiService } from '../../services/dossier-finance-api.service';
import { FeatureService } from '../../services/feature.service';
import { serverText } from '../../utils/server-text';

export const MIN_EFFORT_THRESHOLD = 10;
export const MAX_EFFORT_THRESHOLD = 60;

/**
 * Seuil du taux d'effort d'un locataire, réglé par l'agence (SF-03 EX-CRM-066) : au-dessus, la
 * carte « Solvabilité » conseille de prévoir un garant. Ne concerne que la location ; module
 * « Financement et solvabilité » éteint, le réglage n'apparaît pas.
 */
@Component({
  selector: 'app-effort-threshold-rule',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[style.display]': "shown() ? null : 'none'" },
  imports: [DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (shown()) {
      @if (failed()) {
        <ds-card [pad]="true">
          <h2 class="et-h2">Solvabilité du locataire</h2>
          <p class="et-muted" role="alert">Le seuil du taux d’effort n’a pas pu être chargé.</p>
          <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
        </ds-card>
      } @else if (saved() === null) {
        <ds-skeleton variant="rect" height="120px"></ds-skeleton>
      } @else {
        <ds-card [pad]="true">
          <h2 class="et-h2">Solvabilité du locataire</h2>
          <p class="et-muted">Le taux d’effort est le loyer rapporté au revenu mensuel net. Au-dessus du seuil, la fiche conseille de prévoir un garant ; elle ne bloque aucune étape.</p>
          <div class="et-row">
            <label class="et-label" for="et-threshold">Seuil du taux d’effort (%)</label>
            <input class="ds-field__input et-input" id="et-threshold" type="number" inputmode="numeric" [attr.min]="min" [attr.max]="max" step="1"
              [value]="draft()" [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="error() ? 'et-error' : null"
              (input)="draft.set($any($event.target).value)" />
          </div>
          @if (error()) { <p class="et-error" id="et-error" role="alert">{{ error() }}</p> }
          <div class="et-actions">
            <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" [disabled]="!dirty()" (dsClick)="save()">Enregistrer le seuil</ds-button>
          </div>
        </ds-card>
      }
    }
  `,
  styles: [`
    :host { display: block; }
    .et-h2 { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-lg); }
    .et-muted { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); font-size: var(--ds-text-sm); line-height: 1.5; }
    .et-row { display: flex; flex-direction: column; gap: var(--ds-space-1); margin-bottom: var(--ds-space-3); }
    .et-label { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .et-input { max-width: 140px; }
    .et-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .et-error { margin: 0 0 var(--ds-space-2); color: var(--ds-error); font-size: var(--ds-text-sm); }
  `],
})
export class EffortThresholdRuleComponent {
  private readonly api = inject(DossierFinanceApiService);
  private readonly features = inject(FeatureService);
  private readonly toast = inject(DsToastService);

  /** Type choisi sur l'écran des règles : le seuil ne se règle que pour la location. */
  readonly caseType = input.required<string>();

  readonly min = MIN_EFFORT_THRESHOLD;
  readonly max = MAX_EFFORT_THRESHOLD;
  /** Seuil enregistré ; absent pendant la lecture. */
  readonly saved = signal<number | null>(null);
  readonly draft = signal('');
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');

  readonly shown = computed(() =>
    this.caseType() === 'CRM_LEAD_RENT' && this.features.ready() && this.features.isEnabled(DOSSIER_FINANCE_FEATURE));
  readonly dirty = computed(() => this.saved() !== null && this.draft().trim() !== String(this.saved()));

  constructor() {
    this.features.load();
    effect(() => {
      const shown = this.shown();
      untracked(() => { if (shown && this.saved() === null) this.load(); });
    });
  }

  load(): void {
    this.failed.set(false);
    this.api.settings().subscribe({
      next: s => { this.saved.set(s.effortThresholdPercent); this.draft.set(String(s.effortThresholdPercent)); },
      error: () => this.failed.set(true),
    });
  }

  save(): void {
    if (this.busy()) return;
    const value = Number(this.draft().trim());
    if (!Number.isInteger(value) || value < MIN_EFFORT_THRESHOLD || value > MAX_EFFORT_THRESHOLD) {
      this.error.set(`Le seuil est un nombre entier entre ${MIN_EFFORT_THRESHOLD} et ${MAX_EFFORT_THRESHOLD} %.`);
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.api.updateSettings(value).subscribe({
      next: s => {
        this.busy.set(false);
        this.saved.set(s.effortThresholdPercent);
        this.draft.set(String(s.effortThresholdPercent));
        this.toast.success('Seuil du taux d’effort enregistré');
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(serverText(err.error?.detail, 'Le seuil n’a pas pu être enregistré.'));
      },
    });
  }
}
