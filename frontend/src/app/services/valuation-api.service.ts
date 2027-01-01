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
/** Pourquoi le texte d'un modèle a été écarté au profit du texte sans IA (EX-AGT-087). */
export type ValuationPitchRejection = 'AMOUNT' | 'ADVERTISER' | 'CONTACT' | 'LENGTH';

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
  /** Absent pour l'estimation du bien d'une demande de mandat. */
  annonceId?: number | null;
  /** La demande de mandat estimée, tant que l'agence peut la lire. */
  mandateRequestId?: number | null;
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
  /** Argumentaire gardé avec l'estimation ; absent sans chiffre. */
  pitch?: string | null;
  /** Le texte a été rédigé par un modèle et a passé le garde-fou. */
  pitchByAi?: boolean;
  /** Un modèle a rédigé un texte, il a été écarté : le texte sans IA est gardé. */
  pitchRejection?: ValuationPitchRejection | null;
}

/** En-tête de l'agence sur l'avis de valeur : son nom, son logo, ses couleurs, ses coordonnées. */
export interface ValuationLetterhead {
  /** Absent quand l'agence n'a ni profil ni organisation enregistrés : l'avis de valeur sort alors sans en-tête d'agence. */
  name?: string | null;
  logoDataUri?: string | null;
  brandColor?: string | null;
  accentColor?: string | null;
  addressLine?: string | null;
  city?: string | null;
  phone?: string | null;
  email?: string | null;
  website?: string | null;
}

/** Ce dont le navigateur a besoin pour l'aperçu et le PDF de l'avis de valeur (T-AGT-01). */
export interface ValuationPdfContent {
  valuation: Valuation;
  annonceTitle?: string | null;
  agency: ValuationLetterhead;
}

/** Un avis de valeur sorti en PDF : qui, quand. */
export interface ValuationPdfRecord {
  id: number;
  valuationId: number;
  createdAt: string;
  createdByName?: string | null;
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

  /** Bloc « Estimation » d'une demande de mandat : ce que la demande donne et la dernière estimation. */
  requestPage(requestId: number): Observable<ValuationPage> {
    return this.http.get<ValuationPage>(`/api/v1/marketplace/requests/${requestId}/valuations`);
  }

  /**
   * Estime le bien d'une demande de mandat. Le type, la transaction et la ville sont ceux de la
   * demande ; le quartier et la surface ne comptent que si la demande ne les donne pas.
   */
  estimateRequest(requestId: number, request: ValuationRequest): Observable<Valuation> {
    return this.http.post<Valuation>(`/api/v1/marketplace/requests/${requestId}/valuations`, request);
  }

  get(id: number): Observable<Valuation> {
    return this.http.get<Valuation>(`/api/v1/valuations/${id}`);
  }

  /** Contenu de l'avis de valeur, pour l'aperçu : ne compte pas comme un PDF produit. */
  pdfContent(id: number): Observable<ValuationPdfContent> {
    return this.http.get<ValuationPdfContent>(`/api/v1/valuations/${id}/pdf`);
  }

  /** Un PDF va être téléchargé : le serveur en garde la trace. */
  recordPdf(id: number): Observable<ValuationPdfRecord> {
    return this.http.post<ValuationPdfRecord>(`/api/v1/valuations/${id}/pdf`, {});
  }
}
