import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Fournisseur d'IA qui sert Atlas IA (SF-29). La clé n'est jamais renvoyée. */
export type LlmProviderKind = 'ANTHROPIC' | 'OPENAI' | 'CEREBRAS' | 'MISTRAL' | 'OPENAI_COMPATIBLE';

export interface LlmProviderView {
  provider: LlmProviderKind;
  model: string;
  baseUrl: string | null;
  verifiedAt: string | null;
  /** Vrai quand c'est la clé de l'agence ; faux pour le défaut d'Atlas. */
  ownedByAgency: boolean;
}

export interface LlmProviderRequest {
  provider: LlmProviderKind;
  model: string;
  baseUrl: string | null;
  apiKey: string;
  /** Accord de l'agence pour l'envoi de ses données ; exigé à l'enregistrement. */
  transferAccepted?: boolean;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class LlmProviderApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/integrations/llm/agency';

  /** Sans configuration propre, le serveur répond 204 : le corps est alors vide. */
  get(): Observable<LlmProviderView | null> {
    return this.http.get<LlmProviderView | null>(this.base, silent());
  }

  save(req: LlmProviderRequest): Observable<LlmProviderView> {
    return this.http.put<LlmProviderView>(this.base, req, silent());
  }

  test(req: LlmProviderRequest): Observable<void> {
    return this.http.post<void>(`${this.base}/test`, req, silent());
  }

  reset(): Observable<void> {
    return this.http.delete<void>(this.base);
  }

  /** Défaut de la plateforme (SUPER_ADMIN) : lecture, puis enregistrement après test serveur. */
  platformGet(): Observable<LlmProviderView | null> {
    return this.http.get<LlmProviderView | null>(this.platformBase, silent());
  }

  platformSave(req: LlmProviderRequest): Observable<LlmProviderView> {
    return this.http.put<LlmProviderView>(this.platformBase, req, silent());
  }

  /** Fournisseur des agences qui ont choisi l'Europe. */
  europeGet(): Observable<LlmProviderView | null> {
    return this.http.get<LlmProviderView | null>(`${this.platformBase}/europe`, silent());
  }

  europeSave(req: LlmProviderRequest): Observable<LlmProviderView> {
    return this.http.put<LlmProviderView>(`${this.platformBase}/europe`, req, silent());
  }

  private readonly platformBase = '/api/v1/admin/llm/platform';
}
