import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import type { AccountKind, AccountStatus } from './people-api.service';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

// ── Côté client (lien personnel, sans compte) ─────────────────────────

export interface ClientSpaceAgency {
  name: string;
  logoUrl: string | null;
  phone: string | null;
  email: string | null;
  website: string | null;
  pageUrl: string | null;
}

export interface ClientSpaceAgent {
  name: string;
  phone: string | null;
  email: string | null;
}

export type StepState = 'DONE' | 'CURRENT' | 'TODO';

export interface ClientSpaceProgress {
  kind: string;
  headline: string;
  stage: 'OPEN' | 'WON' | 'LOST';
  steps: { label: string; state: StepState }[];
}

export interface ClientSpaceListing {
  id: number;
  title: string | null;
  city: string | null;
  price: number | null;
  currency: string | null;
  surface: number | null;
  type: string | null;
  photo: string | null;
  published: boolean;
}

export interface ClientSpaceAppointment {
  id: number;
  start: string;
  end: string;
  location: string | null;
  status: string;
}

export interface ClientSpaceDocument {
  id: number;
  name: string;
  contentType: string | null;
  size: number | null;
  at: string | null;
}

export interface ClientSpaceMessage {
  id: number;
  author: 'CLIENT' | 'AGENT';
  body: string;
  at: string;
}

export type AppointmentRequestStatus = 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'CANCELLED';

export interface ClientSpaceAppointmentRequest {
  id: number;
  start: string;
  end: string;
  notes: string | null;
  status: AppointmentRequestStatus;
  agentResponse: string | null;
  appointmentId: number | null;
  createdAt: string;
}

export interface ClientSpaceRecommendation {
  listing: ClientSpaceListing;
  score: number | null;
  reasons: string[];
  interest: 'INTERESTED' | 'NOT_INTERESTED' | null;
}

export interface ClientSpaceSurvey {
  id: number;
  title: string;
  createdAt: string;
}

export type ConsentChannel = 'WHATSAPP' | 'EMAIL' | 'SMS';
export type ConsentUse = 'TRANSACTIONNEL' | 'MARKETING';

export interface ClientSpaceConsent {
  channel: ConsentChannel;
  type: ConsentUse;
  granted: boolean;
}

export interface ClientSpace {
  firstName: string;
  agency: ClientSpaceAgency;
  agent: ClientSpaceAgent | null;
  progress: ClientSpaceProgress;
  listing: ClientSpaceListing | null;
  appointments: ClientSpaceAppointment[];
  updates: { at: string; text: string }[];
  documents: ClientSpaceDocument[];
  messages: ClientSpaceMessage[];
  requests: ClientSpaceAppointmentRequest[];
  recommendations: ClientSpaceRecommendation[];
  surveys: ClientSpaceSurvey[];
  consents: ClientSpaceConsent[];
  linkExpiresAt: string;
  /** Dossiers que le même lien ouvre ; vide quand il n'y en a qu'un. */
  dossiers: ClientSpaceDossier[];
  accounts: ClientSpaceAccount[];
  /** Lien d'un cotitulaire : suivi et documents, en lecture. */
  coHolder: boolean;
}

export interface ClientSpaceDossier {
  id: number;
  kind: string;
  stage: 'OPEN' | 'WON' | 'LOST';
  createdAt: string;
  current: boolean;
}

export interface ClientSpaceAccount {
  id: number;
  kind: AccountKind;
  status: AccountStatus;
  openedAt: string;
  closedAt: string | null;
}

/** Jeton du lien, et dossier choisi parmi ceux qu'il ouvre (absent : celui du lien). */
export interface ClientSpaceAccess {
  token: string;
  dossierId: number | null;
}

export interface SurveyAnswer {
  overall: number;
  communication?: number | null;
  responsiveness?: number | null;
  professionalism?: number | null;
  comments?: string | null;
}

// ── Côté agence (onglet du dossier) ───────────────────────────────────

export type InviteChannel = 'WHATSAPP' | 'EMAIL' | 'LINK';

export interface ClientSpaceLinkStatus {
  active: boolean;
  url: string | null;
  channel: InviteChannel | null;
  sentAt: string | null;
  sentBy: string | null;
  expiresAt: string | null;
  lastUsedAt: string | null;
  hasPhone: boolean;
  hasEmail: boolean;
  whatsAppReady: boolean;
}

export interface ClientSpaceSurveyResult {
  id: number;
  title: string;
  createdAt: string;
  completedAt: string | null;
  overall: number | null;
  communication: number | null;
  responsiveness: number | null;
  professionalism: number | null;
  comments: string | null;
}

export interface ClientSpaceCoHolder {
  contactId: number;
  name: string;
  /** Vide tant qu'il n'a pas de lien. */
  url: string | null;
  expiresAt: string | null;
  lastUsedAt: string | null;
}

export interface ClientSpacePro {
  link: ClientSpaceLinkStatus;
  messages: ClientSpaceMessage[];
  unread: number;
  requests: ClientSpaceAppointmentRequest[];
  surveys: ClientSpaceSurveyResult[];
  sharedDocuments: number;
  coHolders: ClientSpaceCoHolder[];
}

/**
 * Espace client. Le jeton du lien part dans l'en-tête `X-Client-Token`, pas dans l'URL de l'API,
 * pour rester hors des journaux du serveur.
 */
@Injectable({ providedIn: 'root' })
export class ClientSpaceApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/portal/espace-client';

  private headers(access: ClientSpaceAccess): HttpHeaders {
    const headers = new HttpHeaders({ 'X-Client-Token': access.token });
    return access.dossierId == null ? headers : headers.set('X-Client-Dossier', String(access.dossierId));
  }

  /** La page affiche elle-même le lien périmé et les refus : pas de notification globale. */
  private silent(): HttpContext {
    return new HttpContext().set(SILENT_HTTP_ERRORS, true);
  }

  private post(access: ClientSpaceAccess, path: string, body: unknown): Observable<ClientSpace> {
    return this.http.post<ClientSpace>(`${this.base}${path}`, body, { headers: this.headers(access), context: this.silent() });
  }

  view(access: ClientSpaceAccess): Observable<ClientSpace> {
    return this.http.get<ClientSpace>(this.base, { headers: this.headers(access), context: this.silent() });
  }

  sendMessage(access: ClientSpaceAccess, body: string): Observable<ClientSpace> {
    return this.post(access, '/messages', { body });
  }

  requestAppointment(access: ClientSpaceAccess, req: { start: string; end: string; location?: string | null; notes?: string | null }): Observable<ClientSpace> {
    return this.post(access, '/appointment-requests', req);
  }

  cancelRequest(access: ClientSpaceAccess, id: number): Observable<ClientSpace> {
    return this.post(access, `/appointment-requests/${id}/cancel`, {});
  }

  document(access: ClientSpaceAccess, id: number): Observable<Blob> {
    return this.http.get(`${this.base}/documents/${id}`, { headers: this.headers(access), responseType: 'blob', context: this.silent() });
  }

  interest(access: ClientSpaceAccess, annonceId: number, interested: boolean): Observable<ClientSpace> {
    return this.post(access, `/recommendations/${annonceId}/interest`, { interested });
  }

  answerSurvey(access: ClientSpaceAccess, id: number, answer: SurveyAnswer): Observable<ClientSpace> {
    return this.post(access, `/surveys/${id}`, answer);
  }

  setConsent(access: ClientSpaceAccess, channel: ConsentChannel, type: ConsentUse, granted: boolean): Observable<ClientSpace> {
    return this.post(access, '/consents', { channel, type, granted });
  }

  // ── Agence ──

  private pro(dossierId: number): string {
    return `/api/v1/dossiers/${dossierId}/client-space`;
  }

  proView(dossierId: number): Observable<ClientSpacePro> {
    return this.http.get<ClientSpacePro>(this.pro(dossierId), { context: this.silent() });
  }

  invite(dossierId: number, channel: InviteChannel): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/invitations`, { channel }, { context: this.silent() });
  }

  revoke(dossierId: number): Observable<ClientSpacePro> {
    return this.http.delete<ClientSpacePro>(`${this.pro(dossierId)}/link`, { context: this.silent() });
  }

  inviteCoHolder(dossierId: number, contactId: number): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/co-holders/${contactId}/link`, {}, { context: this.silent() });
  }

  revokeCoHolder(dossierId: number, contactId: number): Observable<ClientSpacePro> {
    return this.http.delete<ClientSpacePro>(`${this.pro(dossierId)}/co-holders/${contactId}/link`, { context: this.silent() });
  }

  reply(dossierId: number, body: string): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/messages`, { body }, { context: this.silent() });
  }

  markRead(dossierId: number): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/messages/read`, {}, { context: this.silent() });
  }

  accept(dossierId: number, requestId: number, body: { start?: string | null; end?: string | null; location?: string | null; message?: string | null; confirmOutsideHours?: boolean }): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/appointment-requests/${requestId}/accept`, body, { context: this.silent() });
  }

  decline(dossierId: number, requestId: number, message: string | null): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/appointment-requests/${requestId}/decline`, { message }, { context: this.silent() });
  }

  requestSurvey(dossierId: number): Observable<ClientSpacePro> {
    return this.http.post<ClientSpacePro>(`${this.pro(dossierId)}/surveys`, {}, { context: this.silent() });
  }

  setDocumentShared(documentId: number, shared: boolean): Observable<{ id: number; sharedWithClient: boolean }> {
    return this.http.patch<{ id: number; sharedWithClient: boolean }>(`/api/v1/documents/${documentId}/client-sharing`, { shared }, { context: this.silent() });
  }
}
