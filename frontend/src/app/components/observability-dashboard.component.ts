import { Component, OnInit, OnDestroy, AfterViewInit, NgZone, inject, Injector, afterNextRender } from '@angular/core';
import { channelName, failureLabel } from '../utils/activity-view';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition, Overlay } from '@angular/cdk/overlay';
import { ReportingApiService, ObservabilityMetrics } from '../services/reporting-api.service';
import { interval, Subject, EMPTY } from 'rxjs';
import { takeUntil, switchMap, startWith, catchError } from 'rxjs/operators';
import { FormsModule } from '@angular/forms';
import { DatePipe, DecimalPipe, KeyValuePipe } from '@angular/common';
import {
  PageHeaderComponent,
  DsButtonComponent,
  DsCardComponent,
  DsBadgeComponent,
  DsEmptyStateComponent,
  DsSkeletonComponent,
  DsTableComponent,
  DsIconComponent,
  type DsColumn,
} from '../design-system';
import { dsChartSeriesRgba, dsRgba } from '../design-system/chart-ds-colors';

interface TimeSeriesPoint {
  timestamp: Date;
  values: { [channel: string]: number };
}

@Component({
  selector: 'app-observability-dashboard',
  templateUrl: './observability-dashboard.component.html',
  styleUrls: ['./observability-dashboard.component.css'],
  imports: [
    FormsModule,
    CdkConnectedOverlay,
    CdkOverlayOrigin,
    DatePipe,
    DecimalPipe,
    KeyValuePipe,
    PageHeaderComponent,
    DsButtonComponent,
    DsCardComponent,
    DsBadgeComponent,
    DsEmptyStateComponent,
    DsSkeletonComponent,
    DsTableComponent,
    DsIconComponent,
  ],
})
export class ObservabilityDashboardComponent implements OnInit, OnDestroy, AfterViewInit {
  private readonly overlay = inject(Overlay);
  private readonly injector = inject(Injector);

  /** Menu export CSV/JSON (remplace `mat-menu`). */
  exportMenuOpen = false;
  readonly exportMenuScrollStrategy = this.overlay.scrollStrategies.reposition();
  readonly exportMenuPositions: ConnectedPosition[] = [
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 6 },
    { originX: 'end', originY: 'top', overlayX: 'end', overlayY: 'bottom', offsetY: -6 },
  ];

  metrics: ObservabilityMetrics | null = null;
  channelNames: string[] = [];
  readonly channelName = channelName;
  readonly failureLabel = failureLabel;
  loading = false;
  error: string | null = null;
  autoRefresh = true;
  refreshInterval = 30000; // 30 seconds
  lastUpdated: Date | null = null;

  dateFrom = '';
  dateTo = '';

  latencyColumns: DsColumn<Record<string, unknown>>[] = [];
  dlqColumns: DsColumn<Record<string, unknown>>[] = [];

  readonly trackByLatencyChannel = (_i: number, row: Record<string, unknown>) =>
    String(row['channel'] ?? _i);
  readonly trackByDlqMessage = (_i: number, row: Record<string, unknown>) =>
    row['messageId'] ?? _i;

  // Historical data for time-series charts (1-minute intervals)
  private queueDepthHistory: TimeSeriesPoint[] = [];
  private readonly maxHistoryPoints = 60; // Keep last 60 data points (1 hour if refresh is 1 min)

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private ChartClass: any = null;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private queueTimeSeriesChart: any = null;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private latencyHistogramChart: any = null;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private failureStackedChart: any = null;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private errorCodeChart: any = null;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private dlqChart: any = null;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  private quotaChart: any = null;
  private chartsInitialized = false;

  private destroy$ = new Subject<void>();

  constructor(private reportingService: ReportingApiService, private ngZone: NgZone) {
    const today = new Date();
    const yesterday = new Date(today);
    yesterday.setDate(yesterday.getDate() - 1);
    
    this.dateTo = this.formatDate(today);
    this.dateFrom = this.formatDate(yesterday);
  }

  ngOnInit(): void {
    this.initDetailTables();
    this.startAutoRefresh();
  }

  get latencyTableRows(): Record<string, unknown>[] {
    return this.channelNames.map((ch) => ({ channel: ch })) as Record<string, unknown>[];
  }

  get dlqTableRows(): Record<string, unknown>[] {
    const rows = this.metrics?.dlqMetrics?.recentDlqMessages ?? [];
    return rows as unknown as Record<string, unknown>[];
  }

  private initDetailTables(): void {
    this.latencyColumns = [
      {
        key: 'channel',
        header: 'Canal',
        cell: (row) => {
          const ch = String(row['channel'] ?? '');
          return `<span class="ds-badge ds-badge--info ds-badge--sm ds-badge--no-dot">${this.escapeHtml(channelName(ch))}</span>`;
        },
      },
      {
        key: 'p50',
        header: 'P50 (ms)',
        align: 'right',
        cell: (row) => this.formatLatencyMetricCell(String(row['channel'] ?? ''), 'p50'),
      },
      {
        key: 'p95',
        header: 'P95 (ms)',
        align: 'right',
        cell: (row) => this.formatLatencyMetricCell(String(row['channel'] ?? ''), 'p95'),
      },
      {
        key: 'p99',
        header: 'P99 (ms)',
        align: 'right',
        cell: (row) => this.formatLatencyMetricCell(String(row['channel'] ?? ''), 'p99'),
      },
      {
        key: 'average',
        header: 'Moyenne (ms)',
        align: 'right',
        cell: (row) => this.formatLatencyMetricCell(String(row['channel'] ?? ''), 'average'),
      },
    ];

    this.dlqColumns = [
      {
        key: 'messageId',
        header: 'ID Message',
        cell: (row) =>
          `<span class="obs-mono">${this.escapeHtml(String(row['messageId'] ?? ''))}</span>`,
      },
      {
        key: 'channel',
        header: 'Canal',
        cell: (row) => {
          const ch = String(row['channel'] ?? '');
          return `<span class="ds-badge ds-badge--info ds-badge--sm ds-badge--no-dot">${this.escapeHtml(channelName(ch))}</span>`;
        },
      },
      {
        key: 'errorCode',
        header: 'Cause',
        cell: (row) => {
          const c = String(row['errorCode'] ?? '');
          return `<span class="ds-badge ds-badge--error ds-badge--sm ds-badge--no-dot">${this.escapeHtml(failureLabel(c))}</span>`;
        },
      },
      {
        key: 'errorMessage',
        header: 'Message',
        cell: (row) => {
          const raw = String(row['errorMessage'] ?? '');
          const esc = this.escapeHtml(raw);
          const truncated =
            raw.length > 100 ? `${this.escapeHtml(raw.slice(0, 97))}…` : esc;
          const title = this.escapeAttr(raw);
          return `<span class="obs-truncate-inline" title="${title}">${truncated}</span>`;
        },
      },
      {
        key: 'attemptCount',
        header: 'Tentatives',
        align: 'right',
        cell: (row) => this.escapeHtml(String(row['attemptCount'] ?? '')),
      },
      {
        key: 'lastAttemptAt',
        header: 'Dernière tentative',
        cell: (row) => {
          const s = String(row['lastAttemptAt'] ?? '');
          return s ? this.escapeHtml(this.formatTimestamp(s)) : '—';
        },
      },
    ];
  }

  private formatLatencyMetricCell(
    channel: string,
    field: 'p50' | 'p95' | 'p99' | 'average'
  ): string {
    const lat = this.getLatency(channel);
    if (!lat) {
      return '—';
    }
    return this.formatLatencyNum(lat[field]);
  }

  private formatLatencyNum(n: unknown): string {
    if (n == null || typeof n !== 'number' || Number.isNaN(n)) {
      return '—';
    }
    return n.toLocaleString('fr-FR', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    });
  }

  private escapeHtml(value: string): string {
    return value
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  private escapeAttr(value: string): string {
    return value
      .replace(/&/g, '&amp;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;');
  }

  ngAfterViewInit(): void {
    this.ngZone.runOutsideAngular(() => {
      setTimeout(async () => {
        await this.loadChartJs();
        this.chartsInitialized = true;
        if (this.metrics) {
          this.updateAllCharts();
        }
      }, 100);
    });
  }

  private async loadChartJs(): Promise<void> {
    try {
      const module = await import('chart.js/auto');
      // chart.js/auto exports Chart as a named export in ESM — store it so we
      // don't rely on an undeclared global variable.
      this.ChartClass = (module as any).Chart ?? module.default ?? module;
    } catch (error) {
      console.error('Failed to load Chart.js:', error);
    }
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
    this.destroyAllCharts();
  }

  private destroyAllCharts(): void {
    if (this.queueTimeSeriesChart) this.queueTimeSeriesChart.destroy();
    if (this.latencyHistogramChart) this.latencyHistogramChart.destroy();
    if (this.failureStackedChart) this.failureStackedChart.destroy();
    if (this.errorCodeChart) this.errorCodeChart.destroy();
    if (this.dlqChart) this.dlqChart.destroy();
    if (this.quotaChart) this.quotaChart.destroy();
  }

  private startAutoRefresh(): void {
    interval(this.refreshInterval)
      .pipe(
        takeUntil(this.destroy$),
        startWith(0),
        switchMap(() => {
          if (!this.autoRefresh) {
            return EMPTY;
          }
          return this.reportingService.getObservabilityMetrics(this.dateFrom, this.dateTo).pipe(
            // Absorb per-tick errors so the interval keeps running on the next tick.
            catchError(err => {
              this.error = 'Erreur de chargement: ' + (err.message || err.status || 'inconnue');
              return EMPTY;
            })
          );
        })
      )
      .subscribe({
        next: (metrics) => {
          if (metrics) {
            this.metrics = metrics;
            this.channelNames = Object.keys(metrics.queueMetrics.queueDepthByChannel);
            this.lastUpdated = new Date();
            this.addToHistory(metrics);
            this.drawChartsAfterRender();
            this.error = null;
          }
        }
      });
  }

  private addToHistory(metrics: ObservabilityMetrics): void {
    const point: TimeSeriesPoint = {
      timestamp: new Date(),
      values: metrics.queueMetrics.queueDepthByChannel
    };
    
    this.queueDepthHistory.push(point);
    
    // Keep only the last maxHistoryPoints
    if (this.queueDepthHistory.length > this.maxHistoryPoints) {
      this.queueDepthHistory.shift();
    }
  }

  loadMetrics(): void {
    this.loading = true;
    this.error = null;

    this.reportingService.getObservabilityMetrics(this.dateFrom, this.dateTo)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (metrics) => {
          this.metrics = metrics;
          this.channelNames = Object.keys(metrics.queueMetrics.queueDepthByChannel);
          this.lastUpdated = new Date();
          this.addToHistory(metrics);
          this.loading = false;
          this.drawChartsAfterRender();
        },
        error: (err) => {
          this.error = 'Failed to load metrics: ' + err.message;
          this.loading = false;
        }
      });
  }

  toggleAutoRefresh(): void {
    this.autoRefresh = !this.autoRefresh;
    if (this.autoRefresh) {
      this.loadMetrics();
    }
  }

  onDateChange(): void {
    this.queueDepthHistory = []; // Reset history when date range changes
    this.loadMetrics();
  }

  toggleExportMenu(): void {
    this.exportMenuOpen = !this.exportMenuOpen;
  }

  closeExportMenu(): void {
    this.exportMenuOpen = false;
  }

  exportMetrics(format: 'csv' | 'json'): void {
    this.closeExportMenu();
    this.reportingService.exportObservabilityMetrics(format, this.dateFrom, this.dateTo)
      .subscribe({
        next: (blob) => {
          const url = window.URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = `observability-metrics-${new Date().getTime()}.${format}`;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          window.URL.revokeObjectURL(url);
        },
        error: (err) => {
          this.error = 'Failed to export metrics: ' + err.message;
        }
      });
  }

  /** Les graphiques n'ont leur place dans la page qu'une fois les chiffres affichés. */
  private drawChartsAfterRender(): void {
    afterNextRender(() => this.updateAllCharts(), { injector: this.injector });
  }

  private updateAllCharts(): void {
    if (!this.metrics || !this.chartsInitialized || !this.ChartClass) return;

    this.ngZone.runOutsideAngular(() => {
      this.updateQueueTimeSeriesChart();
      this.updateLatencyHistogramChart();
      this.updateFailureStackedChart();
      this.updateErrorCodeChart();
      this.updateDlqChart();
      this.updateQuotaChart();
    });
  }

  private updateQueueTimeSeriesChart(): void {
    if (!this.metrics || this.queueDepthHistory.length === 0) return;

    const ctx = document.getElementById('queueTimeSeriesChart') as HTMLCanvasElement;
    if (!ctx) return;

    const channels = Object.keys(this.metrics.queueMetrics.queueDepthByChannel);
    const labels = this.queueDepthHistory.map(point => 
      point.timestamp.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })
    );

    const datasets = channels.map((channel, idx) => ({
      label: channelName(channel),
      data: this.queueDepthHistory.map(point => point.values[channel] || 0),
      borderColor: this.getChannelColor(idx),
      backgroundColor: this.getChannelColor(idx, 0.1),
      fill: true,
      tension: 0.4,
      pointRadius: 2,
      pointHoverRadius: 5
    }));

    const config = {
      type: 'line',
      data: { labels, datasets },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: {
          mode: 'index',
          intersect: false
        },
        scales: {
          x: {
            display: true,
            title: {
              display: true,
              text: 'Heure (une mesure par minute)'
            }
          },
          y: {
            display: true,
            title: {
              display: true,
              text: 'Messages en attente'
            },
            beginAtZero: true
          }
        },
        plugins: {
          legend: {
            display: true,
            position: 'top'
          },
          tooltip: {
            callbacks: {
              // eslint-disable-next-line @typescript-eslint/no-explicit-any
              title: (tooltipItems: any) => {
                const index = tooltipItems[0].dataIndex;
                const point = this.queueDepthHistory[index];
                return point.timestamp.toLocaleString('fr-FR');
              }
            }
          }
        }
      }
    };

    if (this.queueTimeSeriesChart) {
      this.queueTimeSeriesChart.destroy();
    }
    this.queueTimeSeriesChart = new this.ChartClass(ctx, config);
  }

  private updateLatencyHistogramChart(): void {
    const data = this.metrics?.latencyMetrics;
    if (!data) return;

    const ctx = document.getElementById('latencyHistogramChart') as HTMLCanvasElement;
    if (!ctx) return;

    const channels = Object.keys(data.latencyByChannel);
    
    const config = {
      type: 'bar',
      data: {
        labels: channels.map(channelName),
        datasets: [
          {
            label: 'P50 (ms)',
            data: channels.map(ch => data.latencyByChannel[ch].p50),
            backgroundColor: dsRgba('--ds-success', 0.72),
            borderColor: dsRgba('--ds-success', 1),
            borderWidth: 1
          },
          {
            label: 'P95 (ms)',
            data: channels.map(ch => data.latencyByChannel[ch].p95),
            backgroundColor: dsRgba('--ds-warning', 0.72),
            borderColor: dsRgba('--ds-warning', 1),
            borderWidth: 1
          },
          {
            label: 'P99 (ms)',
            data: channels.map(ch => data.latencyByChannel[ch].p99),
            backgroundColor: dsRgba('--ds-error', 0.72),
            borderColor: dsRgba('--ds-error', 1),
            borderWidth: 1
          }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        scales: {
          x: {
            title: {
              display: true,
              text: 'Canal'
            }
          },
          y: {
            beginAtZero: true,
            title: {
              display: true,
              text: 'Délai (ms)'
            }
          }
        },
        plugins: {
          legend: {
            display: true,
            position: 'top'
          },
          title: {
            display: true,
            text: 'Délais de livraison'
          }
        }
      }
    };

    if (this.latencyHistogramChart) {
      this.latencyHistogramChart.destroy();
    }
    this.latencyHistogramChart = new this.ChartClass(ctx, config);
  }

  private updateFailureStackedChart(): void {
    const data = this.metrics?.failureMetrics;
    if (!data || !data.failureTrend) return;

    const ctx = document.getElementById('failureStackedChart') as HTMLCanvasElement;
    if (!ctx) return;

    // Group error codes
    const errorCodes = Object.keys(data.failuresByErrorCode);
    const labels = data.failureTrend.map(d => d.date);
    
    // Create stacked dataset for each error code
    const datasets = errorCodes.map((errorCode, idx) => ({
      label: failureLabel(errorCode),
      data: labels.map(day => data.failureTrendByErrorCode?.[errorCode]?.[day] ?? 0),
      backgroundColor: this.getChannelColor(idx, 0.7),
      borderColor: this.getChannelColor(idx, 1),
      borderWidth: 1
    }));

    const config = {
      type: 'bar',
      data: { labels, datasets },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        scales: {
          x: {
            stacked: true,
            title: {
              display: true,
              text: 'Date'
            }
          },
          y: {
            stacked: true,
            beginAtZero: true,
            title: {
              display: true,
              text: 'Échecs'
            }
          }
        },
        plugins: {
          legend: {
            display: true,
            position: 'top'
          },
          title: {
            display: true,
            text: 'Échecs par jour et par code d’erreur'
          }
        }
      }
    };

    if (this.failureStackedChart) {
      this.failureStackedChart.destroy();
    }
    this.failureStackedChart = new this.ChartClass(ctx, config);
  }

  private updateErrorCodeChart(): void {
    const data = this.metrics?.failureMetrics;
    if (!data) return;

    const ctx = document.getElementById('errorCodeChart') as HTMLCanvasElement;
    if (!ctx) return;

    const errorCodes = Object.keys(data.failuresByErrorCode);
    const values = Object.values(data.failuresByErrorCode);

    const config = {
      type: 'doughnut',
      data: {
        labels: errorCodes.map(failureLabel),
        datasets: [{
          data: values,
          backgroundColor: errorCodes.map((_, idx) => this.getChannelColor(idx, 0.7)),
          borderColor: errorCodes.map((_, idx) => this.getChannelColor(idx, 1)),
          borderWidth: 2
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: {
            display: true,
            position: 'right'
          },
          title: {
            display: true,
            text: 'Répartition par code d’erreur'
          },
          tooltip: {
            callbacks: {
              // eslint-disable-next-line @typescript-eslint/no-explicit-any
              label: (context: any) => {
                const label = context.label || '';
                const value = context.parsed as number;
                const total = (context.dataset.data as number[]).reduce((a, b) => a + b, 0);
                const percentage = ((value / total) * 100).toFixed(1);
                return `${label}: ${value} (${percentage}%)`;
              }
            }
          }
        }
      }
    };

    if (this.errorCodeChart) {
      this.errorCodeChart.destroy();
    }
    this.errorCodeChart = new this.ChartClass(ctx, config);
  }

  private updateDlqChart(): void {
    const data = this.metrics?.dlqMetrics;
    if (!data) return;

    const ctx = document.getElementById('dlqChart') as HTMLCanvasElement;
    if (!ctx) return;

    const channels = Object.keys(data.dlqSizeByChannel);
    const values = Object.values(data.dlqSizeByChannel);
    
    // Color code based on warning/critical thresholds
    const warningThreshold = data.alertThreshold * 0.75;
    const criticalThreshold = data.alertThreshold;

    const config = {
      type: 'bar',
      data: {
        labels: channels.map(channelName),
        datasets: [{
          label: 'DLQ Size',
          data: values,
          backgroundColor: values.map(v => 
            v >= criticalThreshold ? dsRgba('--ds-error', 0.72) :
            v >= warningThreshold ? dsRgba('--ds-warning', 0.72) :
            dsRgba('--ds-success', 0.72)
          ),
          borderColor: values.map(v => 
            v >= criticalThreshold ? dsRgba('--ds-error', 1) :
            v >= warningThreshold ? dsRgba('--ds-warning', 1) :
            dsRgba('--ds-success', 1)
          ),
          borderWidth: 2
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        scales: {
          y: {
            beginAtZero: true,
            title: {
              display: true,
              text: 'Messages'
            }
          }
        },
        plugins: {
          legend: {
            display: false
          },
          title: {
            display: true,
            text: `DLQ Size by Channel (Warning: ${warningThreshold}, Critical: ${criticalThreshold})`
          },
          annotation: {
            annotations: {
              warningLine: {
                type: 'line',
                yMin: warningThreshold,
                yMax: warningThreshold,
                borderColor: dsRgba('--ds-warning', 0.85),
                borderWidth: 2,
                borderDash: [5, 5],
                label: {
                  display: true,
                  content: 'Warning',
                  position: 'end'
                }
              },
              criticalLine: {
                type: 'line',
                yMin: criticalThreshold,
                yMax: criticalThreshold,
                borderColor: dsRgba('--ds-error', 0.85),
                borderWidth: 2,
                borderDash: [5, 5],
                label: {
                  display: true,
                  content: 'Critical',
                  position: 'end'
                }
              }
            }
          }
        }
      }
    };

    if (this.dlqChart) {
      this.dlqChart.destroy();
    }
    this.dlqChart = new this.ChartClass(ctx, config);
  }

  private updateQuotaChart(): void {
    const data = this.metrics?.quotaMetrics;
    if (!data) return;

    const ctx = document.getElementById('quotaChart') as HTMLCanvasElement;
    if (!ctx) return;

    const channels = Object.keys(data.quotaByChannel);
    const usagePercentages = channels.map(ch => data.quotaByChannel[ch].usagePercentage);

    const config = {
      type: 'bar',
      data: {
        labels: channels.map(channelName),
        datasets: [{
          label: 'Quota Usage (%)',
          data: usagePercentages,
          backgroundColor: usagePercentages.map(p => 
            p >= 90 ? dsRgba('--ds-error', 0.72) :
            p >= 75 ? dsRgba('--ds-warning', 0.72) :
            dsRgba('--ds-success', 0.72)
          ),
          borderColor: usagePercentages.map(p => 
            p >= 90 ? dsRgba('--ds-error', 1) :
            p >= 75 ? dsRgba('--ds-warning', 1) :
            dsRgba('--ds-success', 1)
          ),
          borderWidth: 2
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        scales: {
          y: {
            beginAtZero: true,
            max: 100,
            title: {
              display: true,
              text: 'Utilisation (%)'
            },
            ticks: {
              // eslint-disable-next-line @typescript-eslint/no-explicit-any
              callback: (value: any) => `${value}%`
            }
          }
        },
        plugins: {
          legend: {
            display: false
          },
          title: {
            display: true,
            text: 'Quotas utilisés chez les fournisseurs'
          },
          annotation: {
            annotations: {
              warningLine: {
                type: 'line',
                yMin: 75,
                yMax: 75,
                borderColor: dsRgba('--ds-warning', 0.85),
                borderWidth: 2,
                borderDash: [5, 5],
                label: {
                  display: true,
                  content: 'Warning (75%)',
                  position: 'start'
                }
              },
              criticalLine: {
                type: 'line',
                yMin: 90,
                yMax: 90,
                borderColor: dsRgba('--ds-error', 0.85),
                borderWidth: 2,
                borderDash: [5, 5],
                label: {
                  display: true,
                  content: 'Critical (90%)',
                  position: 'start'
                }
              }
            }
          }
        }
      }
    };

    if (this.quotaChart) {
      this.quotaChart.destroy();
    }
    this.quotaChart = new this.ChartClass(ctx, config);
  }

  private getChannelColor(index: number, alpha = 1): string {
    return dsChartSeriesRgba(index, alpha);
  }

  private formatDate(date: Date): string {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  }

  // Template helper methods
  getChannelNames(): string[] {
    return this.metrics?.queueMetrics 
      ? Object.keys(this.metrics.queueMetrics.queueDepthByChannel)
      : [];
  }

  getQueueDepth(channel: string): number {
    return this.metrics?.queueMetrics?.queueDepthByChannel[channel] || 0;
  }

  getLatency(channel: string): any {
    return this.metrics?.latencyMetrics?.latencyByChannel[channel] || null;
  }

  getFailureCount(channel: string): number {
    return this.metrics?.failureMetrics?.failuresByChannel[channel] || 0;
  }

  getDlqSize(channel: string): number {
    return this.metrics?.dlqMetrics?.dlqSizeByChannel[channel] || 0;
  }

  getDlqStatus(channel: string): 'normal' | 'warning' | 'critical' {
    const size = this.getDlqSize(channel);
    const threshold = this.metrics?.dlqMetrics?.alertThreshold || 1000;
    const warningThreshold = threshold * 0.75;
    
    if (size >= threshold) return 'critical';
    if (size >= warningThreshold) return 'warning';
    return 'normal';
  }

  getQuotaUsage(channel: string): any {
    return this.metrics?.quotaMetrics?.quotaByChannel[channel] || null;
  }

  getQuotaStatusClass(percentage: number): string {
    if (percentage >= 90) return 'quota-critical';
    if (percentage >= 75) return 'quota-warning';
    return 'quota-normal';
  }

  formatTimestamp(timestamp: string): string {
    return new Date(timestamp).toLocaleString('fr-FR');
  }
}

