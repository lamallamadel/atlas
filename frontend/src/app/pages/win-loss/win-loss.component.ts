import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  DsCardComponent,
  DsEmptyStateComponent,
  DsFilterChipComponent,
  DsSkeletonComponent,
  KpiCardComponent,
  PageHeaderComponent,
} from '../../design-system';
import {
  WIN_LOSS_PERIODS,
  WinLoss,
  WinLossApiService,
  WinLossReason,
  WinLossSegment,
  formatDays,
  formatRate,
  smallSampleNote,
} from '../../services/win-loss-api.service';
import { FeatureService } from '../../services/feature.service';
import { ConversionScoreReportComponent } from '../../components/conversion-score/conversion-score-report.component';
import { CONVERSION_SCORE_FEATURE } from '../../services/conversion-score-api.service';
import {
  NEXT_ACTIONS_FEATURE,
  NEXT_ACTION_MODES,
  NextActionMode,
  NextActionReport,
  NextActionsApiService,
} from '../../services/next-actions-api.service';

interface SegmentGroup {
  id: string;
  title: string;
  hint: string;
  segments: WinLossSegment[];
  note?: string;
}

/**
 * Gagnés et perdus (phase 1, lecture seule) : ce qui distingue les dossiers que l'agence conclut de
 * ceux qu'elle perd — source, délai du premier contact, écart au repère de prix, temps passé à
 * chaque étape, raisons. Un taux n'est montré qu'à partir du seuil d'effectif.
 */
@Component({
  selector: 'app-win-loss',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    ConversionScoreReportComponent,
    DsCardComponent,
    DsEmptyStateComponent,
    DsFilterChipComponent,
    DsSkeletonComponent,
    KpiCardComponent,
    PageHeaderComponent,
  ],
  template: `
    <div class="pro-page ds-form-stack wl-page">
      <ds-page-header eyebrow="Pilotage" titleBefore="Dossiers gagnés et" titleAccent="perdus"
        description="Ce qui distingue les dossiers que l'agence conclut de ceux qu'elle perd, d'après les dossiers clos."></ds-page-header>

      <div class="wl-period" role="group" aria-label="Période d'analyse (date de clôture)">
        <span class="wl-period__label" aria-hidden="true">Clos sur les</span>
        @for (m of periods; track m) {
          <ds-filter-chip [active]="months() === m" (toggled)="select(m)">{{ m }} derniers mois</ds-filter-chip>
        }
      </div>

      @if (error()) {
        <ds-card elevation="xs"><p class="wl-error" role="alert">{{ error() }}</p></ds-card>
      } @else if (loading() && !data()) {
        <div class="wl-kpis">
          @for (i of [1, 2, 3, 4]; track i) { <ds-kpi-card label="" [loading]="true"></ds-kpi-card> }
        </div>
        <ds-skeleton variant="rect" height="240px"></ds-skeleton>
      } @else if (data(); as d) {
        @if (d.closed === 0) {
          <ds-card elevation="xs">
            <ds-empty-state icon="pie-chart" title="Aucun dossier clos sur la période"
              description="L'analyse apparaît dès que des dossiers sont marqués gagnés ou perdus. Pensez à indiquer la raison à la clôture."></ds-empty-state>
          </ds-card>
        } @else {
          <div class="wl-kpis" [attr.aria-busy]="loading()">
            <ds-kpi-card label="Dossiers clos" [value]="d.closed" [delta]="d.won + ' gagnés · ' + d.lost + ' perdus'"></ds-kpi-card>
            <ds-kpi-card label="Taux de gain" [value]="rate(d.winRate)" [delta]="d.winRate === null ? 'moins de ' + d.minSample + ' dossiers clos' : 'sur ' + d.closed + ' dossiers clos'"></ds-kpi-card>
            <ds-kpi-card label="Délai médian d'un gain" [value]="days(d.medianDaysToWin)" [delta]="d.medianDaysToLoss !== null ? 'perte : ' + days(d.medianDaysToLoss) : 'de l’arrivée à la clôture'"></ds-kpi-card>
            <ds-kpi-card label="Raison indiquée" [value]="rate(d.reasonCoverage)" [delta]="missingReasons() > 0 ? missingReasons() + ' sans raison' : 'tous les dossiers'"></ds-kpi-card>
          </div>

          @if (missingReasons() > 0 && d.reasonCoverage < 0.8) {
            <p class="wl-callout">
              {{ missingReasons() }} dossier{{ missingReasons() > 1 ? 's' : '' }} clos sans raison. Indiquer la raison à chaque clôture rend cette analyse plus juste.
            </p>
          }

          <div class="wl-groups">
            @for (g of groups(); track g.id) {
              <ds-card elevation="xs" class="wl-card">
                <h2 class="wl-card__title" [id]="'wl-' + g.id">{{ g.title }}</h2>
                <p class="wl-card__hint">{{ g.hint }}</p>
                @if (g.segments.length) {
                  <ul class="wl-bars" [attr.aria-labelledby]="'wl-' + g.id">
                    @for (s of g.segments; track s.key) {
                      <li class="wl-bar" [title]="s.won + ' gagné' + (s.won > 1 ? 's' : '') + ' sur ' + s.closed">
                        <span class="wl-bar__label">{{ s.label }}</span>
                        @if (s.winRate !== null) {
                          <span class="wl-bar__track" aria-hidden="true">
                            <span class="wl-bar__fill wl-bar__fill--won" [style.width.%]="s.winRate * 100"></span>
                          </span>
                          <span class="wl-bar__value">{{ rate(s.winRate) }}</span>
                          <span class="wl-bar__count">{{ s.won }} / {{ s.closed }}</span>
                        } @else {
                          <span class="wl-bar__small">{{ small(s, d.minSample) }}</span>
                        }
                      </li>
                    }
                  </ul>
                } @else {
                  <p class="wl-muted">Pas de donnée sur la période.</p>
                }
                @if (g.note) { <p class="wl-note">{{ g.note }}</p> }
              </ds-card>
            }
          </div>

          <ds-card elevation="xs" class="wl-card">
            <div class="wl-card__head">
              <div>
                <h2 class="wl-card__title" id="wl-stages">Temps passé à chaque étape</h2>
                <p class="wl-card__hint">Durée médiane, en jours, des dossiers gagnés et des dossiers perdus. Une étape où les perdus s'attardent est un signal à surveiller.</p>
              </div>
              <ul class="wl-legend" aria-label="Légende">
                <li><span class="wl-swatch wl-swatch--won" aria-hidden="true"></span>Gagnés</li>
                <li><span class="wl-swatch wl-swatch--lost" aria-hidden="true"></span>Perdus</li>
              </ul>
            </div>
            @if (d.stages.length) {
              <ul class="wl-stages" aria-labelledby="wl-stages">
                @for (st of d.stages; track st.code) {
                  <li class="wl-stage">
                    <span class="wl-stage__label">{{ st.label }}</span>
                    <span class="wl-stage__bars">
                      <span class="wl-stage__row">
                        <span class="wl-bar__track" aria-hidden="true">
                          <span class="wl-bar__fill wl-bar__fill--won" [style.width.%]="stageWidth(st.wonMedianDays)"></span>
                        </span>
                        <span class="wl-stage__value">
                          <span class="wl-sr">Gagnés : </span>{{ st.wonMedianDays === null ? stageGap(st.wonCount) : days(st.wonMedianDays) }}
                        </span>
                      </span>
                      <span class="wl-stage__row">
                        <span class="wl-bar__track" aria-hidden="true">
                          <span class="wl-bar__fill wl-bar__fill--lost" [style.width.%]="stageWidth(st.lostMedianDays)"></span>
                        </span>
                        <span class="wl-stage__value">
                          <span class="wl-sr">Perdus : </span>{{ st.lostMedianDays === null ? stageGap(st.lostCount) : days(st.lostMedianDays) }}
                        </span>
                      </span>
                    </span>
                  </li>
                }
              </ul>
            } @else {
              <p class="wl-muted">Pas assez de changements de statut enregistrés sur la période ({{ d.minSample }} dossiers par étape au moins).</p>
            }
          </ds-card>

          <div class="wl-reasons">
            @for (r of reasonGroups(); track r.id) {
              <ds-card elevation="xs" class="wl-card">
                <h2 class="wl-card__title" [id]="'wl-' + r.id">{{ r.title }}</h2>
                <p class="wl-card__hint">{{ r.hint }}</p>
                @if (r.reasons.length) {
                  <ul class="wl-bars" [attr.aria-labelledby]="'wl-' + r.id">
                    @for (reason of r.reasons; track reason.label) {
                      <li class="wl-bar" [class.wl-bar--muted]="reason.code === null">
                        <span class="wl-bar__label">{{ reason.label }}</span>
                        <span class="wl-bar__track" aria-hidden="true">
                          <span class="wl-bar__fill" [class.wl-bar__fill--won]="r.id === 'won'" [class.wl-bar__fill--lost]="r.id === 'lost'" [style.width.%]="reason.share * 100"></span>
                        </span>
                        <span class="wl-bar__value">{{ rate(reason.share) }}</span>
                        <span class="wl-bar__count">{{ reason.count }}</span>
                      </li>
                    }
                  </ul>
                } @else {
                  <p class="wl-muted">Aucun dossier {{ r.id === 'won' ? 'gagné' : 'perdu' }} sur la période.</p>
                }
              </ds-card>
            }
          </div>

          @if (actionsReport(); as ar) {
            <ds-card elevation="xs" class="wl-card" id="suggestions">
              <div class="wl-card__head">
                <div>
                  <h2 class="wl-card__title" id="wl-actions">Suggestions d’action</h2>
                  <p class="wl-card__hint">Trois règles tirées de ces constats, évaluées toutes les 15 minutes sur les dossiers ouverts. La mesure compare les dossiers dont la situation a été corrigée aux autres, une fois clos.</p>
                </div>
              </div>
              <div class="wl-period" role="group" aria-label="Affichage des suggestions">
                @for (m of modes; track m.value) {
                  <ds-filter-chip [active]="ar.mode === m.value" [disabled]="modeSaving()" (toggled)="setMode(m.value)">{{ m.label }}</ds-filter-chip>
                }
              </div>
              <p class="wl-mode-hint" aria-live="polite">{{ modeHint(ar.mode) }}</p>
              <div class="wl-table-wrap">
                <table class="wl-table" aria-labelledby="wl-actions">
                  <thead>
                    <tr>
                      <th scope="col">Règle</th>
                      <th scope="col" class="num">Déclenchées</th>
                      <th scope="col" class="num">En cours</th>
                      <th scope="col" class="num">Corrigées</th>
                      <th scope="col" class="num">Closes sans correction</th>
                      <th scope="col" class="num">Gain si corrigé</th>
                      <th scope="col" class="num">Gain sinon</th>
                      <th scope="col" class="num"><abbr title="Retours des agents : marquées « C’est fait » / « Pas pertinent »">Faites / écartées</abbr></th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (r of ar.rules; track r.rule) {
                      <tr>
                        <th scope="row">{{ r.label }}</th>
                        <td class="num">{{ r.raised }}</td>
                        <td class="num">{{ r.open }}</td>
                        <td class="num">{{ r.cleared }}</td>
                        <td class="num">{{ r.closedWhileOpen }}</td>
                        <td class="num" [title]="r.clearedClosed + ' dossier(s) clos'">{{ r.wonAfterClearedRate === null ? '—' : rate(r.wonAfterClearedRate) }}</td>
                        <td class="num" [title]="r.openClosed + ' dossier(s) clos'">{{ r.wonWhileOpenRate === null ? '—' : rate(r.wonWhileOpenRate) }}</td>
                        <td class="num">{{ r.shown ? r.done + ' / ' + r.notRelevant : '—' }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
              <p class="wl-note">Suggestions des {{ ar.months }} derniers mois. Un taux de gain n’est donné qu’à partir de {{ ar.minSample }} dossiers clos ; « — » sinon. Les retours (« C’est fait », « Pas pertinent ») ne comptent qu’une fois les suggestions affichées.</p>
            </ds-card>
          }

          @if (scoreEnabled) {
            <app-conversion-score-report />
          }

          <p class="wl-footnote">
            Dossiers clos du {{ sinceLabel() }} à aujourd'hui. Un taux n'est donné qu'à partir de {{ d.minSample }} dossiers clos.
            Premier contact : premier message envoyé ou première action notée dans Atlas (un appel non noté n'est pas vu).
            Repère de prix : prix au m² médian des annonces publiées comparables aujourd'hui (même ville, même transaction, même type de bien).
            Raisons : référentiel de clôture, modifiable dans les <a routerLink="/workflow-admin">workflows</a>.
          </p>
        }
      }
    </div>
  `,
  styles: [`
    .wl-page { gap: var(--ds-space-6); }
    .wl-period { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .wl-period__label { font-size: var(--ds-text-sm); color: var(--ds-text-muted); margin-inline-end: var(--ds-space-1); }
    .wl-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-4); }
    .wl-callout { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .wl-groups { display: grid; grid-template-columns: repeat(auto-fit, minmax(320px, 1fr)); gap: var(--ds-space-4); }
    .wl-reasons { display: grid; grid-template-columns: repeat(auto-fit, minmax(320px, 1fr)); gap: var(--ds-space-4); }
    .wl-card { display: block; }
    .wl-card__head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--ds-space-3); margin-bottom: var(--ds-space-2); }
    .wl-card__title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .wl-card__hint { margin: var(--ds-space-1) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .wl-bars, .wl-stages, .wl-legend { list-style: none; margin: 0; padding: 0; }
    .wl-bars { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .wl-bar { display: grid; grid-template-columns: 1fr 3.5rem 3.5rem; align-items: center; column-gap: var(--ds-space-3); row-gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .wl-bar--muted .wl-bar__label { color: var(--ds-text-muted); font-style: italic; }
    .wl-bar__label { grid-column: 1 / -1; color: var(--ds-text); }
    .wl-bar__track { position: relative; height: 10px; border-radius: 0 var(--ds-radius-sm) var(--ds-radius-sm) 0; background: var(--ds-surface-offset); overflow: hidden; }
    .wl-bar__fill { position: absolute; inset-block: 0; inset-inline-start: 0; border-radius: 0 4px 4px 0; }
    .wl-bar__fill--won { background: var(--ds-chart-won); }
    .wl-bar__fill--lost { background: var(--ds-chart-lost); }
    .wl-bar__value { text-align: end; font-weight: 600; color: var(--ds-text); font-variant-numeric: tabular-nums; }
    .wl-bar__count { text-align: end; color: var(--ds-text-muted); font-variant-numeric: tabular-nums; }
    .wl-bar__small { grid-column: 1 / -1; color: var(--ds-text-muted); font-size: var(--ds-text-xs); }
    .wl-legend { display: flex; gap: var(--ds-space-4); align-items: center; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .wl-legend li { display: inline-flex; align-items: center; gap: var(--ds-space-2); }
    .wl-swatch { width: 12px; height: 12px; border-radius: 3px; }
    .wl-swatch--won { background: var(--ds-chart-won); }
    .wl-swatch--lost { background: var(--ds-chart-lost); }
    .wl-stages { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .wl-stage { display: grid; grid-template-columns: minmax(120px, 11rem) 1fr; gap: var(--ds-space-3); align-items: center; font-size: var(--ds-text-sm); }
    .wl-stage__label { color: var(--ds-text); }
    .wl-stage__bars { display: flex; flex-direction: column; gap: 2px; }
    .wl-stage__row { display: grid; grid-template-columns: 1fr 9rem; gap: var(--ds-space-3); align-items: center; }
    .wl-stage__value { text-align: end; color: var(--ds-text); font-variant-numeric: tabular-nums; font-size: var(--ds-text-xs); }
    .wl-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .wl-note, .wl-muted { margin: var(--ds-space-3) 0 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .wl-footnote { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); line-height: 1.6; }
    .wl-footnote a { color: var(--ds-marine); padding: 0; min-height: 0; min-width: 0; display: inline; }
    .wl-error { margin: 0; color: var(--ds-error); }
    .wl-mode-hint { margin: var(--ds-space-2) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .wl-table-wrap { overflow-x: auto; }
    .wl-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .wl-table th, .wl-table td { padding: var(--ds-space-2) var(--ds-space-3); border-bottom: 1px solid var(--ds-border); text-align: start; color: var(--ds-text); }
    .wl-table thead th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); white-space: nowrap; }
    .wl-table tbody th { font-weight: 500; }
    .wl-table abbr { text-decoration: none; cursor: help; }
    .wl-table .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    @media (max-width: 640px) {
      .wl-stage { grid-template-columns: 1fr; }
      .wl-stage__row { grid-template-columns: 1fr 4.5rem; }
    }
  `],
})
export class WinLossComponent implements OnInit {
  private readonly api = inject(WinLossApiService);
  private readonly actionsApi = inject(NextActionsApiService);
  private readonly features = inject(FeatureService);

  readonly modes = NEXT_ACTION_MODES;
  readonly scoreEnabled = this.features.isEnabled(CONVERSION_SCORE_FEATURE);
  readonly actionsReport = signal<NextActionReport | null>(null);
  readonly modeSaving = signal(false);

  readonly periods = WIN_LOSS_PERIODS;
  readonly months = signal(12);
  readonly data = signal<WinLoss | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);

  readonly rate = formatRate;
  readonly days = formatDays;
  readonly small = smallSampleNote;

  readonly missingReasons = computed(() => {
    const d = this.data();
    return d ? d.closed - Math.round(d.reasonCoverage * d.closed) : 0;
  });

  readonly groups = computed<SegmentGroup[]>(() => {
    const d = this.data();
    if (!d) return [];
    const unknown = d.withoutPriceReference;
    return [
      { id: 'source', title: 'Par source', hint: 'Taux de gain selon l’origine du contact.', segments: d.bySource },
      { id: 'contact', title: 'Par délai du premier contact', hint: 'Temps entre l’arrivée du dossier et le premier message ou la première action notée.', segments: d.byFirstContact },
      {
        id: 'price', title: 'Par écart au repère de prix', hint: 'Prix au m² du bien comparé aux annonces publiées comparables.', segments: d.byPriceGap,
        note: unknown > 0 ? `${unknown} dossier${unknown > 1 ? 's' : ''} sans repère : pas de bien lié, ou moins de 3 annonces comparables.` : undefined,
      },
    ];
  });

  readonly reasonGroups = computed(() => {
    const d = this.data();
    return [
      { id: 'lost', title: 'Raisons de perte', hint: 'Part des dossiers perdus, par raison indiquée à la clôture.', reasons: d?.lostReasons ?? [] as WinLossReason[] },
      { id: 'won', title: 'Raisons de gain', hint: 'Part des dossiers gagnés, par raison indiquée à la clôture.', reasons: d?.wonReasons ?? [] as WinLossReason[] },
    ];
  });

  private readonly maxStageDays = computed(() => {
    const values = (this.data()?.stages ?? []).flatMap(s => [s.wonMedianDays ?? 0, s.lostMedianDays ?? 0]);
    return Math.max(1, ...values);
  });

  readonly sinceLabel = computed(() => {
    const since = this.data()?.since;
    return since ? new Date(since + 'T00:00:00').toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' }) : '';
  });

  ngOnInit(): void {
    this.load();
    if (this.features.isEnabled(NEXT_ACTIONS_FEATURE)) {
      this.actionsApi.report(12).subscribe({ next: r => this.actionsReport.set(r), error: () => this.actionsReport.set(null) });
    }
  }

  modeHint(mode: NextActionMode): string {
    return this.modes.find(m => m.value === mode)?.hint ?? '';
  }

  setMode(mode: NextActionMode): void {
    if (this.actionsReport()?.mode === mode) return;
    this.modeSaving.set(true);
    this.actionsApi.setMode(mode).subscribe({
      next: r => { this.actionsReport.set(r); this.modeSaving.set(false); },
      error: () => this.modeSaving.set(false),
    });
  }

  select(months: number): void {
    if (this.months() === months) return;
    this.months.set(months);
    this.load();
  }

  stageWidth(value: number | null): number {
    return value === null ? 0 : (value / this.maxStageDays()) * 100;
  }

  stageGap(count: number): string {
    return count === 0 ? 'aucun' : `${count} dossier${count > 1 ? 's' : ''}, trop peu`;
  }

  private load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.get(this.months()).subscribe({
      next: d => { this.data.set(d); this.loading.set(false); },
      error: () => { this.loading.set(false); this.error.set('Analyse indisponible. Réessayez dans un instant.'); },
    });
  }
}
