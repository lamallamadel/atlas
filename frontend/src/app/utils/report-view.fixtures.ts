import { AnalyticsData, KpiReportResponse } from '../services/reporting-api.service';

/** Un rapport d'agence pour les tests. */
export const KPI: KpiReportResponse = {
  conversionRateBySource: [], averageResponseTimeHours: 2.5, appointmentShowRate: 80, pipelineVelocityDays: null,
  dossierCreationTimeSeries: [{ date: '2026-12-01', value: 2 }, { date: '2026-12-03', value: 1 }], conversionTimeSeries: [],
};
export const ANALYTICS: AnalyticsData = {
  agentPerformance: [
    { agentId: 'a1', agentName: 'Nadia Idrissi', dossiersAssigned: 8, dossiersWon: 2, averageResponseTimeHours: 0.5 },
    { agentId: null, agentName: null, dossiersAssigned: 2, dossiersWon: 0, averageResponseTimeHours: null },
  ],
  leadSources: [{ source: 'PORTAIL', count: 7, won: 2, percentage: 70 }, { source: 'UNKNOWN', count: 3, won: 0, percentage: 30 }],
  conversionFunnel: [{ stage: 'NEW', count: 8, percentage: 80 }, { stage: 'WON', count: 2, percentage: 20 }],
  dateRange: { from: '2026-12-01', to: '2026-12-05' },
};
