import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { BuyerMatch } from './annonce-buyer-matches-api.service';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export interface DossierSearchCriteria {
  transactionTypes: string[];
  categories: string[];
  cities: string[];
  budgetMin: number | null;
  budgetMax: number | null;
  surfaceMin: number | null;
  surfaceMax: number | null;
  /** null = indifférent */
  furnished: boolean | null;
  equipments: string[];
  acceptedConditions: string[];
  roomsMin: number | null;
  bedroomsMin: number | null;
  /** true = le client a un animal ; null = indifférent */
  petsRequired: boolean | null;
  districts: string[];
  /** Secteur recherché : un point et un rayon, ensemble. */
  centerLat: number | null;
  centerLng: number | null;
  maxDistanceKm: number | null;
}

export type MatchScope = 'ALL' | 'OFF_MARKET';

export interface DossierMatch {
  annonceId: number;
  title: string;
  city?: string;
  category?: string;
  type?: string;
  status?: string;
  price?: number;
  currency?: string;
  surface?: number;
  photoUrl?: string | null;
  score: number;
  reasons: string[];
  alerts: string[];
  photosAnalyzed: boolean;
  /** Suivi de ce bien pour ce client : proposition, réponse, visite. null = rien encore. */
  link?: BuyerMatch | null;
}

export interface DossierMatchesResponse {
  scope: MatchScope;
  totalCandidates: number;
  excluded: Record<string, number>;
  matches: DossierMatch[];
  criteriaUpdatedAt: string | null;
  /** Biens écartés, nommés (20 au plus). */
  excludedItems?: { annonceId: number; title: string; reason: string }[];
}

/** Peut-on envoyer un bien à ce client ? Sinon, ce qui manque. */
export interface PitchReadiness {
  possible: boolean;
  missing: string[];
}

/** Vérifié : dit par le client et retrouvé par les règles ; seul niveau qui remplit le formulaire. */
export type EvidenceLevel = 'VERIFIED' | 'LIKELY' | 'POSSIBLE';

export interface CriteriaSuggestion {
  /** Seuls les champs justifiés par une citation du client sont renseignés. */
  suggestion: Partial<DossierSearchCriteria>;
  /** Citation du client pour chaque champ suggéré. */
  evidence: Record<string, string>;
  levels?: Record<string, EvidenceLevel>;
  /** openai, ollama ou regles (sans IA). */
  engine: string;
  notesUsed: number;
  messagesUsed: number;
}

@Injectable({ providedIn: 'root' })
export class DossierMatchingApiService {
  constructor(private http: HttpClient) {}

  private base(dossierId: number): string {
    return `/api/v1/dossiers/${dossierId}`;
  }

  /** Renvoie null quand le dossier n'a pas encore de critères (HTTP 204). */
  getCriteria(dossierId: number): Observable<DossierSearchCriteria | null> {
    return this.http.get<DossierSearchCriteria | null>(`${this.base(dossierId)}/search-criteria`);
  }

  saveCriteria(dossierId: number, criteria: DossierSearchCriteria): Observable<DossierSearchCriteria> {
    return this.http.put<DossierSearchCriteria>(`${this.base(dossierId)}/search-criteria`, criteria);
  }

  /** N'enregistre rien : la suggestion est à relire puis appliquer au formulaire. */
  suggestCriteria(dossierId: number): Observable<CriteriaSuggestion> {
    return this.http.post<CriteriaSuggestion>(`${this.base(dossierId)}/search-criteria/suggest`, null);
  }

  /** Retient un bien pour ce client (n'envoie rien) : donne la correspondance à proposer ou à visiter. */
  choose(dossierId: number, annonceId: number): Observable<BuyerMatch> {
    return this.http.post<BuyerMatch>(`/api/v1/dossiers/${dossierId}/matches/${annonceId}`, null);
  }

  /** Ce qui empêche d'envoyer un bien à ce client, avant d'ouvrir le message. */
  readiness(dossierId: number): Observable<PitchReadiness> {
    return this.http.get<PitchReadiness>(`${this.base(dossierId)}/matches/readiness`,
      { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }

  matches(dossierId: number, scope: MatchScope = 'ALL', limit = 20): Observable<DossierMatchesResponse> {
    const params = new HttpParams().set('scope', scope).set('limit', String(limit));
    return this.http.get<DossierMatchesResponse>(`${this.base(dossierId)}/matches`, { params });
  }
}
