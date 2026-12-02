import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

/** Un groupe de dossiers clos ; le taux est absent sous le seuil d'effectif. */
export interface WinLossSegment {
  key: string;
  label: string;
  closed: number;
  won: number;
  winRate: number | null;
}

export interface WinLossStage {
  code: string;
  label: string;
  wonCount: number;
  wonMedianDays: number | null;
  lostCount: number;
  lostMedianDays: number | null;
}

export interface WinLossReason {
  code: string | null;
  label: string;
  count: number;
  share: number;
}

/** GET /api/v1/learning/win-loss : pourquoi l'agence gagne ou perd ses dossiers. */
export interface WinLoss {
  months: number;
  since: string;
  closed: number;
  won: number;
  lost: number;
  winRate: number | null;
  medianDaysToWin: number | null;
  medianDaysToLoss: number | null;
  reasonCoverage: number;
  minSample: number;
  bySource: WinLossSegment[];
  byFirstContact: WinLossSegment[];
  byPriceGap: WinLossSegment[];
  withoutPriceReference: number;
  stages: WinLossStage[];
  wonReasons: WinLossReason[];
  lostReasons: WinLossReason[];
}

export const WIN_LOSS_PERIODS = [3, 6, 12, 24] as const;
export const WIN_LOSS_FEATURE = 'module.win_loss';

@Injectable({ providedIn: 'root' })
export class WinLossApiService {
  private readonly http = inject(HttpClient);

  get(months: number): Observable<WinLoss> {
    return this.http.get<WinLoss>('/api/v1/learning/win-loss', {
      params: new HttpParams().set('months', months),
    });
  }
}

/** « 67 % » ; « — » sans taux. */
export function formatRate(rate: number | null | undefined): string {
  return rate === null || rate === undefined ? '—' : `${Math.round(rate * 100)} %`;
}

/** « 3,5 j » ; « — » sans valeur. */
export function formatDays(days: number | null | undefined): string {
  if (days === null || days === undefined) return '—';
  const rounded = days < 10 ? Math.round(days * 10) / 10 : Math.round(days);
  return `${rounded.toLocaleString('fr-FR')} j`;
}

/** Libellé d'un groupe sous le seuil : effectif sans pourcentage. */
export function smallSampleNote(segment: WinLossSegment, minSample: number): string {
  const s = segment.closed > 1 ? 's' : '';
  return `${segment.closed} dossier${s} clos, ${segment.won} gagné${segment.won > 1 ? 's' : ''} : trop peu pour un taux (${minSample} au moins)`;
}
