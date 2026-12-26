import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface ConversionRateBySource {
  source: string;
  totalDossiers: number;
  wonDossiers: number;
  conversionRate: number;
}

export interface TimeSeriesDataPoint {
  date: string;
  value: number;
}

/** Un indicateur vaut `null` quand rien ne permet de le mesurer sur la période. */
export interface KpiReportResponse {
  conversionRateBySource: ConversionRateBySource[];
  averageResponseTimeHours: number | null;
  appointmentShowRate: number | null;
  pipelineVelocityDays: number | null;
  dossierCreationTimeSeries: TimeSeriesDataPoint[];
  conversionTimeSeries: TimeSeriesDataPoint[];
}

export interface PipelineStageMetrics {
  stage: string;
  count: number;
  percentage: number;
}

export interface PipelineSummaryResponse {
  stageMetrics: PipelineStageMetrics[];
  totalDossiers: number;
  overallConversionRate: number;
}

/** Dossiers de la période confiés à un agent ; `agentId` nul : dossiers sans agent. */
export interface AgentPerformance {
  agentId: string | null;
  agentName: string | null;
  dossiersAssigned: number;
  dossiersWon: number;
  averageResponseTimeHours: number | null;
}

export interface LeadSourceData {
  source: string;
  count: number;
  won: number;
  percentage: number;
}

/** Dossiers de la période à chaque étape aujourd'hui. */
export interface ConversionFunnel {
  stage: string;
  count: number;
  percentage: number;
}

export interface AnalyticsData {
  agentPerformance: AgentPerformance[];
  leadSources: LeadSourceData[];
  conversionFunnel: ConversionFunnel[];
  dateRange: {
    from: string;
    to: string;
  };
}

export interface ObservabilityMetrics {
  queueMetrics: QueueMetrics;
  latencyMetrics: LatencyMetrics;
  failureMetrics: FailureMetrics;
  dlqMetrics: DlqMetrics;
  quotaMetrics: QuotaMetrics;
  timestamp: string;
}

export interface QueueMetrics {
  queueDepthByChannel: { [channel: string]: number };
  totalQueued: number;
}

export interface LatencyMetrics {
  latencyByChannel: { [channel: string]: LatencyPercentiles };
}

export interface LatencyPercentiles {
  p50: number;
  p95: number;
  p99: number;
  average: number;
}

export interface FailureMetrics {
  failuresByChannel: { [channel: string]: number };
  failuresByErrorCode: { [errorCode: string]: number };
  failureTrend: TimeSeriesDataPoint[];
  /** Échecs par code d'erreur puis par jour (AAAA-MM-JJ) ; un jour absent n'a pas d'échec. */
  failureTrendByErrorCode: { [errorCode: string]: { [date: string]: number } };
  overallFailureRate: number;
}

export interface DlqMetrics {
  dlqSize: number;
  dlqSizeByChannel: { [channel: string]: number };
  recentDlqMessages: DlqMessage[];
  alertThresholdExceeded: boolean;
  alertThreshold: number;
}

export interface DlqMessage {
  messageId: number;
  channel: string;
  errorCode: string;
  errorMessage: string;
  attemptCount: number;
  lastAttemptAt: string;
}

export interface QuotaMetrics {
  quotaByChannel: { [channel: string]: QuotaUsage };
}

export interface QuotaUsage {
  used: number;
  limit: number;
  usagePercentage: number;
  period: string;
}

@Injectable({
  providedIn: 'root'
})
export class ReportingApiService {
  private readonly apiUrl = '/api/v1/reports';

  constructor(private http: HttpClient) { }

  getKpiReport(from?: string, to?: string, orgId?: string): Observable<KpiReportResponse> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    if (orgId) {
      params = params.set('orgId', orgId);
    }
    return this.http.get<KpiReportResponse>(`${this.apiUrl}/kpi`, { params });
  }

  getPipelineSummary(orgId?: string): Observable<PipelineSummaryResponse> {
    let params = new HttpParams();
    if (orgId) {
      params = params.set('orgId', orgId);
    }
    return this.http.get<PipelineSummaryResponse>(`${this.apiUrl}/pipeline-summary`, { params });
  }

  getAnalyticsData(from?: string, to?: string, orgId?: string): Observable<AnalyticsData> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    if (orgId) {
      params = params.set('orgId', orgId);
    }
    return this.http.get<AnalyticsData>(`${this.apiUrl}/analytics`, { params });
  }

  getObservabilityMetrics(from?: string, to?: string, orgId?: string): Observable<ObservabilityMetrics> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    if (orgId) {
      params = params.set('orgId', orgId);
    }
    return this.http.get<ObservabilityMetrics>(`${this.apiUrl}/observability/metrics`, { params });
  }

  exportObservabilityMetrics(format: 'csv' | 'json', from?: string, to?: string, orgId?: string): Observable<Blob> {
    let params = new HttpParams().set('format', format);
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    if (orgId) {
      params = params.set('orgId', orgId);
    }
    return this.http.get(`${this.apiUrl}/observability/metrics/export`, {
      params,
      responseType: 'blob'
    });
  }
}
