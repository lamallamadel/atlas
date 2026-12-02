import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { NextActionMode } from './next-actions-api.service';

export type ConversionScoreStatus = 'NO_MODEL' | 'TOO_EARLY' | 'HIDDEN' | 'CLOSED' | 'UNAVAILABLE' | 'READY';
export type ConversionLevel = 'HIGH' | 'MEDIUM' | 'LOW';

/** Ce qui pèse pour ce dossier ; `effect` : écart de probabilité (positif = aide). */
export interface ConversionFactor {
  feature: string;
  label: string;
  direction: 'UP' | 'DOWN';
  effect: number;
}

/** Chances de conclure d'un dossier (`GET /api/v1/dossiers/{id}/conversion-score`). */
export interface ConversionScore {
  status: ConversionScoreStatus;
  availableAt: string | null;
  probability: number | null;
  baseRate: number | null;
  level: ConversionLevel | null;
  factors: ConversionFactor[];
  predictedAt: string | null;
  modelVersion: string | null;
  modelTrainedAt: string | null;
}

export type ConversionModelState = 'NOT_ENOUGH_DATA' | 'WAITING_TRAINING' | 'REJECTED' | 'ACTIVE';

export interface ConversionModelStatus {
  state: ConversionModelState;
  learnableWon: number;
  learnableLost: number;
  minSamples: number;
  minPerClass: number;
  version: string | null;
  trainedAt: string | null;
  trainingDataSize: number | null;
  auc: number | null;
  brierSkill: number | null;
  baseRate: number | null;
  reliability: { from: number; to: number; count: number; predicted: number; observed: number }[];
  lastRejected: { version: string; trainedAt: string; reasons: string } | null;
}

export interface ConversionLevelOutcome {
  level: ConversionLevel;
  closed: number;
  won: number;
  winRate: number | null;
  meanPredicted: number | null;
}

export interface ConversionScoreReport {
  mode: NextActionMode;
  minSample: number;
  months: number;
  model: ConversionModelStatus;
  production: { closed: number; brier: number | null; brierBaseline: number | null; levels: ConversionLevelOutcome[] };
}

export const CONVERSION_SCORE_FEATURE = 'module.conversion_score';

export const CONVERSION_LEVEL_LABELS: Record<ConversionLevel, string> = {
  HIGH: 'Élevées',
  MEDIUM: 'Moyennes',
  LOW: 'Faibles',
};

export const CONVERSION_SCORE_MODES: { value: NextActionMode; label: string; hint: string }[] = [
  { value: 'SHADOW', label: 'Observation', hint: 'Les dossiers sont notés et la note est comparée à leur issue, sans rien montrer aux agents.' },
  { value: 'ON', label: 'Affichées', hint: 'La carte « Chances de conclure » apparaît sur la fiche des dossiers ouverts depuis plus de 72 h.' },
  { value: 'OFF', label: 'Arrêtées', hint: 'Les dossiers de l’agence ne sont plus notés.' },
];

/** « 4 sur 10 » : une probabilité dite comme un agent la lit. */
export function outOfTen(p: number | null | undefined): string {
  if (p === null || p === undefined) return '—';
  return `${Math.max(0, Math.min(10, Math.round(p * 10)))}\u00a0sur\u00a010`;
}

@Injectable({ providedIn: 'root' })
export class ConversionScoreApiService {
  private readonly http = inject(HttpClient);

  forDossier(dossierId: number): Observable<ConversionScore> {
    return this.http.get<ConversionScore>(`/api/v1/dossiers/${dossierId}/conversion-score`);
  }

  report(months = 12): Observable<ConversionScoreReport> {
    return this.http.get<ConversionScoreReport>('/api/v1/learning/conversion-score/report', { params: new HttpParams().set('months', months) });
  }

  setMode(mode: NextActionMode, months = 12): Observable<ConversionScoreReport> {
    return this.http.put<ConversionScoreReport>('/api/v1/learning/conversion-score/mode', { mode }, { params: new HttpParams().set('months', months) });
  }
}
