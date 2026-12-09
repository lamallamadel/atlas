import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DsCardComponent, DsSelectComponent, DsSkeletonComponent } from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { ApiUsageStats, DeveloperPortalApiService } from '../../services/developer-portal-api.service';

type Period = 7 | 30 | 90;

/** Hauteur utile du graphique (px), largeur calculée par le nombre de jours. */
const CHART_H = 120;

/**
 * Paramètres → Accès API → Utilisation : appels de l'API publique de l'agence sur 7, 30 ou 90
 * jours (par jour, par route, par clé), erreurs, refus par la limite de la clé et temps de réponse.
 * Tout vient des appels réellement comptés par le serveur ; rien n'est estimé.
 */
@Component({
  selector: 'app-utilisation-api',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, FormsModule, DsCardComponent, DsSelectComponent, DsSkeletonComponent],
  template: `
    <section class="us-block" aria-labelledby="api-usage-title">
      <div class="us-head">
        <h2 id="api-usage-title" class="us-title">Utilisation de l’API</h2>
        <ds-select class="us-period" label="Période" [options]="periods" [ngModel]="days()" (ngModelChange)="setDays($event)" name="period"></ds-select>
      </div>

      @if (error()) {
        <p class="us-muted" role="alert">Statistiques indisponibles pour le moment.</p>
      } @else if (!stats()) {
        <ds-skeleton variant="rect" height="140px"></ds-skeleton>
      } @else if (stats(); as s) {
        <ul class="us-tiles" aria-label="Totaux de la période">
          <li class="us-tile"><span class="us-tile__label">Appels</span><span class="us-tile__value">{{ s.totals.requests | number:'1.0-0':'fr-FR' }}</span></li>
          <li class="us-tile">
            <span class="us-tile__label">En erreur</span>
            <span class="us-tile__value">{{ s.totals.errors | number:'1.0-0':'fr-FR' }}</span>
            @if (s.totals.requests) { <span class="us-tile__sub">{{ errorRate() }} des appels</span> }
          </li>
          <li class="us-tile">
            <span class="us-tile__label">Refusés par la limite</span>
            <span class="us-tile__value">{{ s.totals.rateLimited | number:'1.0-0':'fr-FR' }}</span>
            <span class="us-tile__sub">réponse 429, comptés dans les erreurs</span>
          </li>
          <li class="us-tile">
            <span class="us-tile__label">Temps de réponse moyen</span>
            <span class="us-tile__value">{{ s.totals.avgResponseMs === null ? '—' : (s.totals.avgResponseMs | number:'1.0-0':'fr-FR') + ' ms' }}</span>
          </li>
        </ul>

        @if (!s.totals.requests) {
          <p class="us-muted">Aucun appel de l’API sur cette période. Les appels faits avec une clé de l’agence apparaissent ici le jour même.</p>
        } @else {
          <ds-card [pad]="true">
            <h3 class="us-sub">Appels par jour</h3>
            <div class="us-chart" role="img" [attr.aria-label]="chartLabel()">
              <svg [attr.viewBox]="'0 0 ' + chartWidth() + ' ' + (chartH + 4)" preserveAspectRatio="none" aria-hidden="true">
                <line class="us-axis" x1="0" [attr.y1]="chartH" [attr.x2]="chartWidth()" [attr.y2]="chartH"></line>
                @for (d of s.daily; track d.date; let i = $index) {
                  <g class="us-bar" (mouseenter)="hover.set(i)" (mouseleave)="hover.set(null)">
                    <rect class="us-hit" [attr.x]="i * step()" y="0" [attr.width]="step()" [attr.height]="chartH"></rect>
                    @if (d.requests) {
                      <rect class="us-fill" [attr.x]="i * step() + 1" [attr.y]="chartH - barH(d.requests)" [attr.width]="step() - 2" [attr.height]="barH(d.requests)" rx="2"></rect>
                    }
                  </g>
                }
              </svg>
              @if (hover() !== null) {
                <p class="us-tip" role="status">{{ s.daily[hover()!].date | date:'EEEE d MMMM':'':'fr-FR' }} : {{ s.daily[hover()!].requests }} appel(s), {{ s.daily[hover()!].errors }} en erreur</p>
              }
              <div class="us-scale"><span>{{ s.from | date:'d MMM':'':'fr-FR' }}</span><span>max {{ max() }} / jour</span><span>{{ s.to | date:'d MMM':'':'fr-FR' }}</span></div>
            </div>
            <details class="us-table-toggle">
              <summary>Voir les chiffres par jour</summary>
              <table class="us-table">
                <caption class="us-sr">Appels par jour</caption>
                <thead><tr><th scope="col">Jour</th><th scope="col">Appels</th><th scope="col">En erreur</th><th scope="col">Refusés par la limite</th></tr></thead>
                <tbody>
                  @for (d of activeDays(); track d.date) {
                    <tr><th scope="row">{{ d.date | date:'d MMMM y':'':'fr-FR' }}</th><td>{{ d.requests }}</td><td>{{ d.errors }}</td><td>{{ d.rateLimited }}</td></tr>
                  }
                </tbody>
              </table>
            </details>
          </ds-card>

          <ds-card [pad]="true">
            <h3 class="us-sub">Routes les plus appelées</h3>
            <table class="us-table">
              <thead><tr><th scope="col">Route</th><th scope="col">Appels</th><th scope="col">En erreur</th><th scope="col">Temps moyen</th></tr></thead>
              <tbody>
                @for (r of s.endpoints; track r.endpoint) {
                  <tr>
                    <th scope="row"><code>{{ r.endpoint }}</code></th>
                    <td>{{ r.requests }}</td>
                    <td>{{ r.errors }}</td>
                    <td>{{ r.avgResponseMs === null ? '—' : (r.avgResponseMs | number:'1.0-0':'fr-FR') + ' ms' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </ds-card>
        }

        @if (s.keys.length) {
          <ds-card [pad]="true">
            <h3 class="us-sub">Par clé</h3>
            <table class="us-table">
              <thead><tr><th scope="col">Clé</th><th scope="col">Appels</th><th scope="col">En erreur</th><th scope="col">Refusés par la limite</th><th scope="col">Limite</th><th scope="col">Dernier appel</th></tr></thead>
              <tbody>
                @for (k of s.keys; track k.id) {
                  <tr>
                    <th scope="row">{{ k.name }} <code>{{ k.prefix }}…</code></th>
                    <td>{{ k.requests }}</td>
                    <td>{{ k.errors }}</td>
                    <td>{{ k.rateLimited }}</td>
                    <td>{{ k.limitPerMinute | number:'1.0-0':'fr-FR' }} / min</td>
                    <td>{{ k.lastUsedAt ? (k.lastUsedAt | date:'d MMM y, HH:mm':'':'fr-FR') : 'jamais' }}</td>
                  </tr>
                }
              </tbody>
            </table>
            <p class="us-muted">Au-delà de sa limite par minute, une clé reçoit une réponse 429 et doit réessayer une minute plus tard.</p>
          </ds-card>
        }
      }
    </section>
  `,
  styles: [`
    :host { display: block; }
    .us-block { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .us-head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: flex-end; gap: var(--ds-space-3); }
    .us-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .us-period { width: 12rem; }
    .us-sub { margin: 0 0 var(--ds-space-3); font-size: var(--ds-text-base); color: var(--ds-text); }
    .us-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .us-tiles { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--ds-space-3); }
    .us-tile { padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .us-tile__label { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .us-tile__value { font-family: var(--ds-font-display); font-size: var(--ds-text-xl); color: var(--ds-text); font-variant-numeric: tabular-nums; }
    .us-tile__sub { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .us-chart svg { display: block; width: 100%; height: 124px; }
    .us-axis { stroke: var(--ds-border); stroke-width: 1; vector-effect: non-scaling-stroke; }
    .us-hit { fill: transparent; }
    .us-fill { fill: var(--ds-primary); }
    .us-bar:hover .us-fill { fill: var(--ds-marine-hover, var(--ds-primary)); }
    .us-tip { margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .us-scale { display: flex; justify-content: space-between; margin-top: var(--ds-space-1); font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .us-table-toggle { margin-top: var(--ds-space-3); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .us-table-toggle summary { cursor: pointer; }
    .us-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .us-table th, .us-table td { text-align: start; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-border); font-weight: 400; }
    .us-table thead th { font-weight: 600; color: var(--ds-text-muted); font-size: var(--ds-text-xs); }
    .us-table td { font-variant-numeric: tabular-nums; }
    .us-table code { font-size: var(--ds-text-xs); overflow-wrap: anywhere; }
    .us-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  `],
})
export class UtilisationApiComponent implements OnInit {
  private readonly api = inject(DeveloperPortalApiService);

  readonly chartH = CHART_H;
  readonly periods: DsSelectOption[] = [
    { value: 7, label: '7 derniers jours' },
    { value: 30, label: '30 derniers jours' },
    { value: 90, label: '90 derniers jours' },
  ];
  readonly days = signal<Period>(30);
  readonly stats = signal<ApiUsageStats | null>(null);
  readonly error = signal(false);
  readonly hover = signal<number | null>(null);

  readonly max = computed(() => Math.max(1, ...(this.stats()?.daily ?? []).map(d => d.requests)));
  readonly step = computed(() => (this.stats()?.days ?? 30) > 30 ? 6 : 12);
  readonly chartWidth = computed(() => (this.stats()?.daily.length ?? 0) * this.step());
  readonly activeDays = computed(() => (this.stats()?.daily ?? []).filter(d => d.requests > 0).reverse());
  readonly errorRate = computed(() => {
    const t = this.stats()?.totals;
    if (!t || !t.requests) return '';
    return new Intl.NumberFormat('fr-FR', { style: 'percent', maximumFractionDigits: 1 }).format(t.errors / t.requests);
  });
  readonly chartLabel = computed(() => {
    const s = this.stats();
    if (!s) return '';
    const busiest = s.daily.reduce((a, b) => (b.requests > a.requests ? b : a), s.daily[0]);
    return `Appels par jour sur ${s.days} jours : ${s.totals.requests} au total, au plus ${busiest.requests} le ${new Date(busiest.date + 'T00:00:00').toLocaleDateString('fr-FR', { day: 'numeric', month: 'long' })}.`;
  });

  ngOnInit(): void { this.load(); }

  setDays(value: Period | string): void {
    const d = Number(value) as Period;
    if (d === this.days()) return;
    this.days.set(d);
    this.load();
  }

  barH(requests: number): number {
    return Math.max(2, Math.round((requests / this.max()) * (CHART_H - 4)));
  }

  private load(): void {
    this.stats.set(null);
    this.error.set(false);
    this.hover.set(null);
    this.api.getUsageStats(this.days()).subscribe({
      next: s => this.stats.set(s),
      error: () => this.error.set(true),
    });
  }
}
