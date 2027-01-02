import type { StatusChangeRequestView } from './status-approval-api.service';
import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams, HttpResponse } from '@angular/common/http';
import { map, Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export interface ArchivedDossier {
  id: number;
  leadName: string | null;
  caseType: string;
  archivedAt: string;
}

export enum DossierSource {
  WEB = 'WEB',
  MOBILE = 'MOBILE',
  PHONE = 'PHONE',
  EMAIL = 'EMAIL',
  REFERRAL = 'REFERRAL',
  WALK_IN = 'WALK_IN',
  SOCIAL_MEDIA = 'SOCIAL_MEDIA'
}

export enum DossierStatus {
  NEW = 'NEW',
  QUALIFYING = 'QUALIFYING',
  QUALIFIED = 'QUALIFIED',
  APPOINTMENT = 'APPOINTMENT',
  WON = 'WON',
  LOST = 'LOST'
}

export enum PartiePrenanteRole {
  LEAD = 'LEAD',
  BUYER = 'BUYER',
  SELLER = 'SELLER',
  AGENT = 'AGENT',
  OWNER = 'OWNER',
  TENANT = 'TENANT',
  LANDLORD = 'LANDLORD',
  NOTARY = 'NOTARY',
  BANK = 'BANK',
  ATTORNEY = 'ATTORNEY'
}

export interface PartiePrenanteResponse {
  id: number;
  dossierId: number;
  contactId?: number | null;
  role: PartiePrenanteRole;
  name?: string;
  firstName?: string;
  lastName?: string;
  email?: string;
  phone?: string;
  address?: string;
  meta?: any;
  createdAt: string;
  updatedAt: string;
}

export interface LeadActivityResponse {
  id: number;
  activityType: string;
  description: string;
  scoreImpact: number;
  createdAt: string;
}

export interface DossierResponse {
  id: number;
  orgId: string;
  annonceId?: number;
  annonceTitle?: string;
  leadPhone?: string;
  leadEmail?: string | null;
  leadName?: string;
  leadSource?: string;
  notes?: string;
  status: DossierStatus;
  score?: number;
  source?: DossierSource;
  locale?: string;
  parties?: PartiePrenanteResponse[];
  recentActivities?: LeadActivityResponse[];
  existingOpenDossierId?: number;
  createdAt: string;
  updatedAt: string;
  createdBy?: string;
  updatedBy?: string;
  /** Agent assigné (identifiant Keycloak) ; absent = dossier à attribuer. */
  assignedTo?: string | null;
  assignedToName?: string | null;
  assignedAt?: string | null;
  /** Type de dossier (ADR 0004), ex. CRM_LEAD ou CRM_LEAD_B2B_DEMO. */
  caseType?: string | null;
  /** Code de statut, qui fait foi (ex. CRM_QUALIFIED, B2B_SCHEDULED) ; `status` en est la projection. */
  statusCode?: string | null;
  lossReason?: string | null;
  wonReason?: string | null;
  /** Informations saisies par le prospect (formulaire de démo : city, actorType, needs…). */
  leadDetails?: Record<string, unknown> | null;
}

/** Une transition possible depuis le statut courant (GET /dossiers/{id}/transitions). */
export interface DossierTransitionOption {
  statusCode: string;
  label: string;
  /** OPEN, WON ou LOST. */
  stage: 'OPEN' | 'WON' | 'LOST' | null;
  /** Ce que la transition exige : 'lossReason', 'wonReason', 'appointment'… */
  requires: string[];
  /** Raisons acceptées quand une raison est exigée. */
  reasons: { code: string; label: string }[];
  /** Le passage attendra la validation d'un manager (pour l'utilisateur connecté). */
  needsApproval?: boolean;
}

export interface DossierTransitions {
  caseType: string;
  statusCode: string;
  statusLabel: string;
  stage: 'OPEN' | 'WON' | 'LOST' | null;
  transitions: DossierTransitionOption[];
  /** Étapes du type de dossier dans l'ordre, sans « perdu ». */
  steps?: DossierStep[];
}

export interface DossierStep {
  statusCode: string;
  label: string;
  stage: 'OPEN' | 'WON';
  /** Faux : le dossier a sauté cette étape. */
  reached?: boolean;
}

/** Changement de statut par code (ADR 0004). */
export interface DossierStatusChange {
  statusCode: string;
  lossReason?: string;
  wonReason?: string;
  reason?: string;
}

export interface DossierCreateRequest {
  annonceId?: number;
  leadPhone?: string;
  leadEmail?: string;
  leadName?: string;
  leadSource?: string;
  locale?: string;
}

export interface DossierStatusPatchRequest {
  status: DossierStatus;
}

export interface DossierLeadPatchRequest {
  leadName: string;
  leadPhone: string;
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

export interface DossierListParams {
  status?: DossierStatus;
  leadPhone?: string;
  /** Source du prospect : contient, sans tenir compte de la casse. */
  leadSource?: string;
  /** Recherche dans le nom ou le téléphone du prospect. */
  q?: string;
  /** Agent : 'me' (mes dossiers), 'unassigned' (à attribuer) ou un identifiant d'utilisateur. */
  assignee?: string;
  /** Type de dossier, ex. CRM_LEAD_B2B_DEMO. */
  caseType?: string;
  /** Étape exacte du workflow, ex. CRM_OFFER_RECEIVED (SF-03 EX-CRM-050). */
  statusCode?: string;
  annonceId?: number;
  page?: number;
  size?: number;
  sort?: string;
}

/** Critères de la liste dont dépendent ses compteurs : tout sauf l'étape et la page. */
export type DossierFacetParams = Pick<DossierListParams, 'leadPhone' | 'leadSource' | 'q' | 'assignee' | 'annonceId' | 'caseType'>;

/**
 * Compteurs de la liste (SF-03 EX-CRM-049 et 050), calculés par le serveur en une requête sur les
 * dossiers que l'utilisateur a le droit de voir.
 */
/** Un état commun à tous les types, tel que le serveur le décrit. */
export interface DossierCommonState {
  status: DossierStatus;
  /** Étape que vise un passage vers cet état (ex. `CRM_VISIT_PLANNED` pour « Rendez-vous »). */
  statusCode: string;
  label: string;
  /** OPEN, WON ou LOST. */
  stage: string;
  count: number;
}

export interface DossierFacets {
  /** Tous types confondus : le total de la liste sans filtre de type ni d'étape. */
  total: number;
  /** Types qui ont au moins un dossier. */
  types: { caseType: string; count: number }[];
  /**
   * Les états communs à tous les types, dans l'ordre du serveur et comptés dans le type choisi
   * (SF-03 R-CRM-11) : l'écran n'en tient aucune liste.
   */
  statuses: DossierCommonState[];
  /** Étapes du type choisi, dans l'ordre du workflow de l'agence ; vide sans type. */
  stages: { statusCode: string; label: string; stage: string | null; count: number }[];
}

/**
 * Ce qui compte pour un dossier selon son type (SF-03 EX-CRM-051) : la recherche ou le bien confié,
 * le chiffre clé et la prochaine échéance. Lu pour la page affichée, en plus de la liste.
 */
export interface DossierSummary {
  id: number;
  caseType: string;
  subject: DossierSummarySubject | null;
  amount: DossierSummaryAmount | null;
  next: DossierSummaryNext | null;
  /** Pièces attendues reçues (SF-03 EX-CRM-062) ; absent quand le type n'en attend pas. */
  pieces?: { received: number; total: number } | null;
}

export interface DossierSummarySubject {
  /** `SEARCH` : ce que cherche un acquéreur ou un locataire. `PROPERTY` : le bien d'un vendeur ou d'un bailleur. */
  kind: 'SEARCH' | 'PROPERTY';
  title: string | null;
  categories: string[];
  /** Minimums souhaités pour une recherche, valeurs du bien sinon. */
  surface: number | null;
  rooms: number | null;
  bedrooms: number | null;
  cities: string[];
  districts: string[];
}

export interface DossierSummaryAmount {
  value: number;
  currency: string | null;
  kind: 'BUDGET_MAX' | 'RENT_MAX' | 'LISTED_PRICE' | 'ASKED_RENT';
}

export interface DossierSummaryNext {
  kind: 'APPOINTMENT' | 'TASK';
  id: number;
  /** Intitulé de la tâche ; absent pour un rendez-vous. */
  title: string | null;
  /** Lieu du rendez-vous ; absent pour une tâche. */
  place: string | null;
  /** Absente pour une tâche sans échéance. */
  at: string | null;
  late: boolean;
}

/** Fiche d'un dossier de mandat (SF-03 EX-CRM-055) : bien confié, mandat, diffusion. */
export interface DossierMandateSheet {
  property: DossierMandateGood | null;
  mandate: DossierMandateTerms | null;
  listings: DossierMandateListing[];
  /** Visites planifiées sur les annonces du bien. */
  visits: number;
  /** Offres transmises au propriétaire. */
  offers: number;
  /** Annonce en ligne sur laquelle se lit l'appariement ; absente tant que rien n'est publié. */
  matchAnnonceId: number | null;
}

export interface DossierMandateGood {
  id: number | null;
  title: string | null;
  category: string | null;
  surface: number | null;
  rooms: number | null;
  city: string | null;
  district: string | null;
  /** Absents une fois terminé un mandat signé sur Atlas. */
  address: string | null;
  landTitleNumber: string | null;
  price: number | null;
  currency: string | null;
}

export interface DossierMandateTerms {
  id: number | null;
  /** `ATLAS` : signé en ligne. `PAPER`, `VERBAL` : confié hors Atlas, conditions non saisies. */
  origin: 'ATLAS' | 'PAPER' | 'VERBAL';
  mandateType: string | null;
  durationMonths: number | null;
  status: string | null;
  startsAt: string | null;
  endsAt: string | null;
  signedAt: string | null;
  commissionKind: string | null;
  commissionValue: number | null;
  commissionPayer: string | null;
}

export interface DossierMandateListing {
  id: number;
  title: string | null;
  status: string | null;
  price: number | null;
  currency: string | null;
}

export interface DossierBulkAssignRequest {
  ids: number[];
  status: DossierStatus;
  reason?: string;
  userId?: string;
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
export class DossierApiService {

  private readonly apiUrl = '/api/v1/dossiers';

  constructor(private http: HttpClient) { }

  /** `silent` : l'écran montre lui-même l'échec (pas de notification globale). */
  list(params: DossierListParams = {}, silent = false): Observable<Page<DossierResponse>> {
    let httpParams = new HttpParams();

    if (params.status !== undefined) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params.leadPhone !== undefined) {
      httpParams = httpParams.set('leadPhone', params.leadPhone);
    }
    if (params.leadSource !== undefined) {
      httpParams = httpParams.set('leadSource', params.leadSource);
    }
    if (params.annonceId !== undefined) {
      httpParams = httpParams.set('annonceId', params.annonceId.toString());
    }
    if (params.assignee) {
      httpParams = httpParams.set('assignee', params.assignee);
    }
    if (params.caseType) {
      httpParams = httpParams.set('caseType', params.caseType);
    }
    if (params.statusCode) {
      httpParams = httpParams.set('statusCode', params.statusCode);
    }
    if (params.q !== undefined && params.q !== '') {
      httpParams = httpParams.set('q', params.q);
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

    return this.http.get<Page<DossierResponse>>(this.apiUrl, {
      params: httpParams,
      ...(silent ? { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) } : {}),
    });
  }

  /** `silent` : l'écran montre lui-même l'échec. */
  getById(id: number, silent = false): Observable<DossierResponse> {
    return this.http.get<DossierResponse>(`${this.apiUrl}/${id}`, silent ? { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) } : {});
  }

  create(request: DossierCreateRequest): Observable<DossierResponse> {
    return this.http.post<DossierResponse>(this.apiUrl, request);
  }

  /** Réponse : le dossier à jour, ou (202) la demande en attente de validation d'un manager. */
  patchStatus(id: number, status: DossierStatus): Observable<DossierResponse | StatusChangeRequestView> {
    const request: DossierStatusPatchRequest = { status };
    return this.http.patch<DossierResponse | StatusChangeRequestView>(`${this.apiUrl}/${id}/status`, request);
  }

  /**
   * Résumés par type des dossiers d'une page. Sans notification : les lignes gardent leur contenu
   * commun si la requête échoue. Un dossier hors de la portée de l'utilisateur n'a pas d'entrée.
   */
  summaries(ids: readonly number[]): Observable<DossierSummary[]> {
    return this.http.get<DossierSummary[]>(`${this.apiUrl}/summaries`, {
      params: new HttpParams().set('ids', ids.join(',')),
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /** Précise un dossier Prospect en Achat ou en Location, à la même étape (SF-03 EX-CRM-057). */
  specifyCaseType(id: number, caseType: 'CRM_LEAD_BUY' | 'CRM_LEAD_RENT'): Observable<DossierResponse> {
    return this.http.post<DossierResponse>(`${this.apiUrl}/${id}/case-type`, { caseType });
  }

  /** Bien confié, mandat et diffusion d'un dossier de mandat. Sans notification : la fiche s'affiche sans ces cartes. */
  mandateSheet(id: number): Observable<DossierMandateSheet> {
    return this.http.get<DossierMandateSheet>(`${this.apiUrl}/${id}/mandate-sheet`, {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /**
   * Compteurs par type et par étape pour les critères de la liste. Sans notification : la liste
   * s'affiche sans ses compteurs si la requête échoue.
   */
  facets(params: DossierFacetParams = {}): Observable<DossierFacets> {
    let httpParams = new HttpParams();
    for (const [key, value] of Object.entries(params)) {
      if (value !== undefined && value !== null && value !== '') httpParams = httpParams.set(key, String(value));
    }
    return this.http.get<DossierFacets>(`${this.apiUrl}/facets`, {
      params: httpParams,
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  /**
   * Nombre de dossiers d'un type (ex. pour afficher le pipeline B2B s'il y a des démos). Sans
   * notification : un refus (403, demandes de démo hors de l'équipe Atlas) veut dire « aucun ».
   */
  countByCaseType(caseType: string): Observable<number> {
    return this.list({ caseType, size: 1 }, true).pipe(map(page => page.totalElements));
  }

  /** Statut courant et transitions permises par le workflow du type de dossier. */
  transitions(id: number): Observable<DossierTransitions> {
    return this.http.get<DossierTransitions>(`${this.apiUrl}/${id}/transitions`);
  }

  /** Change le statut par code ; le serveur valide la transition, l'écran dit lui-même un refus. */
  changeStatus(id: number, change: DossierStatusChange): Observable<DossierResponse | StatusChangeRequestView> {
    return this.http.patch<DossierResponse | StatusChangeRequestView>(`${this.apiUrl}/${id}/status`, change, { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }

  patchLead(id: number, leadName: string, leadPhone: string): Observable<DossierResponse> {
    const request: DossierLeadPatchRequest = { leadName, leadPhone };
    return this.http.patch<DossierResponse>(`${this.apiUrl}/${id}/lead`, request);
  }

  /** Notes libres du dossier ; un texte vide les efface. */
  updateNotes(id: number, notes: string): Observable<DossierResponse> {
    return this.http.patch<DossierResponse>(`/api/v1/dossiers/${id}/notes`, { notes });
  }

  /**
   * Dossiers ouverts de l'agence de même téléphone (toute écriture) ou de même e-mail (SF-31,
   * EX-QDD-011) ; `excludeId` retire le dossier dont on part.
   */
  checkDuplicates(phone: string, email = '', excludeId?: number): Observable<DossierResponse[]> {
    let params = new HttpParams();
    if (phone) params = params.set('phone', phone);
    if (email) params = params.set('email', email);
    if (excludeId != null) params = params.set('excludeId', String(excludeId));

    return this.http
      .get<DossierResponse[]>(`${this.apiUrl}/check-duplicates`, {
        params,
        observe: 'response'
      })
      .pipe(
        map((res: HttpResponse<DossierResponse[]>) => {
          // 204 => body = null => []
          return res.body ?? [];
        })
      );
  }

  /** Archive le dossier : il disparaît des écrans, rien n'est effacé (409 s'il porte une facture, un mandat…). */
  archive(id: number): Observable<void> {
    return this.http.post<void>(`${this.apiUrl}/${id}/archive`, {}, { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }

  /** Dossiers archivés de l'agence, les derniers d'abord (administrateur). */
  archived(): Observable<ArchivedDossier[]> {
    return this.http.get<ArchivedDossier[]>(`${this.apiUrl}/archived`);
  }

  restore(id: number): Observable<void> {
    return this.http.post<void>(`${this.apiUrl}/${id}/restore`, {});
  }

  /** L'utilisateur connecté prend un dossier à attribuer (409 s'il est déjà suivi). */
  claim(id: number): Observable<DossierResponse> {
    return this.http.post<DossierResponse>(`${this.apiUrl}/${id}/claim`, {});
  }

  /** Réassigne un dossier (manager ou admin) ; userId null = remettre à attribuer. */
  assign(id: number, userId: string | null): Observable<DossierResponse> {
    return this.http.post<DossierResponse>(`${this.apiUrl}/${id}/assign`, { userId });
  }

  /** Réassignation groupée (manager ou admin). */
  bulkReassign(ids: number[], userId: string | null): Observable<BulkOperationResponse> {
    return this.http.post<BulkOperationResponse>(`${this.apiUrl}/bulk-reassign`, { ids, userId });
  }

  /** Change le statut de plusieurs dossiers (nom historique : bulk-assign). */
  bulkAssign(request: DossierBulkAssignRequest): Observable<BulkOperationResponse> {
    return this.http.post<BulkOperationResponse>(`${this.apiUrl}/bulk-assign`, request);
  }

  getPendingCount(): Observable<number> {
    // Spring Data pagination requires size >= 1; using size=1 to minimize data transfer
    // while still retrieving totalElements from the paginated response
    return this.list({ status: DossierStatus.NEW, size: 1 }).pipe(
      map(page => page.totalElements)
    );
  }
}
