import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DsCardComponent, DsFilterChipComponent } from '../../design-system';
import { NextActionMode } from '../../services/next-actions-api.service';
import {
  CONVERSION_LEVEL_LABELS,
  CONVERSION_SCORE_MODES,
  ConversionLevel,
  ConversionScoreApiService,
  ConversionScoreReport,
  outOfTen,
} from '../../services/conversion-score-api.service';
import { formatRate } from '../../services/win-loss-api.service';

/**
 * Section « Chances de conclure » de la page Gagnés / perdus : où en est le modèle commun (assez
 * de dossiers clos, entraîné, refusé, en service), ce que valent ses notes face à l'issue réelle
 * des dossiers de l'agence, et le mode d'affichage choisi par l'agence.
 */
@Component({
  selector: 'app-conversion-score-report',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsCardComponent, DsFilterChipComponent],
  template: `
    @if (report(); as r) {
      <ds-card elevation="xs" class="cr" id="chances">
        <h2 class="cr-title" id="cr-title">Chances de conclure</h2>
        <p class="cr-hint">Une note sur 10 des chances de gagner chaque dossier ouvert, donnée par le modèle commun Atlas appris sur les dossiers clos de toute la plateforme. Elle n'est utilisée que si elle fait mieux que la moyenne.</p>

        <div class="cr-modes" role="group" aria-label="Affichage des chances de conclure">
          @for (m of modes; track m.value) {
            <ds-filter-chip [active]="r.mode === m.value" [disabled]="saving()" (toggled)="setMode(m.value)">{{ m.label }}</ds-filter-chip>
          }
        </div>
        <p class="cr-mode-hint" aria-live="polite">{{ modeHint(r.mode) }}</p>

        <h3 class="cr-sub">Le modèle</h3>
        @switch (r.model.state) {
          @case ('NOT_ENOUGH_DATA') {
            <p class="cr-text">Pas encore entraîné : <strong>{{ learnable() }}</strong> dossiers clos exploitables sur la plateforme, il en faut {{ r.model.minSamples }}, dont au moins {{ r.model.minPerClass }} gagnés et {{ r.model.minPerClass }} perdus ({{ r.model.learnableWon }} gagnés, {{ r.model.learnableLost }} perdus aujourd'hui).</p>
            <div class="cr-meter" aria-hidden="true"><span [style.width.%]="progress()"></span></div>
            <p class="cr-note">Un dossier clos compte quand il a été suivi au moins 72 h dans Atlas : ses premiers échanges sont alors connus.</p>
          }
          @case ('WAITING_TRAINING') {
            <p class="cr-text">Assez de dossiers clos ({{ learnable() }}) : le modèle sera entraîné au prochain cycle, puis gardé seulement s'il fait mieux que la moyenne.</p>
          }
          @case ('REJECTED') {
            <p class="cr-text">Le dernier entraînement (le {{ r.model.lastRejected?.trainedAt | date: 'd MMMM y' }}) ne faisait pas mieux que la moyenne : il n'est pas utilisé, aucune note n'est donnée.</p>
            <p class="cr-note">{{ r.model.lastRejected?.reasons }}</p>
          }
          @case ('ACTIVE') {
            <p class="cr-text">
              Modèle du {{ r.model.trainedAt | date: 'd MMMM y' }}, appris sur {{ r.model.trainingDataSize }} dossiers clos.
              @if (r.model.auc !== null) {
                Entre un dossier gagné et un perdu pris au hasard, il donne la meilleure note au gagné <strong>{{ pct(r.model.auc) }} fois sur 100</strong>.
              }
              @if (r.model.brierSkill !== null) {
                Ses probabilités sont {{ pct(r.model.brierSkill) }}&nbsp;% plus justes que la moyenne seule ({{ outOfTen(r.model.baseRate) }}).
              }
            </p>
            @if (r.model.reliability.length) {
              <div class="cr-table-wrap">
                <table class="cr-table" aria-label="Fiabilité du modèle sur les dossiers de contrôle">
                  <thead><tr><th scope="col">Note annoncée</th><th scope="col" class="num">Dossiers</th><th scope="col" class="num">Annoncé en moyenne</th><th scope="col" class="num">Gagnés en réalité</th></tr></thead>
                  <tbody>
                    @for (b of r.model.reliability; track b.from) {
                      <tr>
                        <th scope="row">{{ outOfTen(b.from) }} à {{ outOfTen(b.to) }}</th>
                        <td class="num">{{ b.count }}</td>
                        <td class="num">{{ b.count >= r.minSample ? rate(b.predicted) : '—' }}</td>
                        <td class="num">{{ b.count >= r.minSample ? rate(b.observed) : '—' }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
              <p class="cr-note">Dossiers mis de côté à l'entraînement pour contrôler le modèle : quand il annonce 30 %, environ 3 dossiers sur 10 devraient être gagnés. Taux donnés à partir de {{ r.minSample }} dossiers par tranche.</p>
            }
          }
        }

        <h3 class="cr-sub">Dans votre agence</h3>
        @if (r.production.closed === 0) {
          <p class="cr-text">Aucun dossier noté n'est encore clos. Les notes sont confrontées à l'issue réelle au fil des clôtures{{ r.mode === 'SHADOW' ? ', en observation comme en affichage' : '' }}.</p>
        } @else {
          <div class="cr-table-wrap">
            <table class="cr-table" aria-label="Notes comparées à l'issue réelle des dossiers de l'agence">
              <thead><tr><th scope="col">Chances annoncées</th><th scope="col" class="num">Dossiers clos</th><th scope="col" class="num">Annoncé en moyenne</th><th scope="col" class="num">Taux de gain réel</th></tr></thead>
              <tbody>
                @for (l of r.production.levels; track l.level) {
                  <tr>
                    <th scope="row">{{ levelLabel(l.level) }}</th>
                    <td class="num">{{ l.closed }}</td>
                    <td class="num">{{ rate(l.meanPredicted) }}</td>
                    <td class="num">{{ rate(l.winRate) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          @if (r.production.brier !== null && r.production.brierBaseline !== null) {
            <p class="cr-text" [class.cr-warn]="r.production.brier >= r.production.brierBaseline">{{ verdict(r.production.brier, r.production.brierBaseline) }}</p>
          }
          <p class="cr-note">{{ r.production.closed }} dossier{{ r.production.closed > 1 ? 's' : '' }} noté{{ r.production.closed > 1 ? 's' : '' }} puis clos sur {{ r.months }} mois. Un taux n'est donné qu'à partir de {{ r.minSample }} dossiers clos ; « — » sinon.</p>
        }
      </ds-card>
    }
  `,
  styles: [`
    .cr { display: block; }
    .cr-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .cr-hint { margin: var(--ds-space-1) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); max-width: 80ch; }
    .cr-modes { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .cr-mode-hint { margin: var(--ds-space-2) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cr-sub { margin: var(--ds-space-5) 0 var(--ds-space-2); font-size: var(--ds-text-xs); font-weight: 700; letter-spacing: 0.04em; text-transform: uppercase; color: var(--ds-text-muted); }
    .cr-text { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text); max-width: 80ch; line-height: 1.6; }
    .cr-warn { color: var(--ds-error); }
    .cr-note { margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .cr-meter { height: 8px; max-width: 420px; border-radius: 4px; background: var(--ds-surface-offset); overflow: hidden; }
    .cr-meter span { display: block; height: 100%; border-radius: 4px; background: var(--ds-marine); }
    .cr-table-wrap { overflow-x: auto; }
    .cr-table { width: 100%; max-width: 640px; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .cr-table th, .cr-table td { padding: var(--ds-space-2) var(--ds-space-3); border-bottom: 1px solid var(--ds-border); text-align: start; color: var(--ds-text); }
    .cr-table thead th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); white-space: nowrap; }
    .cr-table tbody th { font-weight: 500; white-space: nowrap; }
    .cr-table .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
  `],
})
export class ConversionScoreReportComponent implements OnInit {
  private readonly api = inject(ConversionScoreApiService);

  readonly modes = CONVERSION_SCORE_MODES;
  readonly report = signal<ConversionScoreReport | null>(null);
  readonly saving = signal(false);
  readonly rate = formatRate;
  readonly outOfTen = outOfTen;

  readonly learnable = computed(() => {
    const m = this.report()?.model;
    return m ? m.learnableWon + m.learnableLost : 0;
  });

  readonly progress = computed(() => {
    const m = this.report()?.model;
    return m && m.minSamples > 0 ? Math.min(100, (this.learnable() / m.minSamples) * 100) : 0;
  });

  ngOnInit(): void {
    this.api.report(12).subscribe({ next: r => this.report.set(r), error: () => this.report.set(null) });
  }

  modeHint(mode: NextActionMode): string {
    return this.modes.find(m => m.value === mode)?.hint ?? '';
  }

  setMode(mode: NextActionMode): void {
    if (this.report()?.mode === mode) return;
    this.saving.set(true);
    this.api.setMode(mode).subscribe({
      next: r => { this.report.set(r); this.saving.set(false); },
      error: () => this.saving.set(false),
    });
  }

  levelLabel(level: ConversionLevel): string {
    return CONVERSION_LEVEL_LABELS[level];
  }

  pct(v: number | null): number {
    return v === null ? 0 : Math.round(v * 100);
  }

  verdict(brier: number, baseline: number): string {
    return brier < baseline
      ? `Ici, les notes sont plus justes que la moyenne seule (écart quadratique ${brier.toLocaleString('fr-FR')} contre ${baseline.toLocaleString('fr-FR')}).`
      : `Ici, les notes ne font pas mieux que la moyenne seule (écart quadratique ${brier.toLocaleString('fr-FR')} contre ${baseline.toLocaleString('fr-FR')}) : gardez le mode Observation.`;
  }
}
