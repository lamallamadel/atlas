import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Téléphonie de l'agence (Twilio) : le jeton n'est jamais renvoyé. */
export interface VoiceConfig {
  configured: boolean;
  enabled: boolean;
  accountSid: string | null;
  callerNumber: string | null;
  friendlyName: string | null;
  verifiedAt: string | null;
}
export interface VoiceAvailability { enabled: boolean; agentPhone: boolean; callerNumber: string | null }
export type VoiceCallStatus = 'RINGING_AGENT' | 'CONNECTING' | 'ENDED' | 'AGENT_UNREACHED' | 'FAILED';
export interface VoiceCall { id: number; dossierId: number; status: VoiceCallStatus; outcome: string | null; durationSeconds: number | null; createdAt: string }

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class VoiceApiService {
  private readonly http = inject(HttpClient);

  config(): Observable<VoiceConfig> { return this.http.get<VoiceConfig>('/api/v1/integrations/voice/config', silent()); }
  saveConfig(body: { accountSid: string; authToken: string; callerNumber: string }): Observable<VoiceConfig> {
    return this.http.put<VoiceConfig>('/api/v1/integrations/voice/config', body, silent());
  }
  removeConfig(): Observable<void> { return this.http.delete<void>('/api/v1/integrations/voice/config', silent()); }
  availability(): Observable<VoiceAvailability> { return this.http.get<VoiceAvailability>('/api/v1/voice-calls/availability', silent()); }
  dial(dossierId: number): Observable<VoiceCall> { return this.http.post<VoiceCall>(`/api/v1/dossiers/${dossierId}/calls/dial`, {}, silent()); }
  call(id: number): Observable<VoiceCall> { return this.http.get<VoiceCall>(`/api/v1/voice-calls/${id}`, silent()); }
}
