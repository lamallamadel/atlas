import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export enum AppointmentStatus {
  SCHEDULED = 'SCHEDULED',
  COMPLETED = 'COMPLETED',
  CANCELLED = 'CANCELLED',
  /** Le client n'est pas venu. */
  NO_SHOW = 'NO_SHOW'
}

export interface AppointmentCreateRequest {
  dossierId: number;
  startTime: string;
  endTime: string;
  location?: string;
  assignedTo?: string;
  notes?: string;
  status?: AppointmentStatus;
  locale?: string;
  /** La direction confirme un horaire hors du lundi-samedi, 9 h-19 h. */
  confirmOutsideHours?: boolean;
  /** « À distance » : Meet ou Teams créé avec l'agenda relié (SF-16). */
  remote?: boolean;
  /** Lien tapé par l'agent (https), quand l'agenda n'en donne pas. Vide : l'agenda le crée. */
  meetingUrl?: string;
  /** « Inviter le client » : son e-mail est ajouté aux invités de l'événement. */
  inviteClient?: boolean;
}

/** Un champ absent garde sa valeur. */
export interface AppointmentUpdateRequest {
  startTime?: string;
  endTime?: string;
  location?: string;
  assignedTo?: string;
  notes?: string;
  status?: AppointmentStatus;
  confirmOutsideHours?: boolean;
  remote?: boolean;
  meetingUrl?: string;
  inviteClient?: boolean;
}

export interface AppointmentResponse {
  id: number;
  orgId: string;
  dossierId: number;
  startTime: string;
  endTime: string;
  location?: string;
  assignedTo?: string;
  /** Nom de l'agent assigné, quand le serveur le connaît. */
  assignedToName?: string;
  /** Nom du client du dossier. */
  leadName?: string;
  notes?: string;
  status: AppointmentStatus;
  createdAt: string;
  updatedAt: string;
  createdBy?: string;
  updatedBy?: string;
  /** Membre à qui appartient le rendez-vous. */
  ownerId?: string;
  /** Faux : la personne connectée le voit sans pouvoir le changer. */
  editable?: boolean;
  warnings?: string[];
  /** « À distance » (SF-16). */
  remote?: boolean;
  /** Lien Meet, Teams ou tapé par l'agent. */
  meetingUrl?: string | null;
  /** L'agenda relié n'a pas pu créer de lien (compte Outlook personnel). */
  meetingLinkUnavailable?: boolean;
  inviteClient?: boolean;
  /** Le client a un e-mail : il peut être invité. */
  clientEmailKnown?: boolean;
  /** Supprimé dans l'agenda du membre : « À confirmer ». */
  calendarRemovedAt?: string | null;
}

/**
 * Ligne de l'agenda. « BUSY » : l'heure prise par un collègue, sans rien d'autre que son nom.
 * « ABSENCE » : des jours entiers, sans motif. « MEETING » : une ligne par participant.
 */
export interface AgendaEntry {
  kind: 'APPOINTMENT' | 'PERSONAL' | 'BUSY' | 'MEETING' | 'ABSENCE';
  startTime: string;
  endTime: string;
  userId?: string;
  userName?: string;
  /** Créneau personnel de la personne connectée. */
  blockId?: number;
  title?: string;
  appointment?: AppointmentResponse;
  meetingId?: number;
}

export interface AgendaBlockRequest {
  title: string;
  startTime: string;
  endTime: string;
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

export interface AppointmentListParams {
  dossierId?: number;
  status?: AppointmentStatus;
  assignedTo?: string;
  /** Heures locales, sans fuseau. */
  from?: string;
  to?: string;
  page?: number;
  size?: number;
  sort?: string;
}

@Injectable({
  providedIn: 'root'
})
export class AppointmentApiService {

  private readonly apiUrl = '/api/v1/appointments';
  private readonly agendaUrl = '/api/v1/agenda';

  constructor(private http: HttpClient) { }

  list(params: AppointmentListParams = {}): Observable<Page<AppointmentResponse>> {
    let httpParams = new HttpParams();

    if (params.dossierId !== undefined) {
      httpParams = httpParams.set('dossierId', params.dossierId.toString());
    }
    if (params.status !== undefined) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params.assignedTo !== undefined) {
      httpParams = httpParams.set('assignedTo', params.assignedTo);
    }
    if (params.from !== undefined) {
      httpParams = httpParams.set('from', params.from);
    }
    if (params.to !== undefined) {
      httpParams = httpParams.set('to', params.to);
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

    return this.http.get<Page<AppointmentResponse>>(this.apiUrl, { params: httpParams });
  }

  getById(id: number): Observable<AppointmentResponse> {
    return this.http.get<AppointmentResponse>(`${this.apiUrl}/${id}`);
  }

  // L'écran qui enregistre affiche lui-même le refus de l'agenda.
  create(request: AppointmentCreateRequest): Observable<AppointmentResponse> {
    return this.http.post<AppointmentResponse>(this.apiUrl, request, this.silent());
  }

  update(id: number, request: AppointmentUpdateRequest): Observable<AppointmentResponse> {
    return this.http.put<AppointmentResponse>(`${this.apiUrl}/${id}`, request, this.silent());
  }

  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`, this.silent());
  }

  /** Rendez-vous visibles, créneaux personnels et heures occupées, sur 62 jours au plus. */
  agenda(from: string, to: string): Observable<AgendaEntry[]> {
    return this.http.get<AgendaEntry[]>(this.agendaUrl, { params: { from, to }, ...this.silent() });
  }

  createBlock(request: AgendaBlockRequest): Observable<AgendaEntry> {
    return this.http.post<AgendaEntry>(`${this.agendaUrl}/blocks`, request, this.silent());
  }

  updateBlock(id: number, request: AgendaBlockRequest): Observable<AgendaEntry> {
    return this.http.put<AgendaEntry>(`${this.agendaUrl}/blocks/${id}`, request, this.silent());
  }

  deleteBlock(id: number): Observable<void> {
    return this.http.delete<void>(`${this.agendaUrl}/blocks/${id}`, this.silent());
  }

  private silent(): { context: HttpContext } {
    return { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };
  }
}
