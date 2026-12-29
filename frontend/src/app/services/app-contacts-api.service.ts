import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Import des contacts Google et Outlook d'un membre (SF-18). */
export interface ContactsConnection {
  id: number;
  provider: 'GOOGLE' | 'MICROSOFT';
  label: string;
  account: string | null;
  status: string;
}

export type BookState = 'NEW' | 'IMPORTED' | 'PROPOSED' | 'NO_DETAILS';

export interface BookGroup { id: string; name: string; size: number; followed: boolean; followId: number | null; proposed: number; }
export interface BookPerson { id: string; name: string; phone: string | null; email: string | null; groups: string[]; state: BookState; contactId: number | null; }

/** `GET /api/v1/integrations/contacts/{id}/candidates` : lu chez l'éditeur, rien n'est gardé. */
export interface ContactBook {
  connectionId: number;
  label: string;
  account: string | null;
  truncated: boolean;
  total: number;
  groups: BookGroup[];
  people: BookPerson[];
}

export type ImportMode = 'COMPLETE' | 'IGNORE' | 'CREATE';
export type ImportOutcome = 'CREATED' | 'COMPLETED' | 'IGNORED' | 'ALREADY_IMPORTED' | 'NO_DETAILS' | 'HIDDEN';

export interface ImportLine {
  id: string;
  name: string;
  phone: string | null;
  email: string | null;
  outcome: ImportOutcome;
  reason: string;
  match: { id: number; name: string; sameName: boolean } | null;
  contactId: number | null;
}

export interface AppContactsReport {
  simulated: boolean;
  created: number;
  completed: number;
  ignored: number;
  alreadyImported: number;
  withoutDetails: number;
  lines: ImportLine[];
  followedGroups: string[];
  importJobId: number | null;
}

export interface FollowedGroup { id: number; connectionId: number; app: string; name: string | null; proposed: number; }

export type DossierKind = 'BUYER' | 'TENANT' | 'SELLER' | 'LANDLORD';

/** Au plus ce nombre de contacts par appel : au-delà, l'écran envoie par lots. */
export const IMPORT_BATCH = 2000;

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
const BASE = '/api/v1/integrations/contacts';

@Injectable({ providedIn: 'root' })
export class AppContactsApiService {
  private readonly http = inject(HttpClient);

  connections(): Observable<ContactsConnection[]> {
    return this.http.get<ContactsConnection[]>(`${BASE}/connections`, silent());
  }

  book(connectionId: number, q?: string, group?: string): Observable<ContactBook> {
    let params = new HttpParams();
    if (q) params = params.set('q', q);
    if (group) params = params.set('group', group);
    return this.http.get<ContactBook>(`${BASE}/${connectionId}/candidates`, { params, ...silent() });
  }

  importContacts(connectionId: number, body: { ids: string[]; follow?: string[]; modes?: Partial<Record<string, ImportMode>>; simulate?: boolean }): Observable<AppContactsReport> {
    return this.http.post<AppContactsReport>(`${BASE}/${connectionId}/import`, body, silent());
  }

  dismiss(connectionId: number, ids: string[]): Observable<{ dismissed: number }> {
    return this.http.post<{ dismissed: number }>(`${BASE}/${connectionId}/proposals/dismiss`, { ids }, silent());
  }

  groups(): Observable<FollowedGroup[]> {
    return this.http.get<FollowedGroup[]>(`${BASE}/groups`, silent());
  }

  unfollow(id: number): Observable<void> {
    return this.http.delete<void>(`${BASE}/groups/${id}`, silent());
  }

  createDossier(contactId: number, kind: DossierKind): Observable<{ dossierId: number; contactId: number; caseType: string }> {
    return this.http.post<{ dossierId: number; contactId: number; caseType: string }>(`${BASE}/dossiers`, { contactId, kind }, silent());
  }
}
