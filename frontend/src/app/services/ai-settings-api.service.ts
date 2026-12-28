import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export type AiRegion = 'STANDARD' | 'EUROPE';

export interface AiFieldView {
  code: string;
  group: string;
  label: string;
  allowed: boolean;
}

/** Accord et réglages d'IA de l'agence (SF-27). */
export interface AiSettingsView {
  generative: boolean;
  /** Allumée, et un fournisseur de la région choisie est réglé. */
  available: boolean;
  region: AiRegion;
  europeConfigured: boolean;
  files: boolean;
  fields: AiFieldView[];
  annex: { version: string; acceptedAt: string; acceptedBy: string } | null;
  /** Version à accepter ; vide = texte pas encore publié. */
  annexVersion: string;
  editable: boolean;
}

export interface AiSettingsChange {
  generative: boolean;
  region: AiRegion;
  files: boolean;
  fieldsOff: string[];
  acceptAnnex: boolean;
}

export interface AiUsageRow {
  orgId: string;
  function: string;
  provider: string;
  calls: number;
  failures: number;
  tokensIn: number;
  tokensOut: number;
  averageMs: number;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class AiSettingsApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/integrations/llm/agency/settings';

  get(): Observable<AiSettingsView> {
    return this.http.get<AiSettingsView>(this.base, silent());
  }

  save(change: AiSettingsChange): Observable<AiSettingsView> {
    return this.http.put<AiSettingsView>(this.base, change, silent());
  }

  /** Possible même en lecture seule. */
  switchOff(): Observable<AiSettingsView> {
    return this.http.delete<AiSettingsView>(this.base, silent());
  }

  /** Équipe Atlas : appels par agence et par fonction. */
  usage(days: number): Observable<AiUsageRow[]> {
    return this.http.get<AiUsageRow[]>('/api/v1/admin/ai/usage', { params: { days }, ...silent() });
  }
}
