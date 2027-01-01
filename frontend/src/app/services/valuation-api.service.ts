import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** Clé du module « Estimation du bien » (SF-33) : fermé, l'onglet « Estimation » n'est pas montré. */
export const VALUATION_FEATURE = 'module.agent.valuation';

export type ValuationTransaction = 'SALE' | 'RENT';
export type ValuationScope = 'DISTRICT' | 'CITY';
export type ValuationReliability = 'GOOD' | 'MEDIUM' | 'LOW';
export type ValuationFloorBand = 'GROUND' | 'LOW' | 'HIGH_LIFT' | 'HIGH_NO_LIFT';
export type ValuationCorrectionCode = 'SURFACE' | 'FLOOR' | 'CONDITION';

/** Ce que l'agent confirme avant le calcul ; un champ absent prend la valeur de l'annonce. */
export interface ValuationRequest {
  category?: string | null;
  transaction?: ValuationTransaction | null;
  city?: string | null;
  district?: string | null;
  surface?: number | null;
  floorBand?: ValuationFloorBand | '' | null;
  condition?: string | null;
  scope?: ValuationScope;
}

/** Ce que le formulaire propose, lu sur l'annonce. */
export interface ValuationDefaults {
  category?: string | null;
  transaction?: ValuationTransaction | null;
  city?: string | null;
  district?: string | null;
  surface?: number | null;
  floorBand?: ValuationFloorBand | null;
  condition?: string | null;
}

export interface ValuationCorrection {
  code: ValuationCorrectionCode;
  /** En pourcentage ; 0 : aucune correction. */
  percent: number;
  /** Bande d'étage ou état qui a décidé de la correction. */
  value?: string | null;
  /** Surface médiane des comparables, pour la correction de surface. */
  reference?: number | null;
}

/**
 * Une annonce comparable, telle que l'estimation la garde. Pour l'annonce d'un autre annonceur, le
 * serveur ne rend que le quartier, la surface et le prix au m² (R-AGT-20).
 */
export interface ValuationComparable {
  district?: string | null;
  surface: number;
  pricePerM2: number;
  /** L'annonce est celle de l'agence. */
  own: boolean;
  annonceId?: number;
  title?: string;
}

export interface Valuation {
  id: number;
  annonceId: number;
  createdAt: string;
  createdByName?: string | null;
  rulesVersion: number;
  category?: string | null;
  transaction: ValuationTransaction;
  city: string;
  district?: string | null;
  surface: number;
  floorBand?: ValuationFloorBand | null;
  condition?: string | null;
  scope: ValuationScope;
  comparablesCount: number;
  /** Absents tous les quatre, avec la fiabilité, sous trois annonces comparables. */
  low?: number | null;
  median?: number | null;
  high?: number | null;
  pricePerM2?: number | null;
  currency: string;
  reliability?: ValuationReliability | null;
  corrections: ValuationCorrection[];
  comparables: ValuationComparable[];
}

export interface ValuationPage {
  /** L'agent « Estimation du bien » travaille : on peut estimer. */
  running: boolean;
  /** Faux pour un agent limité à ses dossiers qui ouvre l'annonce d'un collègue. */
  readable: boolean;
  defaults?: ValuationDefaults | null;
  latest?: Valuation | null;
  count: number;
}

@Injectable({ providedIn: 'root' })
export class ValuationApiService {
  private readonly http = inject(HttpClient);

  page(annonceId: number): Observable<ValuationPage> {
    return this.http.get<ValuationPage>(`/api/v1/annonces/${annonceId}/valuations`);
  }

  estimate(annonceId: number, request: ValuationRequest): Observable<Valuation> {
    return this.http.post<Valuation>(`/api/v1/annonces/${annonceId}/valuations`, request);
  }

  get(id: number): Observable<Valuation> {
    return this.http.get<Valuation>(`/api/v1/valuations/${id}`);
  }
}
