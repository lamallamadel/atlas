import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'EXPIRED';

/** Demande de passage de statut en attente de la validation d'un manager. */
export interface StatusChangeRequestView {
  id: number;
  dossierId: number;
  dossierName: string | null;
  fromCode: string | null;
  fromName: string | null;
  toCode: string;
  toName: string;
  status: ApprovalStatus;
  requestedBy: string | null;
  reason: string | null;
  lossReason: string | null;
  wonReason: string | null;
  createdAt: string;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
}

/** Réponse 202 d'un changement de statut : le passage attend une validation. */
export function isApprovalRequest(r: unknown): r is StatusChangeRequestView {
  return !!r && typeof r === 'object' && 'toCode' in r && 'requestedBy' in r && (r as StatusChangeRequestView).status === 'PENDING';
}

export const APPROVAL_LABEL: Record<ApprovalStatus, string> = {
  PENDING: 'En attente',
  APPROVED: 'Validée',
  REJECTED: 'Refusée',
  CANCELLED: 'Retirée',
  EXPIRED: 'Périmée',
};

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class StatusApprovalApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/status-change-requests';

  list(filter: { dossierId?: number; status?: ApprovalStatus } = {}): Observable<StatusChangeRequestView[]> {
    let params = new HttpParams();
    if (filter.dossierId != null) params = params.set('dossierId', filter.dossierId);
    if (filter.status) params = params.set('status', filter.status);
    return this.http.get<StatusChangeRequestView[]>(this.base, { params });
  }
  approve(id: number, note?: string): Observable<StatusChangeRequestView> {
    return this.http.post<StatusChangeRequestView>(`${this.base}/${id}/approve`, { note: note || null }, silent());
  }
  reject(id: number, note?: string): Observable<StatusChangeRequestView> {
    return this.http.post<StatusChangeRequestView>(`${this.base}/${id}/reject`, { note: note || null }, silent());
  }
  cancel(id: number): Observable<StatusChangeRequestView> {
    return this.http.post<StatusChangeRequestView>(`${this.base}/${id}/cancel`, {}, silent());
  }
}
