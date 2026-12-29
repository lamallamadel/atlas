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
  /** État du socle des intégrations (CONNECTEE, INCOMPLETE, EN_ERREUR, A_RECONNECTER, SUSPENDUE). */
  state?: string | null;
  /** Agenda où Atlas écrit ; nul : l'agenda principal. */
  calendarId?: string | null;
  calendarName?: string | null;
  /** Visioconférence des rendez-vous à distance. */
  onlineMeetings?: 'MEET' | 'TEAMS' | null;
}

/** Un agenda du compte où Atlas peut écrire. */
export interface CalendarChoice {
  id: string;
  name: string;
  primary: boolean;
  selected: boolean;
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
  /** `purge` : les événements créés par Atlas sont aussi effacés de l'agenda. */
  disconnect(purge = false): Observable<void> {
    return this.http.delete<void>(purge ? `${this.base}?purge=true` : this.base, silent());
  }
  calendars(): Observable<CalendarChoice[]> { return this.http.get<CalendarChoice[]>(`${this.base}/calendars`, silent()); }
  choose(calendarId: string): Observable<CalendarStatus> {
    return this.http.put<CalendarStatus>(`${this.base}/target`, { calendarId }, silent());
  }
}
