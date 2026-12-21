import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Applications du socle des intégrations (SF-15). Les jetons ne quittent jamais le serveur. */
export type IntegrationProduct =
  | 'CALENDAR' | 'MAIL' | 'CONTACTS' | 'FILES' | 'CRM' | 'SHEETS' | 'CHAT' | 'NOTES' | 'ACCOUNTING';
export type IntegrationProvider = 'GOOGLE' | 'MICROSOFT' | 'HUBSPOT' | 'SLACK' | 'NOTION' | 'ODOO' | 'HISAB';
export type ConnectionStatus =
  | 'CONNECTEE' | 'INCOMPLETE' | 'EN_ERREUR' | 'A_RECONNECTER' | 'DECONNECTEE' | 'SUSPENDUE';
export type ScopeLevel = 'USER' | 'ORG';

export interface IntegrationConnectionView {
  id: number;
  status: ConnectionStatus;
  statusSince: string | null;
  /** Compte relié (adresse…) ; vide pour la connexion d'autrui. */
  accountLabel: string | null;
  lastSyncAt: string | null;
  lastErrorCode: string | null;
  missingScopes: string[];
}

/** `GET /api/v1/integrations/catalog` */
export interface IntegrationApp {
  product: IntegrationProduct;
  provider: IntegrationProvider;
  label: string;
  scope: ScopeLevel;
  usable: boolean;
  suspended: boolean;
  earlyAccess: boolean;
  tester: boolean;
  connection: IntegrationConnectionView | null;
}

export interface MemberConnection {
  id: number;
  product: IntegrationProduct;
  provider: IntegrationProvider;
  status: ConnectionStatus;
  statusSince: string | null;
  lastSyncAt: string | null;
}

/** `GET /api/v1/integrations/members` : états seulement, ni compte ni contenu. */
export interface IntegrationMembers {
  members: { userId: string; name: string | null; role: string | null; enabled: boolean; connections: MemberConnection[] }[];
  agency: MemberConnection[];
  directoryComplete: boolean;
}

/** `GET /api/v1/integrations/settings` */
export interface IntegrationSetting {
  product: IntegrationProduct;
  provider: IntegrationProvider;
  label: string;
  scope: ScopeLevel;
  allowed: boolean;
  suspended: boolean;
  earlyAccess: boolean;
  activeConnections: number;
}

/** L'écran affiche lui-même l'erreur : pas de seconde notification globale. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

const BASE = '/api/v1/integrations';

const path = (product: IntegrationProduct, provider: IntegrationProvider) =>
  `${product.toLowerCase()}/${provider.toLowerCase()}`;

@Injectable({ providedIn: 'root' })
export class IntegrationConnectionsApiService {
  private readonly http = inject(HttpClient);

  catalog(): Observable<IntegrationApp[]> {
    return this.http.get<IntegrationApp[]>(`${BASE}/catalog`, silent());
  }

  /** Adresse de l'écran de consentement de l'éditeur. */
  connect(product: IntegrationProduct, provider: IntegrationProvider): Observable<{ authorizationUrl: string }> {
    return this.http.post<{ authorizationUrl: string }>(`${BASE}/${path(product, provider)}/connect`, {}, silent());
  }

  /** `purge` : effacer aussi ce que l'application a rattaché aux dossiers. */
  disconnect(id: number, purge: boolean): Observable<void> {
    return this.http.delete<void>(`${BASE}/connections/${id}`, { ...silent(), params: { purge } });
  }

  sync(id: number): Observable<void> {
    return this.http.post<void>(`${BASE}/connections/${id}/sync`, {}, silent());
  }

  members(): Observable<IntegrationMembers> {
    return this.http.get<IntegrationMembers>(`${BASE}/members`, silent());
  }

  settings(): Observable<IntegrationSetting[]> {
    return this.http.get<IntegrationSetting[]>(`${BASE}/settings`, silent());
  }

  /**
   * Interdire une application encore reliée sans `confirm` répond 409 `CONFIRMATION_REQUIRED`
   * avec `affected`, le nombre de connexions qui seront fermées.
   */
  setAllowed(product: IntegrationProduct, provider: IntegrationProvider, allowed: boolean, confirm = false):
      Observable<{ allowed: boolean; closed: number }> {
    return this.http.put<{ allowed: boolean; closed: number }>(
      `${BASE}/settings/${path(product, provider)}`, { allowed, confirm }, silent());
  }
}
