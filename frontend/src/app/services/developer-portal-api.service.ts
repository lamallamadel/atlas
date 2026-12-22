import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { Observable } from 'rxjs';
import {
  ApiKey,
  CreateApiKeyRequest,
  UpdateApiKeyRequest,
  WebhookSubscription,
  CreateWebhookRequest,
  WebhookDelivery,
  ApiUsage,
  WebhookStatus
} from '../models/api-marketplace.models';

/** L'écran affiche lui-même l'erreur de création (pas de double message). */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({
  providedIn: 'root'
})
export class DeveloperPortalApiService {
  private baseUrl = '/api/v1/developer';

  constructor(private http: HttpClient) {}

  // API Keys
  createApiKey(request: CreateApiKeyRequest): Observable<ApiKey> {
    return this.http.post<ApiKey>(`${this.baseUrl}/api-keys`, request, silent());
  }

  listApiKeys(): Observable<ApiKey[]> {
    return this.http.get<ApiKey[]>(`${this.baseUrl}/api-keys`);
  }

  getApiKey(id: number): Observable<ApiKey> {
    return this.http.get<ApiKey>(`${this.baseUrl}/api-keys/${id}`);
  }

  /** Portée et limite d'une clé active. */
  updateApiKey(id: number, request: UpdateApiKeyRequest): Observable<ApiKey> {
    return this.http.patch<ApiKey>(`${this.baseUrl}/api-keys/${id}`, request, silent());
  }

  /** Plus haute limite par minute qu'une clé de l'agence peut avoir. */
  getKeyLimits(): Observable<{ ceiling: number }> {
    return this.http.get<{ ceiling: number }>(`${this.baseUrl}/api-keys/limits`);
  }

  revokeApiKey(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/api-keys/${id}`);
  }

  /** Utilisation de l'API par l'agence (7, 30 ou 90 jours). */
  getUsageStats(days: 7 | 30 | 90): Observable<ApiUsageStats> {
    return this.http.get<ApiUsageStats>(`${this.baseUrl}/usage`, { params: new HttpParams().set('days', days) });
  }

  getApiKeyUsage(id: number, days = 30): Observable<ApiUsage[]> {
    const params = new HttpParams().set('days', days.toString());
    return this.http.get<ApiUsage[]>(`${this.baseUrl}/api-keys/${id}/usage`, { params });
  }

  // Webhooks
  createWebhook(request: CreateWebhookRequest): Observable<WebhookSubscription> {
    return this.http.post<WebhookSubscription>(`${this.baseUrl}/webhooks`, request, silent());
  }

  listWebhooks(): Observable<WebhookSubscription[]> {
    return this.http.get<WebhookSubscription[]>(`${this.baseUrl}/webhooks`);
  }

  getWebhook(id: number): Observable<WebhookSubscription> {
    return this.http.get<WebhookSubscription>(`${this.baseUrl}/webhooks/${id}`);
  }

  updateWebhookStatus(id: number, status: WebhookStatus): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/webhooks/${id}/status`, { status });
  }

  deleteWebhook(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/webhooks/${id}`);
  }

  getWebhookDeliveries(id: number, page = 0, size = 20): Observable<{ content: WebhookDelivery[] }> {
    const params = new HttpParams()
      .set('page', page.toString())
      .set('size', size.toString());
    return this.http.get<{ content: WebhookDelivery[] }>(`${this.baseUrl}/webhooks/${id}/deliveries`, { params });
  }
}

export interface ApiUsageStats {
  days: number;
  from: string;
  to: string;
  totals: { requests: number; errors: number; rateLimited: number; avgResponseMs: number | null };
  daily: { date: string; requests: number; errors: number; rateLimited: number }[];
  endpoints: { endpoint: string; requests: number; errors: number; avgResponseMs: number | null }[];
  keys: {
    id: number; name: string; prefix: string; tier: string; status: string | null; limitPerMinute: number;
    requests: number; errors: number; rateLimited: number; lastUsedAt: string | null;
  }[];
}
