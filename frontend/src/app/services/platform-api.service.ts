import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export type OrganizationType = 'AGENCY' | 'OWNER' | 'PLATFORM';

export interface PlatformOrganization {
  orgId: string;
  name: string;
  type: OrganizationType;
  city: string | null;
  verified: boolean;
  createdAt: string;
  suspendedAt: string | null;
}

export interface JournalEntry {
  id: number;
  occurredAt: string;
  actorId: string;
  actorName: string;
  action: string;
  orgId: string | null;
  target: string | null;
  reason: string | null;
}

export interface PlatformPage<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
}

/** Console de la plateforme (SF-26) : organisations et journal, réservés à SUPER_ADMIN. */
@Injectable({ providedIn: 'root' })
export class PlatformApiService {
  private readonly http = inject(HttpClient);

  organizations(f: { q?: string; type?: string; suspended?: boolean; page?: number }): Observable<PlatformPage<PlatformOrganization>> {
    return this.http.get<PlatformPage<PlatformOrganization>>('/api/v1/admin/organizations', { params: params(f) });
  }

  suspend(orgId: string, reason: string): Observable<PlatformOrganization> {
    return this.http.post<PlatformOrganization>(`/api/v1/admin/organizations/${encodeURIComponent(orgId)}/suspend`, { reason });
  }

  reactivate(orgId: string, reason: string): Observable<PlatformOrganization> {
    return this.http.post<PlatformOrganization>(`/api/v1/admin/organizations/${encodeURIComponent(orgId)}/reactivate`, { reason });
  }

  journal(f: { orgId?: string; action?: string; page?: number }): Observable<PlatformPage<JournalEntry>> {
    return this.http.get<PlatformPage<JournalEntry>>('/api/v1/admin/journal', { params: params(f) });
  }
}

/** Un filtre vide n'est pas envoyé. */
function params(filters: Record<string, string | number | boolean | undefined>): HttpParams {
  return Object.entries(filters).reduce(
    (p, [key, value]) => (value === undefined || value === '' ? p : p.set(key, value)),
    new HttpParams(),
  );
}
