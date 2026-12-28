import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ChartData, ChartOptions } from 'chart.js';
import { BaseChartDirective, provideCharts, withDefaultRegisterables } from 'ng2-charts';
import { Subscription, forkJoin } from 'rxjs';

import {
  DsButtonComponent, DsCardComponent, DsColumn, DsEmptyStateComponent, DsFilterChipComponent, DsIconComponent, DsInputComponent,
  DsSkeletonComponent, DsTableComponent, KpiCardComponent, PageHeaderComponent,
} from '../design-system';
import { dsRgba, resolveDsToken } from '../design-system/chart-ds-colors';
import { ScheduledReportsComponent } from './scheduled-reports.component';
import { AnalyticsData, KpiReportResponse, ReportingApiService } from '../services/reporting-api.service';
import { ThemeService } from '../services/theme.service';
import { leadSourceLabel } from '../utils/lead-source';
import {
  MIN_SAMPLE, agentLabel, formatDays, formatDelay, formatPercent, formatRate, isoDate, newDossiersSeries, reportSections, stageLabel, totals,
} from '../utils/report-view';

type Row = Record<string, string>;

/** Durées proposées, en jours avant aujourd'hui. */
const PERIODS = [
  { days: 7, label: '7 jours' },
  { days: 30, label: '30 jours' },
  { days: 90, label: '90 jours' },
  { days: 365, label: '12 mois' },
];

@Component({
  selector: 'app-reports-dashboard',
  templateUrl: './reports-dashboard.component.html',
  styleUrls: ['./reports-dashboard.component.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [provideCharts(withDefaultRegisterables())],
  imports: [
    BaseChartDirective, FormsModule, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsFilterChipComponent, DsIconComponent,
    DsInputComponent, DsSkeletonComponent, DsTableComponent, KpiCardComponent, PageHeaderComponent, ScheduledReportsComponent,
  ],
})
export class ReportsDashboardComponent implements OnInit {
  private readonly api = inject(ReportingApiService);
  private readonly router = inject(Router);

  readonly periods = PERIODS;
  readonly minSample = MIN_SAMPLE;
  readonly days = signal<number | null>(30);
  readonly from = signal('');
  readonly to = signal('');
  readonly datesOpen = signal(false);
  readonly datesError = signal<string | null>(null);

  readonly kpi = signal<KpiReportResponse | null>(null);
  readonly data = signal<AnalyticsData | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly exporting = signal<'csv' | 'pdf' | null>(null);

  /** Un graphique est dessiné avec les couleurs du thème : il est refait quand on passe du clair au sombre. */
  private readonly theme = toSignal(inject(ThemeService).currentTheme$);
  private request?: Subscription;

  readonly totals = computed(() => (this.data() ? totals(this.data()!) : { received: 0, won: 0 }));
  readonly delay = formatDelay;
  readonly duration = formatDays;
  readonly percent = formatPercent;
  readonly rate = formatRate;

  // Tableaux -----------------------------------------------------------------------------------

  readonly stageColumns: DsColumn<Row>[] = [
    { key: 'label', header: 'Étape' }, { key: 'count', header: 'Dossiers', align: 'right' }, { key: 'share', header: 'Part', align: 'right' },
  ];
  readonly agentColumns: DsColumn<Row>[] = [
    { key: 'label', header: 'Agent' }, { key: 'count', header: 'Dossiers', align: 'right' }, { key: 'won', header: 'Gagnés', align: 'right' },
    { key: 'rate', header: 'Taux de gain', align: 'right' }, { key: 'delay', header: 'Première réponse', align: 'right' },
  ];
  readonly sourceColumns: DsColumn<Row>[] = [
    { key: 'label', header: 'Origine' }, { key: 'count', header: 'Dossiers', align: 'right' }, { key: 'share', header: 'Part', align: 'right' },
    { key: 'rate', header: 'Taux de gain', align: 'right' },
  ];
  readonly stageRows = computed<Row[]>(() => (this.data()?.conversionFunnel ?? []).map(s => (
    { code: s.stage, label: stageLabel(s.stage), count: String(s.count), share: formatPercent(s.percentage) })));
  readonly agentRows = computed<Row[]>(() => (this.data()?.agentPerformance ?? []).map(a => ({
    code: a.agentId ?? '', label: agentLabel(a), count: String(a.dossiersAssigned), won: String(a.dossiersWon),
    rate: formatRate(a.dossiersWon, a.dossiersAssigned), delay: formatDelay(a.averageResponseTimeHours),
  })));
  readonly sourceRows = computed<Row[]>(() => (this.data()?.leadSources ?? []).map(s => ({
    code: s.source, label: leadSourceLabel(s.source), count: String(s.count), share: formatPercent(s.percentage), rate: formatRate(s.won, s.count),
  })));

  // Graphiques ---------------------------------------------------------------------------------

  readonly stageChart = computed<ChartData<'bar'>>(() => {
    this.theme();
    const color = (stage: string) => (stage === 'WON' ? '--ds-chart-won' : stage === 'LOST' ? '--ds-chart-lost' : '--ds-marine');
    const stages = this.data()?.conversionFunnel ?? [];
    return bars(stages.map(s => stageLabel(s.stage)), [{ label: 'Dossiers', data: stages.map(s => s.count), colors: stages.map(s => dsRgba(color(s.stage), 1)) }]);
  });
  readonly agentChart = computed<ChartData<'bar'>>(() => {
    this.theme();
    const agents = this.data()?.agentPerformance ?? [];
    return bars(agents.map(agentLabel), [
      { label: 'Dossiers', data: agents.map(a => a.dossiersAssigned), colors: dsRgba('--ds-marine', 1) },
      { label: 'Gagnés', data: agents.map(a => a.dossiersWon), colors: dsRgba('--ds-chart-won', 1) },
    ]);
  });
  readonly sourceChart = computed<ChartData<'bar'>>(() => {
    this.theme();
    const sources = this.data()?.leadSources ?? [];
    return bars(sources.map(s => leadSourceLabel(s.source)), [{ label: 'Dossiers', data: sources.map(s => s.count), colors: dsRgba('--ds-marine', 1) }]);
  });
  readonly newChart = computed<ChartData<'line'>>(() => {
    this.theme();
    const series = this.kpi() ? newDossiersSeries(this.kpi()!.dossierCreationTimeSeries, this.from(), this.to()) : [];
    return {
      labels: series.map(p => p.label),
      datasets: [{
        label: 'Nouveaux dossiers', data: series.map(p => p.value), borderWidth: 2, pointRadius: series.length > 40 ? 0 : 3, pointHitRadius: 12,
        borderColor: dsRgba('--ds-marine', 1), pointBackgroundColor: dsRgba('--ds-marine', 1), backgroundColor: dsRgba('--ds-marine', 0.12), fill: true,
      }],
    };
  });

  readonly stageOptions = computed(() => this.barOptions(false, i => this.openStage(this.stageRows()[i]['code'])));
  readonly agentOptions = computed(() => this.barOptions(true));
  readonly sourceOptions = computed(() => this.barOptions(false, i => this.openSource(this.sourceRows()[i]['code'])));
  readonly newOptions = computed<ChartOptions<'line'>>(() => {
    this.theme();
    const x = axis(false);
    return {
      ...common(false),
      interaction: { mode: 'index', intersect: false },
      scales: { x: { ...x, ticks: { ...x.ticks, maxTicksLimit: 12, maxRotation: 0 } }, y: { ...axis(true), beginAtZero: true } },
    };
  });

  /** Hauteur d'un graphique en barres : la même épaisseur quel que soit le nombre de lignes. */
  readonly barHeight = (rows: number, perRow: number): number => Math.max(120, rows * perRow + 50);

  ngOnInit(): void {
    this.selectPeriod(30);
  }

  selectPeriod(days: number): void {
    const start = new Date();
    start.setDate(start.getDate() - days);
    this.days.set(days);
    this.from.set(isoDate(start));
    this.to.set(isoDate(new Date()));
    this.datesError.set(null);
    this.load();
  }

  setDates(from: string, to: string): void {
    this.days.set(null);
    this.from.set(from);
    this.to.set(to);
    const problem = !from || !to ? 'Indiquez les deux dates.' : from > to ? 'La date de fin est avant la date de début.' : null;
    this.datesError.set(problem);
    if (!problem) this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(null);
    this.request = forkJoin({ kpi: this.api.getKpiReport(this.from(), this.to()), data: this.api.getAnalyticsData(this.from(), this.to()) }).subscribe({
      next: ({ kpi, data }) => {
        this.kpi.set(kpi);
        this.data.set(data);
        this.loading.set(false);
      },
      error: () => {
        this.kpi.set(null);
        this.data.set(null);
        this.error.set('Les rapports n’ont pas pu être chargés. Vérifiez votre connexion, puis réessayez.');
        this.loading.set(false);
      },
    });
  }

  openStage(stage: string): void {
    this.router.navigate(['/pro/dossiers'], { queryParams: { status: stage } });
  }

  /** Les dossiers sans origine n'ont pas de filtre dans la liste. */
  openSource(source: string): void {
    if (source !== 'UNKNOWN') this.router.navigate(['/pro/dossiers'], { queryParams: { source } });
  }

  async exportCsv(): Promise<void> {
    await this.export('csv', async () => {
      const { default: Papa } = await import('papaparse');
      const lines = [['Rapport', `du ${this.frDate(this.from())} au ${this.frDate(this.to())}`], []];
      for (const s of reportSections(this.kpi()!, this.data()!)) lines.push([s.title], s.head, ...s.rows, []);
      // Point-virgule et marque UTF-8 : Excel en français ouvre le fichier avec ses colonnes et ses accents.
      const csv = Papa.unparse(lines, { delimiter: ';', escapeFormulae: true });
      const url = URL.createObjectURL(new Blob(['\uFEFF' + csv], { type: 'text/csv;charset=utf-8' }));
      const link = document.createElement('a');
      link.href = url;
      link.download = this.fileName('csv');
      link.click();
      URL.revokeObjectURL(url);
    });
  }

  async exportPdf(): Promise<void> {
    await this.export('pdf', async () => {
      const [{ jsPDF }, { default: autoTable }] = await Promise.all([import('jspdf'), import('jspdf-autotable')]);
      const doc = new jsPDF();
      doc.setFontSize(18);
      doc.text('Rapport d’activité', 14, 18);
      doc.setFontSize(10);
      doc.text(`Du ${this.frDate(this.from())} au ${this.frDate(this.to())}`, 14, 25);
      let y = 36;
      for (const s of reportSections(this.kpi()!, this.data()!)) {
        if (y > 250) {
          doc.addPage();
          y = 20;
        }
        doc.setFontSize(13);
        doc.text(s.title, 14, y);
        autoTable(doc, { startY: y + 4, head: [s.head], body: s.rows, theme: 'grid', headStyles: { fillColor: [13, 44, 74] } });
        y = (doc as unknown as { lastAutoTable: { finalY: number } }).lastAutoTable.finalY + 12;
      }
      doc.save(this.fileName('pdf'));
    });
  }

  private async export(kind: 'csv' | 'pdf', write: () => Promise<void>): Promise<void> {
    if (!this.data() || !this.kpi() || this.exporting()) return;
    this.exporting.set(kind);
    this.error.set(null);
    try {
      await write();
    } catch {
      this.error.set('Le fichier n’a pas pu être créé. Réessayez.');
    } finally {
      this.exporting.set(null);
    }
  }

  private fileName(extension: string): string {
    return `rapport-${this.from()}-au-${this.to()}.${extension}`;
  }

  private frDate(iso: string): string {
    return iso.split('-').reverse().join('/');
  }

  private barOptions(legend: boolean, open?: (index: number) => void): ChartOptions<'bar'> {
    this.theme();
    return {
      ...common(legend),
      indexAxis: 'y',
      scales: { x: { ...axis(true), beginAtZero: true }, y: axis(false) },
      onClick: (_event, elements) => {
        if (elements.length) open?.(elements[0].index);
      },
      onHover: (event, elements) => {
        const target = event.native?.target as HTMLElement | undefined;
        if (target) target.style.cursor = open && elements.length ? 'pointer' : 'default';
      },
    };
  }
}

function bars(labels: string[], series: { label: string; data: number[]; colors: string | string[] }[]): ChartData<'bar'> {
  return { labels, datasets: series.map(s => ({ label: s.label, data: s.data, backgroundColor: s.colors, borderRadius: 4, maxBarThickness: 22 })) };
}

/** Texte et grille aux couleurs du thème affiché (clair ou sombre). */
function common(legend: boolean) {
  return {
    responsive: true,
    maintainAspectRatio: false,
    plugins: { legend: { display: legend, position: 'bottom' as const, labels: { color: resolveDsToken('--ds-text-muted'), boxWidth: 12 } } },
  };
}

function axis(counts: boolean) {
  return {
    ticks: { color: resolveDsToken('--ds-text-muted'), ...(counts ? { precision: 0 } : {}) },
    grid: { display: counts, color: resolveDsToken('--ds-divider') },
    border: { display: false },
  };
}
