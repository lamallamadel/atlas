import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

/**
 * Étapes du rapport « Parcours ». Offre et compromis ne se suivent que dans les mandats de vente,
 * candidature et accord du bailleur que dans les mandats de location (SF-03 EX-CRM-090).
 */
export type JourneyStepKey =
  | 'ARRIVED' | 'CONTACTED' | 'QUALIFIED' | 'VISIT'
  | 'OFFER' | 'COMPROMISE'
  | 'APPLICATION' | 'LANDLORD_APPROVAL'
  | 'WON';

/** Une étape du parcours pour la cohorte de la période. */
export interface JourneyStep {
  key: JourneyStepKey;
  label: string;
  /** Dossiers dont le parcours suit cette étape (offre et compromis : mandats seulement). */
  base: number;
  reached: number;
  shareOfBase: number | null;
  fromPrevious: number | null;
  medianDays: number | null;
  lostHere: number;
  openHere: number;
  previousShare: number | null;
}

export interface JourneyBreakdown {
  key: string;
  label: string;
  arrived: number;
  contactedRate: number | null;
  visitRate: number | null;
  wonRate: number | null;
  medianFirstContactMinutes: number | null;
  open: number;
}

/** Parcours des dossiers arrivés sur la période (`GET /api/v1/learning/journey`). */
export interface Journey {
  months: number;
  since: string;
  minSample: number;
  arrived: number;
  previousArrived: number;
  open: number;
  recent: number;
  medianFirstContactMinutes: number | null;
  previousMedianFirstContactMinutes: number | null;
  bookedOnline: number;
  steps: JourneyStep[];
  biggestDrop: JourneyStepKey | null;
  bySource: JourneyBreakdown[];
  byAgent: JourneyBreakdown[];
}

export const JOURNEY_FEATURE = 'module.journey';
export const JOURNEY_PERIODS = [1, 3, 6, 12] as const;

/** « 25 min », « 3 h », « 2 j » ; « — » sans valeur. */
export function formatMinutes(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined) return '—';
  if (minutes < 60) return `${Math.round(minutes)}\u00a0min`;
  if (minutes < 48 * 60) return `${Math.round(minutes / 60)}\u00a0h`;
  return `${Math.round(minutes / 1440)}\u00a0j`;
}

/** Écart en points entre deux parts : « +6 pts », « \u22123 pts », « = » ; null sans comparaison. */
export function pointsDelta(current: number | null, previous: number | null): string | null {
  if (current === null || previous === null) return null;
  const pts = Math.round((current - previous) * 100);
  if (pts === 0) return '=';
  return `${pts > 0 ? '+' : '\u2212'}${Math.abs(pts)}\u00a0pt${Math.abs(pts) > 1 ? 's' : ''}`;
}

@Injectable({ providedIn: 'root' })
export class JourneyApiService {
  private readonly http = inject(HttpClient);

  get(months: number, source: string | null): Observable<Journey> {
    let params = new HttpParams().set('months', months);
    if (source) params = params.set('source', source);
    return this.http.get<Journey>('/api/v1/learning/journey', { params });
  }
}
