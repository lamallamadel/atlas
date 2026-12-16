import { ChangeDetectionStrategy, Component, OnChanges, Input, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DsBadgeComponent, DsCardComponent } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import {
  CONVERSION_LEVEL_LABELS,
  ConversionLevel,
  ConversionScore,
  ConversionScoreApiService,
  outOfTen,
} from '../../services/conversion-score-api.service';

const SHOWN = new Set(['READY', 'TOO_EARLY', 'UNAVAILABLE']);

/**
 * Carte « Chances de conclure » de la fiche dossier : la note du modèle commun, comparée à la
 * moyenne, et ce qui pèse pour ce dossier. Rien n'est affiché tant que l'agence garde le score en
 * observation, sans modèle en service, ou pour un dossier clos.
 */
@Component({
  selector: 'app-dossier-conversion-score',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent, DsCardComponent],
  template: `
    @if (score(); as s) {
      <ds-card [pad]="true" elevation="xs">
        <section class="cs" aria-labelledby="cs-title">
          <div class="cs-head">
            <h3 class="cs-title" id="cs-title">Chances de conclure</h3>
            @if (s.status === 'READY' && s.level) {
              <ds-badge [status]="badge(s.level)">{{ levelLabel(s.level) }}</ds-badge>
            }
          </div>
          @switch (s.status) {
            @case ('READY') {
              <p class="cs-value">Environ <strong>{{ outOfTen(s.probability) }}</strong></p>
              @if (s.baseRate !== null) {
                <div class="cs-meter" aria-hidden="true">
                  <span class="cs-meter__fill" [style.width.%]="pct(s.probability)"></span>
                  <span class="cs-meter__mark" [style.inset-inline-start.%]="pct(s.baseRate)"></span>
                </div>
                <p class="cs-muted">Moyenne des dossiers comparables : {{ outOfTen(s.baseRate) }}.</p>
              }
              <details class="cs-details">
              <summary>Ce qui pèse pour ce dossier</summary>
              @if (s.factors.length) {
                <ul class="cs-factors">
                  @for (f of s.factors; track f.feature) {
                    <li class="cs-factor" [class.cs-factor--down]="f.direction === 'DOWN'">
                      <span class="cs-factor__icon" aria-hidden="true">{{ f.direction === 'UP' ? '▲' : '▼' }}</span>
                      <span class="cs-sr">{{ f.direction === 'UP' ? 'Joue pour :' : 'Joue contre :' }}</span>
                      <span>{{ f.label }}</span>
                    </li>
                  }
                </ul>
              }
              <p class="cs-note">
                Estimation du modèle commun Atlas, appris sur les dossiers clos de la plateforme@if (s.modelTrainedAt) { (mis à jour le {{ s.modelTrainedAt | date: 'd MMM y' }})}.
                À croiser avec ce que vous savez du client.
              </p>
              </details>
            }
            @case ('TOO_EARLY') {
              <p class="cs-muted">Disponible le {{ s.availableAt | date: "d MMM 'à' HH'h'mm" }} : la note s'appuie sur les 72 premières heures du dossier.</p>
            }
            @default {
              <p class="cs-muted">Note indisponible pour le moment.</p>
            }
          }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    .cs { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-6); }
    .cs-meter { flex: 0 1 180px; }
    .cs-details { flex: 1 1 100%; font-size: var(--ds-text-sm); }
    .cs-details summary { cursor: pointer; min-height: 32px; display: list-item; color: var(--ds-marine); font-weight: 600; }
    .cs-details > * + * { margin-top: var(--ds-space-2); }
    .cs-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .cs-title { margin: 0; font-size: 14px; font-weight: 700; color: var(--ds-marine); }
    .cs-value { margin: 0; font-size: var(--ds-text-lg); color: var(--ds-text); }
    .cs-value strong { font-size: var(--ds-text-xl); font-weight: 800; font-variant-numeric: tabular-nums; }
    .cs-meter { position: relative; height: 8px; border-radius: 4px; background: var(--ds-surface-offset); }
    .cs-meter__fill { position: absolute; inset-block: 0; inset-inline-start: 0; border-radius: 4px; background: var(--ds-marine); }
    .cs-meter__mark { position: absolute; top: -4px; bottom: -4px; width: 2px; margin-inline-start: -1px; background: var(--ds-text); }
    .cs-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cs-factors { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .cs-factor { display: grid; grid-template-columns: 1rem 1fr; gap: var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .cs-factor__icon { font-size: 10px; line-height: 1.7; color: var(--ds-chart-won); }
    .cs-factor--down .cs-factor__icon { color: var(--ds-chart-lost); }
    .cs-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .cs-factor .cs-sr + span { grid-column: 2; }
    .cs-note { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class DossierConversionScoreComponent implements OnChanges {
  private readonly api = inject(ConversionScoreApiService);

  @Input({ required: true }) dossierId!: number;

  readonly score = signal<ConversionScore | null>(null);
  readonly outOfTen = outOfTen;

  ngOnChanges(): void {
    this.score.set(null);
    if (!this.dossierId) return;
    this.api.forDossier(this.dossierId).subscribe({
      next: s => this.score.set(SHOWN.has(s.status) ? s : null),
      error: () => this.score.set(null),
    });
  }

  levelLabel(level: ConversionLevel): string {
    return CONVERSION_LEVEL_LABELS[level];
  }

  badge(level: ConversionLevel): DsBadgeStatus {
    return level === 'HIGH' ? 'success' : level === 'LOW' ? 'warning' : 'info';
  }

  pct(p: number | null): number {
    return p === null ? 0 : Math.max(0, Math.min(100, p * 100));
  }
}
