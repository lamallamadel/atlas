import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import {
  DsCardComponent,
  DsEmptyStateComponent,
  DsFilterChipComponent,
  DsSkeletonComponent,
  KpiCardComponent,
  PageHeaderComponent,
} from '../../design-system';
import type { DsTrend } from '../../design-system/patterns/kpi-card/kpi-card.component';
import {
  JOURNEY_PERIODS,
  Journey,
  JourneyApiService,
  JourneyBreakdown,
  JourneyStep,
  formatMinutes,
  pointsDelta,
} from '../../services/journey-api.service';
import { formatRate } from '../../services/win-loss-api.service';

/**
 * Parcours des dossiers (phase 6) : les dossiers arrivés sur la période, suivis étape par étape
 * jusqu'à la signature, comparés à la période précédente, par source et par agent. Mesure l'effet
 * des phases 1 à 5 (premier contact, visites en ligne, suggestions, dernier kilomètre).
 */
@Component({
  selector: 'app-journey',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsCardComponent, DsEmptyStateComponent, DsFilterChipComponent, DsSkeletonComponent, KpiCardComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack jr-page">
      <ds-page-header eyebrow="Pilotage" titleBefore="Parcours des" titleAccent="dossiers"
        description="Les dossiers arrivés sur la période, suivis étape par étape jusqu'à la signature, comparés à la période précédente."></ds-page-header>

      <div class="jr-filters">
        <div class="jr-chips" role="group" aria-label="Période d'arrivée des dossiers">
          <span class="jr-chips__label" aria-hidden="true">Arrivés sur</span>
          @for (m of periods; track m) {
            <ds-filter-chip [active]="months() === m" (toggled)="selectPeriod(m)">{{ m === 1 ? 'le dernier mois' : 'les ' + m + ' derniers mois' }}</ds-filter-chip>
          }
        </div>
        @if (sources().length > 1) {
          <div class="jr-chips" role="group" aria-label="Source des dossiers">
            <span class="jr-chips__label" aria-hidden="true">Source</span>
            <ds-filter-chip [active]="source() === null" (toggled)="selectSource(null)">Toutes</ds-filter-chip>
            @for (s of sources(); track s.key) {
              <ds-filter-chip [active]="source() === s.key" (toggled)="selectSource(s.key)">{{ s.label }}</ds-filter-chip>
            }
          </div>
        }
      </div>

      @if (error()) {
        <ds-card elevation="xs"><p class="jr-error" role="alert">{{ error() }}</p></ds-card>
      } @else if (loading() && !data()) {
        <div class="jr-kpis">
          @for (i of [1, 2, 3, 4]; track i) { <ds-kpi-card label="" [loading]="true"></ds-kpi-card> }
        </div>
        <ds-skeleton variant="rect" height="320px"></ds-skeleton>
      } @else if (data(); as d) {
        @if (d.arrived === 0) {
          <ds-card elevation="xs">
            <ds-empty-state icon="filter" title="Aucun dossier arrivé sur la période"
              description="Le parcours apparaît dès que des dossiers arrivent : portail, téléphone, bourse aux mandats ou saisie dans Atlas."></ds-empty-state>
          </ds-card>
        } @else {
          <div class="jr-kpis" [attr.aria-busy]="loading()">
            <ds-kpi-card label="Dossiers arrivés" [value]="d.arrived"
              [delta]="d.previousArrived ? 'période précédente : ' + d.previousArrived : 'aucun sur la période précédente'"
              [trend]="trend(d.arrived, d.previousArrived, true)"></ds-kpi-card>
            <ds-kpi-card label="Premier contact (médian)" [value]="minutes(d.medianFirstContactMinutes)"
              [delta]="d.previousMedianFirstContactMinutes !== null ? 'avant : ' + minutes(d.previousMedianFirstContactMinutes) : 'après l’arrivée du dossier'"
              [trend]="trend(d.medianFirstContactMinutes, d.previousMedianFirstContactMinutes, false)"></ds-kpi-card>
            <ds-kpi-card label="Visite" [value]="rate(share('VISIT'))" [delta]="stepDelta('VISIT')"
              [trend]="stepTrend('VISIT')"></ds-kpi-card>
            <ds-kpi-card label="Gagnés à ce jour" [value]="rate(share('WON'))" [delta]="stepDelta('WON')"
              [trend]="stepTrend('WON')"></ds-kpi-card>
          </div>

          @if (d.recent > 0) {
            <p class="jr-callout">
              {{ d.recent }} dossier{{ d.recent > 1 ? 's' : '' }} sur {{ d.arrived }} arrivé{{ d.recent > 1 ? 's' : '' }} depuis moins de 30 jours : leurs étapes suivantes sont encore à venir. Comparez de préférence des périodes déjà mûres.
            </p>
          }

          <ds-card elevation="xs" class="jr-card">
            <h2 class="jr-card__title" id="jr-funnel">Étape par étape</h2>
            <p class="jr-card__hint">Part des dossiers arrivés qui ont atteint chaque étape. Une étape atteinte compte aussi les précédentes.</p>
            <ul class="jr-legend" aria-hidden="true">
              <li><span class="jr-swatch"></span>Cette période</li>
              <li><span class="jr-tick"></span>Période précédente</li>
            </ul>
            <ol class="jr-funnel" aria-labelledby="jr-funnel">
              @for (s of d.steps; track s.key) {
                <li class="jr-step" [class.jr-step--drop]="d.biggestDrop === s.key">
                  <div class="jr-step__head">
                    <span class="jr-step__label">{{ s.label }}</span>
                    @if (d.biggestDrop === s.key) {
                      <span class="jr-step__flag">Plus gros décrochage</span>
                    }
                  </div>
                  <div class="jr-step__bar" aria-hidden="true">
                    <span class="jr-step__fill" [style.width.%]="pct(s.shareOfBase)"></span>
                    @if (s.previousShare !== null) {
                      <span class="jr-step__prev" [style.inset-inline-start.%]="pct(s.previousShare)" [title]="'Période précédente : ' + rate(s.previousShare)"></span>
                    }
                  </div>
                  <div class="jr-step__value">
                    <strong>{{ s.shareOfBase === null ? s.reached : rate(s.shareOfBase) }}</strong>
                    <span class="jr-muted">{{ s.shareOfBase === null ? '' : s.reached + ' dossier' + (s.reached > 1 ? 's' : '') }}</span>
                  </div>
                  <p class="jr-step__note">
                    {{ stepNote(s) }}
                  </p>
                </li>
              }
            </ol>
            @if (branchNote(); as note) {
              <p class="jr-note">{{ note }}</p>
            }
          </ds-card>

          <ds-card elevation="xs" class="jr-card">
            <h2 class="jr-card__title" id="jr-detail">Où les dossiers s'arrêtent</h2>
            <p class="jr-card__hint">Dossiers en cours ou perdus sans aller plus loin que l'étape.</p>
            <div class="jr-table-wrap">
              <table class="jr-table" aria-labelledby="jr-detail">
                <thead>
                  <tr>
                    <th scope="col">Étape</th>
                    <th scope="col" class="num">Atteinte</th>
                    <th scope="col" class="num">Part</th>
                    <th scope="col" class="num">Depuis l’étape précédente</th>
                    <th scope="col" class="num">Délai médian</th>
                    <th scope="col" class="num">En cours ici</th>
                    <th scope="col" class="num">Perdus ici</th>
                  </tr>
                </thead>
                <tbody>
                  @for (s of d.steps; track s.key) {
                    <tr>
                      <th scope="row">{{ s.label }}</th>
                      <td class="num">{{ s.reached }}</td>
                      <td class="num">{{ rate(s.shareOfBase) }}</td>
                      <td class="num">{{ s.key === 'ARRIVED' ? '' : rate(s.fromPrevious) }}</td>
                      <td class="num">{{ s.key === 'ARRIVED' ? '' : delay(s.medianDays) }}</td>
                      <td class="num">{{ s.key === 'WON' ? '' : s.openHere }}</td>
                      <td class="num">{{ s.key === 'WON' ? '' : s.lostHere }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            @if (d.bookedOnline > 0) {
              <p class="jr-note">Dont {{ d.bookedOnline }} dossier{{ d.bookedOnline > 1 ? 's' : '' }} avec une visite réservée en ligne depuis le portail.</p>
            }
          </ds-card>

          <div class="jr-groups">
            @for (g of groups(); track g.id) {
              <ds-card elevation="xs" class="jr-card">
                <h2 class="jr-card__title" [id]="'jr-' + g.id">{{ g.title }}</h2>
                <p class="jr-card__hint">{{ g.hint }}</p>
                <div class="jr-table-wrap">
                  <table class="jr-table" [attr.aria-labelledby]="'jr-' + g.id">
                    <thead>
                      <tr>
                        <th scope="col">{{ g.column }}</th>
                        <th scope="col" class="num">Arrivés</th>
                        <th scope="col" class="num">Contactés</th>
                        <th scope="col" class="num">Visite</th>
                        <th scope="col" class="num">Gagnés</th>
                        <th scope="col" class="num">1<sup>er</sup> contact</th>
                        <th scope="col" class="num">En cours</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (b of g.rows; track b.key) {
                        <tr>
                          <th scope="row">{{ b.label }}</th>
                          <td class="num">{{ b.arrived }}</td>
                          <td class="num">{{ rate(b.contactedRate) }}</td>
                          <td class="num">{{ rate(b.visitRate) }}</td>
                          <td class="num">{{ rate(b.wonRate) }}</td>
                          <td class="num">{{ minutes(b.medianFirstContactMinutes) }}</td>
                          <td class="num">{{ b.open }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              </ds-card>
            }
          </div>

          <p class="jr-footnote">
            Dossiers arrivés du {{ sinceLabel() }} à aujourd'hui, démos de la plateforme exclues ; période précédente de même durée juste avant.
            Contacté : premier message envoyé ou première action notée dans Atlas. Visite : étape de visite ou rendez-vous créé.
            Étapes lues dans l'historique des statuts. Un taux ou un délai n'est donné qu'à partir de {{ d.minSample }} dossiers ; « — » sinon.
          </p>
        }
      }
    </div>
  `,
  styles: [`
    .jr-filters { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .jr-chips { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .jr-chips__label { font-size: var(--ds-text-sm); color: var(--ds-text-muted); margin-inline-end: var(--ds-space-1); min-width: 5.5rem; }
    .jr-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-4); }
    .jr-callout { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .jr-card { display: block; }
    .jr-card__title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .jr-card__hint { margin: var(--ds-space-1) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .jr-legend { list-style: none; margin: 0 0 var(--ds-space-4); padding: 0; display: flex; gap: var(--ds-space-5); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .jr-legend li { display: inline-flex; align-items: center; gap: var(--ds-space-2); }
    .jr-swatch { width: 14px; height: 10px; border-radius: 2px; background: var(--ds-marine); }
    .jr-tick { width: 2px; height: 14px; background: var(--ds-text); }
    .jr-funnel { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .jr-step { display: grid; grid-template-columns: minmax(140px, 12rem) 1fr 7.5rem; grid-template-areas: "head bar value" ". note note"; align-items: center; column-gap: var(--ds-space-4); row-gap: 2px; }
    .jr-step__head { grid-area: head; display: flex; flex-direction: column; gap: 2px; }
    .jr-step__label { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .jr-step__flag { align-self: flex-start; font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text); background: var(--ds-warning-hl); padding: 1px var(--ds-space-2); border-radius: var(--ds-radius-sm); }
    .jr-step__bar { grid-area: bar; position: relative; height: 14px; border-radius: 0 4px 4px 0; background: var(--ds-surface-offset); }
    .jr-step__fill { position: absolute; inset-block: 0; inset-inline-start: 0; border-radius: 0 4px 4px 0; background: var(--ds-marine); }
    .jr-step__prev { position: absolute; top: -4px; bottom: -4px; width: 2px; margin-inline-start: -1px; background: var(--ds-text); }
    .jr-step__value { grid-area: value; display: flex; flex-direction: column; align-items: flex-end; font-variant-numeric: tabular-nums; }
    .jr-step__value strong { font-size: var(--ds-text-base); color: var(--ds-text); }
    .jr-step__note { grid-area: note; margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .jr-muted { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .jr-note { margin: var(--ds-space-4) 0 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .jr-groups { display: grid; grid-template-columns: 1fr; gap: var(--ds-space-4); }
    .jr-table-wrap { overflow-x: auto; }
    .jr-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .jr-table th, .jr-table td { padding: var(--ds-space-2) var(--ds-space-3); border-bottom: 1px solid var(--ds-border); text-align: start; color: var(--ds-text); }
    .jr-table thead th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); white-space: nowrap; }
    .jr-table tbody th { font-weight: 500; }
    .jr-table .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .jr-footnote { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); line-height: 1.6; }
    .jr-error { margin: 0; color: var(--ds-error); }
    @media (max-width: 720px) {
      .jr-step { grid-template-columns: 1fr 5.5rem; grid-template-areas: "head value" "bar bar" "note note"; }
    }
  `],
})
export class JourneyComponent implements OnInit {
  private readonly api = inject(JourneyApiService);

  readonly periods = JOURNEY_PERIODS;
  readonly months = signal(3);
  readonly source = signal<string | null>(null);
  readonly data = signal<Journey | null>(null);
  /** Sources vues sans filtre : la liste des puces ne rétrécit pas quand on en choisit une. */
  readonly sources = signal<{ key: string; label: string }[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);

  readonly rate = formatRate;
  readonly minutes = formatMinutes;

  readonly groups = computed(() => {
    const d = this.data();
    if (!d) return [];
    const out = [];
    if (this.source() === null && d.bySource.length > 1) {
      out.push({ id: 'source', title: 'Par source', column: 'Source', hint: 'Parcours des dossiers selon leur origine.', rows: d.bySource as JourneyBreakdown[] });
    }
    out.push({ id: 'agent', title: 'Par agent', column: 'Agent', hint: 'Dossiers selon l’agent qui les suit aujourd’hui.', rows: d.byAgent as JourneyBreakdown[] });
    return out;
  });

  /**
   * Étapes propres à un parcours (SF-03 EX-CRM-090) : une phrase par parcours présent sur la
   * période, avec le nombre de dossiers sur lequel ses étapes sont calculées.
   */
  readonly branchNote = computed(() => {
    const steps = this.data()?.steps ?? [];
    const base = (...keys: string[]) => steps.find(s => keys.includes(s.key))?.base;
    const sale = base('OFFER', 'COMPROMISE');
    const rent = base('APPLICATION', 'LANDLORD_APPROVAL');
    const notes: string[] = [];
    if (sale !== undefined) {
      notes.push(`Offre et compromis : suivis dans les mandats de vente seulement (${sale} sur la période).`);
    }
    if (rent !== undefined) {
      notes.push(`Candidature et accord du bailleur : suivis dans les mandats de location seulement (${rent} sur la période).`);
    }
    if (notes.length) {
      notes.push('Les dossiers d’achat ou de location passent de la visite à la signature.');
    }
    return notes.join(' ');
  });

  readonly sinceLabel = computed(() => {
    const since = this.data()?.since;
    return since ? new Date(since + 'T00:00:00').toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' }) : '';
  });

  ngOnInit(): void {
    this.load();
  }

  selectPeriod(months: number): void {
    if (this.months() === months) return;
    this.months.set(months);
    this.load();
  }

  selectSource(source: string | null): void {
    if (this.source() === source) return;
    this.source.set(source);
    this.load();
  }

  share(key: string): number | null {
    return this.data()?.steps.find(s => s.key === key)?.shareOfBase ?? null;
  }

  stepDelta(key: string): string {
    const s = this.data()?.steps.find(x => x.key === key);
    if (!s) return '';
    const delta = pointsDelta(s.shareOfBase, s.previousShare);
    return delta === null ? `${s.reached} dossier${s.reached > 1 ? 's' : ''}` : `${delta} vs période précédente`;
  }

  stepTrend(key: string): DsTrend {
    const s = this.data()?.steps.find(x => x.key === key);
    return s ? this.trend(s.shareOfBase, s.previousShare, true) : null;
  }

  /** Sens de l'évolution ; {@code higherIsBetter} faux pour un délai. */
  trend(current: number | null, previous: number | null, higherIsBetter: boolean): DsTrend {
    if (current === null || previous === null || previous === 0) return null;
    if (Math.abs(current - previous) / previous < 0.02) return 'flat';
    const up = current > previous;
    return up === higherIsBetter ? 'up' : 'down';
  }

  stepNote(s: JourneyStep): string {
    const parts: string[] = [];
    if (s.key !== 'ARRIVED' && s.fromPrevious !== null) parts.push(`${formatRate(s.fromPrevious)} de l’étape précédente`);
    if (s.key !== 'ARRIVED' && s.medianDays !== null) parts.push(`en ${this.delay(s.medianDays)} (médiane)`);
    const delta = pointsDelta(s.shareOfBase, s.previousShare);
    if (delta !== null && s.key !== 'ARRIVED') parts.push(`${delta} vs période précédente`);
    if (s.shareOfBase === null) parts.push(`moins de ${this.data()?.minSample ?? 5} dossiers : pas de taux`);
    return parts.join(' · ');
  }

  /** Délai depuis l'arrivée : minutes, heures ou jours selon l'ordre de grandeur. */
  delay(medianDays: number | null): string {
    return medianDays === null ? '—' : formatMinutes(medianDays * 1440);
  }

  pct(p: number | null): number {
    return p === null ? 0 : Math.max(0, Math.min(100, p * 100));
  }

  private load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.get(this.months(), this.source()).subscribe({
      next: d => {
        this.data.set(d);
        if (this.source() === null) this.sources.set(d.bySource.map(b => ({ key: b.key, label: b.label })));
        this.loading.set(false);
      },
      error: () => { this.loading.set(false); this.error.set('Parcours indisponible. Réessayez dans un instant.'); },
    });
  }
}
