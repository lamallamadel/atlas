import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { Observable } from 'rxjs';

/**
 * Cycle de vie d'une annonce : DRAFT → PUBLISHED ⇄ SUSPENDED → ARCHIVED.
 * ACTIVE et PAUSED sont les anciens noms de PUBLISHED et SUSPENDED : le serveur les accepte
 * encore en entrée mais ne les renvoie plus.
 */
export enum AnnonceStatus {
  DRAFT = 'DRAFT',
  PUBLISHED = 'PUBLISHED',
  SUSPENDED = 'SUSPENDED',
  ARCHIVED = 'ARCHIVED',
  /** @deprecated ancien nom de PUBLISHED */
  ACTIVE = 'ACTIVE',
  /** @deprecated ancien nom de SUSPENDED */
  PAUSED = 'PAUSED'
}

export type AnnonceTransitionCode = 'ANN_T_PUBLISH' | 'ANN_T_SUSPEND' | 'ANN_T_ARCHIVE';

export type AnnonceSuspendReason =
  'OWNER_PAUSE' | 'MOD_SUSPECT_FRAUD' | 'MOD_ILLEGAL_CONTENT' | 'MOD_DUPLICATE_LISTING' | 'MOD_OTHER';

export interface AnnonceTransitionOption {
  code: AnnonceTransitionCode;
  label: string;
  targetStatus: AnnonceStatus;
  requiresReason: boolean;
  allowed: boolean;
  blockers: { code: string; message: string }[];
}

/** GET /api/v1/annonces/{id}/publication */
export interface AnnoncePublication {
  annonceId: number;
  status: AnnonceStatus;
  quality: {
    score: number;
    photoCount: number;
    minPhotos: number;
    missing: { code: string; label: string; blocking: boolean }[];
  };
  trust: {
    duplicateStatut?: string | null;
    duplicateOfId?: number | null;
    duplicateSimilarity?: number | null;
    fraudStatut?: string | null;
    fraudScore?: number | null;
    blocking: boolean;
    override?: { reason: string; by?: string; at?: string } | null;
  };
  transitions: AnnonceTransitionOption[];
  suspension?: { reasonCode: AnnonceSuspendReason; comment?: string; by?: string; at?: string } | null;
  /** Suspendue par l'équipe Atlas (SF-26) : l'agence ne peut pas la republier. */
  platformHold?: { since: string; message: string } | null;
  /** Signalements de visiteurs encore à traiter. */
  openReports: number;
}

export interface AnnonceResponse {
  id: number;
  orgId: string;
  title: string;
  description?: string;
  category?: string; // voir CATEGORY_OPTIONS (utils/annonce-referentials)
  type?: string;     // SALE/RENT/EXCHANGE (RENTAL/LEASE : anciennes annonces)
  address?: string;
  surface?: number;
  city?: string;
  price?: number;
  currency?: string;
  status: AnnonceStatus;
  photos?: string[];
  rulesJson?: any;
  meta?: any;
  rooms?: number;
  bedrooms?: number;
  bathrooms?: number;
  floor?: number;
  totalFloors?: number;
  yearBuilt?: number;
  furnished?: boolean;
  /** Lien YouTube/Vimeo ; vide à la modification = effacer. */
  videoUrl?: string | null;
  /** Lien de visite 3D (hôtes acceptés par le serveur) ; vide = effacer. */
  virtualTourUrl?: string | null;
  /** neuf | bon_etat | a_rafraichir | a_renover */
  propertyCondition?: string;
  landSurface?: number;
  /** Codes d'équipements (voir utils/annonce-referentials). */
  features?: string[];
  latitude?: number;
  longitude?: number;
  /** EXACT : point publié tel quel ; APPROXIMATE : le portail ne montre qu'une zone. */
  locationPrecision?: 'EXACT' | 'APPROXIMATE' | string;
  district?: string;
  aiScore?: number;
  aiScoreDetails?: string;
  fraudScore?: number;
  fraudStatut?: string;          // SAIN | SUSPECT | FRAUDULEUX
  fraudAlertes?: string[];
  /** Doublon ou risque de fraude signalé, pas encore validé par un manager. */
  toCheck?: boolean;
  duplicateOfId?: number;
  duplicateSimilarity?: number;  // en %
  duplicateStatut?: string;      // DOUBLON_PROBABLE | DOUBLON_CERTAIN
  createdAt: string;
  updatedAt: string;
  createdBy: string;
  updatedBy: string;
}

export interface AnnonceCreateRequest {
  title: string;
  description?: string;
  category?: string;
  type?: string;
  address?: string;
  surface?: number;
  city?: string;
  price?: number;
  currency?: string;
  photos?: string[];
  rulesJson?: any;
  meta?: any;
  rooms?: number;
  bedrooms?: number;
  bathrooms?: number;
  floor?: number;
  totalFloors?: number;
  yearBuilt?: number;
  furnished?: boolean;
  /** Lien YouTube/Vimeo ; vide à la modification = effacer. */
  videoUrl?: string | null;
  /** Lien de visite 3D (hôtes acceptés par le serveur) ; vide = effacer. */
  virtualTourUrl?: string | null;
  /** neuf | bon_etat | a_rafraichir | a_renover */
  propertyCondition?: string;
  landSurface?: number;
  /** Codes d'équipements (voir utils/annonce-referentials). */
  features?: string[];
  latitude?: number;
  longitude?: number;
  /** EXACT : point publié tel quel ; APPROXIMATE : le portail ne montre qu'une zone. */
  locationPrecision?: 'EXACT' | 'APPROXIMATE' | string;
  district?: string;
}

export interface AnnonceUpdateRequest {
  title?: string;
  description?: string;
  category?: string;
  type?: string;
  address?: string;
  surface?: number;
  city?: string;
  price?: number;
  currency?: string;
  status?: AnnonceStatus;
  photos?: string[];
  rulesJson?: any;
  meta?: any;
  rooms?: number;
  bedrooms?: number;
  bathrooms?: number;
  floor?: number;
  totalFloors?: number;
  yearBuilt?: number;
  furnished?: boolean;
  /** Lien YouTube/Vimeo ; vide à la modification = effacer. */
  videoUrl?: string | null;
  /** Lien de visite 3D (hôtes acceptés par le serveur) ; vide = effacer. */
  virtualTourUrl?: string | null;
  /** neuf | bon_etat | a_rafraichir | a_renover */
  propertyCondition?: string;
  landSurface?: number;
  /** Codes d'équipements (voir utils/annonce-referentials). */
  features?: string[];
  latitude?: number;
  longitude?: number;
  /** EXACT : point publié tel quel ; APPROXIMATE : le portail ne montre qu'une zone. */
  locationPrecision?: 'EXACT' | 'APPROXIMATE' | string;
  district?: string;
  clearLocation?: boolean;
  /** Caractéristiques à effacer (un champ absent reste inchangé). */
  clearFields?: string[];
}

export interface Page<T> {
  content: T[];
  pageable: {
    sort: {
      empty: boolean;
      sorted: boolean;
      unsorted: boolean;
    };
    offset: number;
    pageNumber: number;
    pageSize: number;
    paged: boolean;
    unpaged: boolean;
  };
  last: boolean;
  totalPages: number;
  totalElements: number;
  size: number;
  number: number;
  sort: {
    empty: boolean;
    sorted: boolean;
    unsorted: boolean;
  };
  first: boolean;
  numberOfElements: number;
  empty: boolean;
}

/** Travail en cours sur une annonce (GET /api/v1/annonces/work). */
export interface ListingWork {
  annonceId: number;
  buyers: number;
  toNotify: number;
  repliesToHandle: number;
  nextVisit?: string | null;
  missing?: string | null;
  /** Photo importée, à charger avec le jeton. */
  photo?: string | null;
}

/** GET /api/v1/annonces/{id}/activity */
export interface ListingActivity {
  /** Visite dans l'agenda d'un collègue : son heure seulement. */
  visits: { appointmentId?: number; dossierId?: number; clientName?: string; startTime: string; location?: string }[];
  requests: { dossierId: number; clientName?: string; message?: string; createdAt: string }[];
  mandate?: {
    id: number; ownerName?: string; mandateType?: string; status: string; endsAt?: string;
    commissionKind?: string; commissionValue?: number; commissionPayer?: string;
  } | null;
  /** Conseil de la nuit : `suggested` est le prix proposé, absent pour une baisse. */
  priceHint?: { direction: 'UP' | 'DOWN'; price: number; suggested?: number | null } | null;
}

/** Ce que l'agent a déjà saisi ; tout est facultatif, rien n'est enregistré. */
export interface ListingDraft {
  annonceId?: number | null;
  title?: string;
  description?: string;
  category?: string;
  type?: string;
  city?: string;
  district?: string;
  surface?: number | null;
  price?: number | null;
  rooms?: number | null;
  bedrooms?: number | null;
  bathrooms?: number | null;
  floor?: number | null;
  totalFloors?: number | null;
  yearBuilt?: number | null;
  landSurface?: number | null;
  furnished?: boolean | null;
  propertyCondition?: string;
  features?: string[];
  /** Texte court. */
  brief?: boolean;
}

export interface ListingChecks {
  /** Absent : prix ou surface manquant, ou service arrêté. */
  fraud?: { score: number; statut: string; alertes: string[]; pricePerM2: number } | null;
  /** Sans `annonceId` : aucune annonce ressemblante. */
  duplicate?: { annonceId?: number | null; title?: string | null; similarity?: number | null; statut?: string | null } | null;
}

export interface AnnonceListParams {
  status?: AnnonceStatus;
  q?: string;
  city?: string;
  type?: string;
  category?: string;
  roomsMin?: number;
  priceMin?: number;
  priceMax?: number;
  /** Seulement les annonces à vérifier (doublon, fraude). */
  toCheck?: boolean;
  page?: number;
  size?: number;
  sort?: string;
}

export interface GeocodeCandidate {
  label: string;
  latitude: number;
  longitude: number;
  district?: string | null;
  city?: string | null;
}

export interface AnnonceBulkUpdateRequest {
  ids: number[];
  updates: {
    status?: AnnonceStatus;
    city?: string;
  };
}

export interface BulkOperationResponse {
  successCount: number;
  failureCount: number;
  errors: BulkOperationError[];
}

export interface BulkOperationError {
  id: number;
  message: string;
}

@Injectable({
  providedIn: 'root'
})
export class AnnonceApiService {
  private readonly apiUrl = '/api/v1/annonces';

  constructor(private http: HttpClient) { }

  list(params: AnnonceListParams = {}): Observable<Page<AnnonceResponse>> {
    let httpParams = new HttpParams();

    if (params.status !== undefined) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params.q !== undefined) {
      httpParams = httpParams.set('q', params.q);
    }
    if (params.city !== undefined) {
      httpParams = httpParams.set('city', params.city);
    }
    if (params.type !== undefined) {
      httpParams = httpParams.set('type', params.type);
    }
    if (params.category) {
      httpParams = httpParams.set('category', params.category);
    }
    if (params.roomsMin) {
      httpParams = httpParams.set('roomsMin', params.roomsMin.toString());
    }
    if (params.priceMin != null) {
      httpParams = httpParams.set('priceMin', params.priceMin.toString());
    }
    if (params.priceMax != null) {
      httpParams = httpParams.set('priceMax', params.priceMax.toString());
    }
    if (params.toCheck) {
      httpParams = httpParams.set('toCheck', 'true');
    }
    if (params.page !== undefined) {
      httpParams = httpParams.set('page', params.page.toString());
    }
    if (params.size !== undefined) {
      httpParams = httpParams.set('size', params.size.toString());
    }
    if (params.sort !== undefined) {
      httpParams = httpParams.set('sort', params.sort);
    }

    return this.http.get<Page<AnnonceResponse>>(this.apiUrl, { params: httpParams });
  }

  work(ids: number[]): Observable<ListingWork[]> {
    return this.http.get<ListingWork[]>('/api/v1/annonces/work', {
      params: new HttpParams().set('ids', ids.join(',')),
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  activity(id: number): Observable<ListingActivity> {
    return this.http.get<ListingActivity>(`/api/v1/annonces/${id}/activity`, {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /** Accepte le prix suggéré, ou ignore la suggestion (`null`). */
  answerPriceHint(id: number, price: number | null): Observable<void> {
    return this.http.post<void>(`/api/v1/annonces/${id}/price-hint`, { price });
  }

  /** Risque de fraude et doublon pendant la saisie. */
  checks(draft: ListingDraft): Observable<ListingChecks> {
    return this.http.post<ListingChecks>('/api/v1/annonces/assist/checks', draft, {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /** Texte proposé (503 sans service d'IA) ; `ai` faux : modèle de texte. */
  suggestDescription(draft: ListingDraft): Observable<{ text: string; ai: boolean }> {
    return this.http.post<{ text: string; ai: boolean }>('/api/v1/annonces/assist/description', draft, {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /** Points candidats pour une adresse (rien n'est enregistré). 503 si le service est indisponible. */
  geocode(address: string, city: string): Observable<GeocodeCandidate[]> {
    return this.http.post<GeocodeCandidate[]>(`${this.apiUrl}/geocode`, { address, city }, {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  getDistinctCities(): Observable<string[]> {
    return this.http.get<string[]>(`${this.apiUrl}/cities`);
  }

  /** Lot 4 : fiche imprimable aux couleurs de l'agence (HTML autonome). */
  printableSheet(id: number): Observable<string> {
    return this.http.get(`${this.apiUrl}/${id}/fiche`, {
      responseType: 'text',
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /** `silent` : l'écran montre lui-même l'échec. */
  getById(id: number, silent = false): Observable<AnnonceResponse> {
    return this.http.get<AnnonceResponse>(`${this.apiUrl}/${id}`, silent ? { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) } : {});
  }
  getPublication(id: number): Observable<AnnoncePublication> {
    return this.http.get<AnnoncePublication>(`${this.apiUrl}/${id}/publication`);
  }

  applyTransition(
    id: number,
    transitionCode: AnnonceTransitionCode,
    reasonCode?: AnnonceSuspendReason | null,
    comment?: string | null
  ): Observable<AnnonceResponse> {
    return this.http.post<AnnonceResponse>(`${this.apiUrl}/${id}/transitions`, {
      transitionCode, reasonCode: reasonCode ?? null, comment: comment ?? null
    });
  }

  overrideTrust(id: number, reason: string): Observable<AnnoncePublication> {
    return this.http.post<AnnoncePublication>(`${this.apiUrl}/${id}/trust/override`, { reason });
  }


  create(request: AnnonceCreateRequest): Observable<AnnonceResponse> {
    return this.http.post<AnnonceResponse>(this.apiUrl, request);
  }

  portalText(id: number, portal: string, language: string) {
    return this.http.post<{ title: string; description: string }>(this.apiUrl + '/' + id + '/portal-text', { portal, language });
  }

  update(id: number, request: AnnonceUpdateRequest): Observable<AnnonceResponse> {
    return this.http.put<AnnonceResponse>(`${this.apiUrl}/${id}`, request);
  }

  bulkUpdate(request: AnnonceBulkUpdateRequest): Observable<BulkOperationResponse> {
    return this.http.post<BulkOperationResponse>(`${this.apiUrl}/bulk-update`, request);
  }
}
