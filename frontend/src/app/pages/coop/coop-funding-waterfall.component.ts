import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { CoopContribution, CoopContributionType, formatMoney } from '../../services/coop-api.service';

/** Une marche de la cascade : de {@code from} à {@code to}. */
export interface WaterfallStep {
  key: string;
  label: string;
  /** Sous-libellé court sous la barre (état). */
  hint: string;
  from: number;
  to: number;
  kind: 'paid' | 'pending' | 'overdue' | 'remaining' | 'over' | 'total';
}

const PAID_LABELS: Record<CoopContributionType, string> = {
  INITIAL: 'Apports initiaux',
  MONTHLY: 'Mensualités',
  SPECIAL: 'Apports exceptionnels',
  CAPITAL: 'Capital',
};

/**
 * Cascade du financement d'un projet : versé (par type d'apport), appelé en attente, en retard, et
 * reste à appeler, jusqu'au budget. Un dépassement (plus appelé que le budget) descend sous la ligne
 * du budget. Les apports annulés ne comptent pas.
 */
export function fundingSteps(budget: number, contributions: CoopContribution[]): WaterfallStep[] {
  const live = contributions.filter(c => c.status !== 'CANCELLED' && c.amount > 0);
  const steps: WaterfallStep[] = [];
  let level = 0;
  const push = (key: string, label: string, hint: string, amount: number, kind: WaterfallStep['kind']) => {
    if (amount <= 0) return;
    steps.push({ key, label, hint, from: level, to: level + amount, kind });
    level += amount;
  };
  for (const type of Object.keys(PAID_LABELS) as CoopContributionType[]) {
    const paid = live.filter(c => c.status === 'PAID' && c.type === type).reduce((s, c) => s + c.amount, 0);
    push(`paid-${type}`, PAID_LABELS[type], 'versé', paid, 'paid');
  }
  push('pending', 'Appelé', 'en attente', live.filter(c => c.status === 'PENDING').reduce((s, c) => s + c.amount, 0), 'pending');
  push('overdue', 'En retard', 'échéance passée', live.filter(c => c.status === 'OVERDUE').reduce((s, c) => s + c.amount, 0), 'overdue');
  if (budget > 0) {
    if (level < budget) {
      push('remaining', 'Reste à appeler', 'pas encore appelé', budget - level, 'remaining');
    } else if (level > budget) {
      steps.push({ key: 'over', label: 'Au-delà du budget', hint: 'appelé en trop', from: level, to: budget, kind: 'over' });
      level = budget;
    }
    steps.push({ key: 'total', label: 'Budget', hint: 'du projet', from: 0, to: budget, kind: 'total' });
  } else if (steps.length) {
    steps.push({ key: 'total', label: 'Total appelé', hint: 'sans budget saisi', from: 0, to: level, kind: 'total' });
  }
  return steps;
}

/** Diagramme en cascade du financement d'un projet coopératif, avec son tableau. */
@Component({
  selector: 'app-coop-funding-waterfall',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (steps().length) {
      <section class="wf" [attr.aria-labelledby]="titleId()">
        <div class="wf-head">
          <h4 class="wf-title" [id]="titleId()">Financement</h4>
          <p class="wf-summary">{{ summary() }}</p>
        </div>
        <div class="wf-chart" (mouseleave)="hover.set(null)">
          <svg [attr.viewBox]="'0 0 ' + width + ' ' + height" class="wf-svg" role="img" [attr.aria-label]="summary()" preserveAspectRatio="none">
            @for (t of ticks(); track t.value) {
              <line class="wf-grid" [attr.x1]="padL" [attr.x2]="width" [attr.y1]="y(t.value)" [attr.y2]="y(t.value)"></line>
            }
            @for (s of steps(); track s.key; let i = $index) {
              @if (i > 0) {
                <line class="wf-link" [attr.x1]="x(i - 1) + bar" [attr.x2]="x(i)" [attr.y1]="y(steps()[i - 1].to)" [attr.y2]="y(steps()[i - 1].to)"></line>
              }
              <rect [attr.class]="'wf-bar wf-bar--' + s.kind" [attr.x]="x(i)" [attr.width]="bar"
                [attr.y]="y(max2(s.from, s.to))" [attr.height]="max1(y(min2(s.from, s.to)) - y(max2(s.from, s.to)))" rx="3"></rect>
              <!-- Zone de survol plus large que la barre. -->
              <rect class="wf-hit" [attr.x]="x(i) - gap / 2" [attr.width]="bar + gap" y="0" [attr.height]="height"
                (mouseenter)="hover.set(i)"></rect>
            }
          </svg>
          <ol class="wf-labels" aria-hidden="true" [style.grid-template-columns]="'repeat(' + steps().length + ', 1fr)'">
            @for (s of steps(); track s.key; let i = $index) {
              <li class="wf-label" [class.wf-label--on]="hover() === i">
                <span class="wf-label__value">{{ (s.kind === 'over' ? '−' : '') + money(abs(s.to - s.from)) }}</span>
                <span class="wf-label__name">{{ s.label }}</span>
                <span class="wf-label__hint">{{ s.hint }}</span>
              </li>
            }
          </ol>
        </div>
        <ul class="wf-legend" aria-hidden="true">
          <li><span class="wf-swatch wf-swatch--paid"></span>Versé</li>
          <li><span class="wf-swatch wf-swatch--pending"></span>Appelé, en attente</li>
          <li><span class="wf-swatch wf-swatch--overdue"></span>En retard</li>
          <li><span class="wf-swatch wf-swatch--remaining"></span>Reste à appeler</li>
          <li><span class="wf-swatch wf-swatch--total"></span>Budget</li>
        </ul>
        <details class="wf-details">
          <summary>Voir le détail en tableau</summary>
          <table class="wf-table">
            <caption class="wf-sr">Financement du projet, étape par étape</caption>
            <thead><tr><th scope="col">Étape</th><th scope="col" class="num">Montant</th><th scope="col" class="num">Cumul</th></tr></thead>
            <tbody>
              @for (s of steps(); track s.key) {
                <tr>
                  <th scope="row">{{ s.label }} ({{ s.hint }})</th>
                  <td class="num">{{ (s.kind === 'over' ? '−' : '') + money(abs(s.to - s.from)) }}</td>
                  <td class="num">{{ money(s.to) }}</td>
                </tr>
              }
            </tbody>
          </table>
        </details>
        @if (unassigned() > 0) {
          <p class="wf-note">{{ unassigned() }} apport{{ unassigned() > 1 ? 's' : '' }} du groupement sans projet ne {{ unassigned() > 1 ? 'sont' : 'est' }} pas compté{{ unassigned() > 1 ? 's' : '' }} ici.</p>
        }
      </section>
    }
  `,
  styles: [`
    .wf { display: flex; flex-direction: column; gap: var(--ds-space-3); padding: var(--ds-space-4) var(--ds-space-5); border-top: 1px solid var(--ds-border); }
    .wf-head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2); }
    .wf-title { margin: 0; font-size: var(--ds-text-sm); font-weight: 700; color: var(--ds-marine); }
    .wf-summary { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .wf-chart { position: relative; }
    .wf-svg { display: block; width: 100%; height: 160px; overflow: visible; }
    .wf-grid { stroke: var(--ds-border); stroke-width: 1; vector-effect: non-scaling-stroke; }
    .wf-link { stroke: var(--ds-text-muted); stroke-width: 1; stroke-dasharray: 3 3; vector-effect: non-scaling-stroke; }
    .wf-bar { stroke: var(--ds-surface); stroke-width: 2; vector-effect: non-scaling-stroke; }
    .wf-bar--paid { fill: var(--ds-chart-won); }
    .wf-bar--pending { fill: var(--ds-text-faint); }
    .wf-bar--overdue { fill: var(--ds-warning); }
    .wf-bar--over { fill: var(--ds-error); }
    .wf-bar--remaining { fill: transparent; stroke: var(--ds-text-muted); stroke-dasharray: 4 3; }
    .wf-bar--total { fill: var(--ds-text); }
    .wf-hit { fill: transparent; }
    .wf-labels { list-style: none; margin: var(--ds-space-2) 0 0; padding: 0; display: grid; gap: 4px; }
    .wf-label { display: flex; flex-direction: column; align-items: center; text-align: center; gap: 1px; padding: 2px; border-radius: var(--ds-radius-sm); }
    .wf-label--on { background: var(--ds-surface-offset); }
    .wf-label__value { font-size: var(--ds-text-xs); font-weight: 700; color: var(--ds-text); font-variant-numeric: tabular-nums; white-space: nowrap; }
    .wf-label__name { font-size: var(--ds-text-xs); color: var(--ds-text); line-height: 1.25; }
    .wf-label__hint { font-size: 11px; color: var(--ds-text-muted); line-height: 1.25; }
    .wf-legend { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-4); font-size: var(--ds-text-xs); color: var(--ds-text); }
    .wf-legend li { display: inline-flex; align-items: center; gap: var(--ds-space-2); }
    .wf-swatch { width: 12px; height: 12px; border-radius: 3px; }
    .wf-swatch--paid { background: var(--ds-chart-won); }
    .wf-swatch--pending { background: var(--ds-text-faint); }
    .wf-swatch--overdue { background: var(--ds-warning); }
    .wf-swatch--remaining { border: 1px dashed var(--ds-text-muted); }
    .wf-swatch--total { background: var(--ds-text); }
    .wf-details summary { cursor: pointer; font-size: var(--ds-text-xs); color: var(--ds-marine); min-height: 24px; }
    .wf-details summary:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .wf-table { margin-top: var(--ds-space-2); width: 100%; max-width: 520px; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .wf-table th, .wf-table td { padding: var(--ds-space-1) var(--ds-space-2); border-bottom: 1px solid var(--ds-border); text-align: start; color: var(--ds-text); }
    .wf-table thead th { font-size: var(--ds-text-xs); color: var(--ds-text-muted); font-weight: 600; }
    .wf-table tbody th { font-weight: 500; }
    .wf-table .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .wf-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .wf-note { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class CoopFundingWaterfallComponent {
  readonly projectId = input.required<number>();
  readonly budget = input<number | null | undefined>(null);
  readonly currency = input<string | null | undefined>('MAD');
  /** Apports du groupement (tous projets) : la cascade garde ceux du projet. */
  readonly contributions = input<CoopContribution[]>([]);
  /** Apports du groupement sans projet (affichés en note). */
  readonly unassigned = input(0);

  readonly width = 600;
  readonly height = 160;
  readonly padL = 0;
  readonly hover = signal<number | null>(null);

  readonly titleId = computed(() => `wf-title-${this.projectId()}`);
  readonly steps = computed(() =>
    fundingSteps(Number(this.budget() ?? 0), this.contributions().filter(c => c.projectId === this.projectId())));

  private readonly top = computed(() => Math.max(1, ...this.steps().map(s => Math.max(s.from, s.to))));

  readonly ticks = computed(() => [0.25, 0.5, 0.75, 1].map(f => ({ value: this.top() * f })));

  readonly summary = computed(() => {
    const steps = this.steps();
    const paid = steps.filter(s => s.kind === 'paid').reduce((sum, s) => sum + (s.to - s.from), 0);
    const budget = Number(this.budget() ?? 0);
    if (budget > 0) {
      const pct = Math.round((paid / budget) * 100);
      return `${this.money(paid)} versés sur un budget de ${this.money(budget)} (${pct}\u00a0%).`;
    }
    return `${this.money(paid)} versés ; aucun budget saisi pour le projet.`;
  });

  get gap(): number {
    return (this.width / Math.max(1, this.steps().length)) * 0.35;
  }

  get bar(): number {
    return (this.width / Math.max(1, this.steps().length)) - this.gap;
  }

  x(i: number): number {
    return i * (this.bar + this.gap) + this.gap / 2;
  }

  y(v: number): number {
    return this.height - (v / this.top()) * (this.height - 4);
  }

  money(v: number): string {
    return formatMoney(v, this.currency());
  }

  abs(v: number): number { return Math.abs(v); }
  max1(v: number): number { return Math.max(1, v); }
  max2(a: number, b: number): number { return Math.max(a, b); }
  min2(a: number, b: number): number { return Math.min(a, b); }
}
