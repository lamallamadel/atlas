import { AnalyticsData, KpiReportResponse, TimeSeriesDataPoint } from '../services/reporting-api.service';
import { leadSourceLabel } from './lead-source';

/** Textes et nombres de la page « Rapports », communs à l'écran, au CSV et au PDF. */

const NB = '\u00a0';
const NONE = '—';
/** Sous cet effectif, un taux ne veut rien dire (même règle que « Gagnés et perdus »). */
export const MIN_SAMPLE = 5;

const STAGES: Record<string, string> = {
  NEW: 'Nouveau', QUALIFYING: 'En qualification', QUALIFIED: 'Qualifié', APPOINTMENT: 'Rendez-vous', WON: 'Gagné', LOST: 'Perdu',
};

export const stageLabel = (code: string): string => STAGES[code] ?? code;
export const agentLabel = (a: { agentId: string | null; agentName: string | null }): string => a.agentName ?? a.agentId ?? 'Sans agent';

const decimal = (n: number): string => n.toFixed(1).replace('.0', '').replace('.', ',');
export const formatPercent = (n: number | null): string => (n === null ? NONE : `${decimal(n)}${NB}%`);
export const formatRate = (part: number, total: number): string => (total < MIN_SAMPLE ? NONE : formatPercent((part * 100) / total));
export const formatDays = (n: number | null): string => (n === null ? NONE : `${Math.round(n)}${NB}j`);

/** Délai en minutes, heures ou jours selon sa taille. */
export function formatDelay(hours: number | null): string {
  if (hours === null) return NONE;
  if (hours < 1) return `${Math.round(hours * 60)}${NB}min`;
  return hours < 48 ? `${decimal(hours)}${NB}h` : formatDays(hours / 24);
}

export const isoDate = (d: Date): string =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** Nouveaux dossiers jour par jour (zéro compris), ou mois par mois au-delà de trois mois. */
export function newDossiersSeries(points: TimeSeriesDataPoint[], from: string, to: string): { label: string; value: number }[] {
  const start = new Date(`${from}T00:00:00`);
  const end = new Date(`${to}T00:00:00`);
  const monthly = end.getTime() - start.getTime() > 92 * 86_400_000;
  const size = monthly ? 7 : 10;
  const counts = new Map<string, number>();
  for (const p of points) counts.set(p.date.slice(0, size), (counts.get(p.date.slice(0, size)) ?? 0) + p.value);
  const format = new Intl.DateTimeFormat('fr-FR', monthly ? { month: 'short', year: 'numeric' } : { day: 'numeric', month: 'short' });
  const series: { label: string; value: number }[] = [];
  if (monthly) start.setDate(1);
  for (const d = start; d <= end; monthly ? d.setMonth(d.getMonth() + 1) : d.setDate(d.getDate() + 1)) {
    series.push({ label: format.format(d), value: counts.get(isoDate(d).slice(0, size)) ?? 0 });
  }
  return series;
}

/** Dossiers reçus et gagnés sur la période. */
export function totals(data: AnalyticsData): { received: number; won: number } {
  return {
    received: data.conversionFunnel.reduce((n, s) => n + s.count, 0),
    won: data.conversionFunnel.find(s => s.stage === 'WON')?.count ?? 0,
  };
}

export interface ReportSection {
  title: string;
  head: string[];
  rows: string[][];
}

/** Les tableaux du fichier exporté (CSV et PDF). */
export function reportSections(kpi: KpiReportResponse, data: AnalyticsData): ReportSection[] {
  const { received, won } = totals(data);
  return [
    {
      title: 'Chiffres clés',
      head: ['Indicateur', 'Valeur'],
      rows: [
        ['Dossiers reçus', String(received)],
        ['Dossiers gagnés', String(won)],
        ['Taux de gain', formatRate(won, received)],
        ['Première réponse', formatDelay(kpi.averageResponseTimeHours)],
        ['Rendez-vous honorés', formatPercent(kpi.appointmentShowRate)],
        ['Délai moyen d’un gain', formatDays(kpi.pipelineVelocityDays)],
      ],
    },
    {
      title: 'Dossiers par étape',
      head: ['Étape', 'Dossiers', 'Part'],
      rows: data.conversionFunnel.map(s => [stageLabel(s.stage), String(s.count), formatPercent(s.percentage)]),
    },
    {
      title: 'Dossiers par agent',
      head: ['Agent', 'Dossiers', 'Gagnés', 'Taux de gain', 'Première réponse'],
      rows: data.agentPerformance.map(a => [
        agentLabel(a), String(a.dossiersAssigned), String(a.dossiersWon),
        formatRate(a.dossiersWon, a.dossiersAssigned), formatDelay(a.averageResponseTimeHours),
      ]),
    },
    {
      title: 'Origine des dossiers',
      head: ['Origine', 'Dossiers', 'Part', 'Taux de gain'],
      rows: data.leadSources.map(s => [leadSourceLabel(s.source), String(s.count), formatPercent(s.percentage), formatRate(s.won, s.count)]),
    },
  ];
}
