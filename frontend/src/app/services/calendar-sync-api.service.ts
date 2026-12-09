import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export type CalendarProviderId = 'GOOGLE' | 'MICROSOFT';

/** Agenda externe du membre connecté (les jetons ne quittent jamais le serveur). */
export interface CalendarStatus {
  availableProviders: CalendarProviderId[];
  provider: CalendarProviderId | null;
  accountEmail: string | null;
  /** CONNECTED, ou RECONNECT quand le fournisseur a retiré l'accès. */
  status: 'CONNECTED' | 'RECONNECT' | null;
  lastSyncAt: string | null;
  lastError: string | null;
  eventsPushed: number;
  busyBlocks: number;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class CalendarSyncApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/calendar';

  status(): Observable<CalendarStatus> { return this.http.get<CalendarStatus>(this.base); }
  connect(provider: CalendarProviderId): Observable<{ authorizationUrl: string }> {
    return this.http.post<{ authorizationUrl: string }>(`${this.base}/connect/${provider.toLowerCase()}`, {}, silent());
  }
  sync(): Observable<CalendarStatus> { return this.http.post<CalendarStatus>(`${this.base}/sync`, {}, silent()); }
  disconnect(): Observable<void> { return this.http.delete<void>(this.base, silent()); }
}
