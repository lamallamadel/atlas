import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** E-mail rattaché à un dossier (SF-17) : texte seul, jamais de HTML. */
export interface DossierEmail {
  id: number;
  dossierId: number;
  direction: 'INBOUND' | 'OUTBOUND';
  from: string | null;
  to: string[];
  cc: string[];
  subject: string | null;
  preview: string | null;
  text: string | null;
  at: string;
  attachments: { name: string; type: string | null; size: number }[];
  attachedByHand: boolean;
  canRemove: boolean;
}

/** Résultat d'une recherche dans sa propre boîte ; rien n'est enregistré. */
export interface MailSearchHit {
  connectionId: number;
  mailbox: string | null;
  id: string;
  threadId: string | null;
  from: string | null;
  to: string[];
  subject: string | null;
  at: string;
  privateSender: boolean;
  inDossier: boolean;
}

export interface MailboxView {
  connectionId: number;
  app: string;
  account: string | null;
  status: string;
  phase: 'INITIAL' | 'LIVE';
  percent: number | null;
  read: number;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class MailApiService {
  private readonly http = inject(HttpClient);

  ofDossier(dossierId: number): Observable<DossierEmail[]> {
    return this.http.get<DossierEmail[]>(`/api/v1/dossiers/${dossierId}/emails`, silent());
  }

  remove(emailId: number, dossierId: number): Observable<void> {
    return this.http.delete<void>(`/api/v1/emails/${emailId}/dossiers/${dossierId}`, silent());
  }

  search(q: string, dossierId: number): Observable<MailSearchHit[]> {
    return this.http.get<MailSearchHit[]>('/api/v1/integrations/mail/search', {
      ...silent(), params: { q, dossierId },
    });
  }

  attach(dossierId: number, connectionId: number, threadId: string): Observable<{ attached: number; alreadyThere: number; privateSkipped: number }> {
    return this.http.post<{ attached: number; alreadyThere: number; privateSkipped: number }>(
      `/api/v1/dossiers/${dossierId}/emails/attach`, { connectionId, threadId }, silent());
  }

  mailboxes(): Observable<MailboxView[]> {
    return this.http.get<MailboxView[]>('/api/v1/integrations/mail/mailboxes', silent());
  }

  privateSenders(): Observable<string[]> {
    return this.http.get<{ values: string[] }>('/api/v1/integrations/mail/private-senders', silent())
      .pipe(map((r) => r.values));
  }

  savePrivateSenders(values: string[]): Observable<string[]> {
    return this.http.put<{ values: string[] }>('/api/v1/integrations/mail/private-senders', { values }, silent())
      .pipe(map((r) => r.values));
  }
}
