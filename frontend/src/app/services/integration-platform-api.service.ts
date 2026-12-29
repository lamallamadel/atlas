import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { IntegrationProduct, IntegrationProvider } from './integration-connections-api.service';
import type { PlatformPage } from './platform-api.service';

/** Une application vue par l'équipe Atlas, pour toutes les agences (SF-15, EX-INT-015, EX-INT-016). */
export interface PlatformIntegrationApp {
  product: IntegrationProduct;
  provider: IntegrationProvider;
  label: string;
  /** Identifiants OAuth de la plateforme présents sur le serveur. */
  configured: boolean;
  suspended: boolean;
  suspendedAt: string | null;
  earlyAccess: boolean;
  /** Testeurs de cette application. */
  testers: number;
  /** Adresses distinctes inscrites pour l'éditeur, toutes applications : la limite porte sur elles. */
  providerTesters: number;
  maxTesters: number;
  activeConnections: number;
}

export interface PlatformIntegrationTester {
  id: number;
  email: string;
}

export type IntegrationEventType =
  | 'CONNECTED' | 'INCOMPLETE' | 'RECONNECT_REQUIRED' | 'SYNC_DELAYED' | 'RECOVERED' | 'DISCONNECTED'
  | 'REVOKE_FAILED' | 'PURGED' | 'EXPIRED' | 'MEMBER_LEFT' | 'LINKER_LEFT' | 'APP_FORBIDDEN' | 'SUSPENDED' | 'RESUMED';

/** Ligne du journal technique : ni jeton, ni compte relié, ni contenu (EX-INT-014). */
export interface PlatformIntegrationEvent {
  id: number;
  at: string;
  orgId: string;
  userId: string | null;
  product: IntegrationProduct;
  provider: IntegrationProvider;
  type: IntegrationEventType;
  detail: string | null;
}

/** Les erreurs sont dites par l'écran lui-même. */
function silent(): { context: HttpContext } {
  return { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };
}

function app(a: { product: IntegrationProduct; provider: IntegrationProvider }): string {
  return `/api/v1/admin/integrations/${a.product.toLowerCase()}/${a.provider.toLowerCase()}`;
}

/** Routes `SUPER_ADMIN` du socle des intégrations : suspension, accès anticipé, testeurs, journal. */
@Injectable({ providedIn: 'root' })
export class IntegrationPlatformApiService {
  private readonly http = inject(HttpClient);

  apps(): Observable<PlatformIntegrationApp[]> {
    return this.http.get<PlatformIntegrationApp[]>('/api/v1/admin/integrations', silent());
  }

  setSuspended(a: PlatformIntegrationApp, suspended: boolean): Observable<{ suspended: boolean; connections: number }> {
    return this.http.put<{ suspended: boolean; connections: number }>(`${app(a)}/suspended`, { suspended }, silent());
  }

  setEarlyAccess(a: PlatformIntegrationApp, earlyAccess: boolean): Observable<PlatformIntegrationApp> {
    return this.http.put<PlatformIntegrationApp>(`${app(a)}/early-access`, { earlyAccess }, silent());
  }

  testers(a: PlatformIntegrationApp): Observable<PlatformIntegrationTester[]> {
    return this.http.get<PlatformIntegrationTester[]>(`${app(a)}/testers`, silent());
  }

  addTester(a: PlatformIntegrationApp, email: string): Observable<PlatformIntegrationTester> {
    return this.http.post<PlatformIntegrationTester>(`${app(a)}/testers`, { email }, silent());
  }

  removeTester(a: PlatformIntegrationApp, id: number): Observable<void> {
    return this.http.delete<void>(`${app(a)}/testers/${id}`, silent());
  }

  events(f: { product?: string; provider?: string; orgId?: string; page?: number }): Observable<PlatformPage<PlatformIntegrationEvent>> {
    const params = Object.entries(f).reduce(
      (p, [key, value]) => (value === undefined || value === '' ? p : p.set(key, value)),
      new HttpParams(),
    );
    return this.http.get<PlatformPage<PlatformIntegrationEvent>>('/api/v1/admin/integrations/events', { params, ...silent() });
  }
}
