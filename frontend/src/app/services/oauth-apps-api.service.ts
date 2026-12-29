import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Une portée d'application (SF-28) : sa valeur technique et son libellé français. */
export interface OAuthScopeView {
  value: string;
  label: string;
}

/** Une application privée de l'agence ; son secret n'est jamais renvoyé ici. */
export interface OAuthAppView {
  id: number;
  clientId: string;
  name: string;
  description: string | null;
  redirectUris: string[];
  scopes: OAuthScopeView[];
  activeGrants: number;
  createdAt: string | null;
  createdBy: string | null;
  secretRotatedAt: string | null;
  /** Fin de validité de l'ancien secret après un renouvellement ; vide : aucun ancien secret. */
  previousSecretUntil: string | null;
  /** L'administrateur la permet aux membres (EX-OAU-009). */
  membersAllowed: boolean;
}

/** Ce que les membres peuvent autoriser : seulement les applications permises, ou aucune. */
export type OAuthMemberPolicy = 'ALLOWED_ONLY' | 'NONE';

/** Réponse de création ou de nouveau secret : le secret n'est montré qu'une fois. */
export interface OAuthAppWithSecret {
  app: OAuthAppView;
  clientSecret: string;
}

export interface OAuthAppRequest {
  name: string;
  description: string | null;
  redirectUris: string[];
  scopes: string[];
  /** Vide à la modification : inchangé. */
  membersAllowed?: boolean;
  /** À la création : portées de l'accès pour l'agence ; liste vide = pas d'accès pour l'agence. */
  agencyScopes?: string[];
}

/** Une autorisation donnée à une application ; `subject` vide = l'agence (serveur à serveur). */
export interface OAuthGrantView {
  id: number;
  appId: number;
  appName: string;
  subject: string | null;
  scopes: OAuthScopeView[];
  grantedAt: string | null;
  lastUsedAt: string | null;
  /** Appels faits avec cette autorisation sur les 30 derniers jours. */
  requestsLast30Days: number;
  /** L'application n'est plus permise aux membres : ses appels sont refusés pour l'instant. */
  paused: boolean;
}

/** Les écrans affichent eux-mêmes les erreurs de ces appels. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/**
 * Applications tierces (SF-28) : applications privées de l'agence (administrateur) et
 * autorisations données par les membres. Nommé `oauth-apps-…` et non `api-…` : le proxy de
 * développement envoie au backend tout chemin qui commence par /api.
 */
@Injectable({ providedIn: 'root' })
export class OAuthAppsApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/developer';

  scopes(): Observable<OAuthScopeView[]> {
    return this.http.get<OAuthScopeView[]>(`${this.base}/oauth-apps/scopes`, silent());
  }

  list(): Observable<OAuthAppView[]> {
    return this.http.get<OAuthAppView[]>(`${this.base}/oauth-apps`, silent());
  }

  create(request: OAuthAppRequest): Observable<OAuthAppWithSecret> {
    return this.http.post<OAuthAppWithSecret>(`${this.base}/oauth-apps`, request, silent());
  }

  update(id: number, request: OAuthAppRequest): Observable<OAuthAppView> {
    return this.http.patch<OAuthAppView>(`${this.base}/oauth-apps/${id}`, request, silent());
  }

  /** Nouveau secret ; l'ancien vaut encore 24 h sauf `keepPrevious` faux. */
  rotateSecret(id: number, keepPrevious = true): Observable<OAuthAppWithSecret> {
    const query = keepPrevious ? '' : '?keepPrevious=false';
    return this.http.post<OAuthAppWithSecret>(`${this.base}/oauth-apps/${id}/secret${query}`, {}, silent());
  }

  endPreviousSecret(id: number): Observable<OAuthAppView> {
    return this.http.delete<OAuthAppView>(`${this.base}/oauth-apps/${id}/secret/previous`, silent());
  }

  policy(): Observable<{ memberPolicy: OAuthMemberPolicy }> {
    return this.http.get<{ memberPolicy: OAuthMemberPolicy }>(`${this.base}/oauth-policy`, silent());
  }

  setPolicy(memberPolicy: OAuthMemberPolicy): Observable<{ memberPolicy: OAuthMemberPolicy }> {
    return this.http.put<{ memberPolicy: OAuthMemberPolicy }>(`${this.base}/oauth-policy`, { memberPolicy }, silent());
  }

  allowForMembers(appId: number, allowed: boolean): Observable<OAuthAppView> {
    return this.http.put<OAuthAppView>(`${this.base}/oauth-policy/apps/${appId}`, { allowed }, silent());
  }

  remove(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/oauth-apps/${id}`, silent());
  }

  agencyGrants(): Observable<OAuthGrantView[]> {
    return this.http.get<OAuthGrantView[]>(`${this.base}/oauth-grants`, silent());
  }

  revokeGrant(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/oauth-grants/${id}`, silent());
  }

  /** Ouvre l'accès pour l'agence, ou change ses portées ; sans portées : toutes celles de l'application. */
  allowAgency(appId: number, scopes?: string[]): Observable<OAuthGrantView> {
    return this.http.post<OAuthGrantView>(`${this.base}/oauth-apps/${appId}/agency-access`, scopes ? { scopes } : {}, silent());
  }

  myGrants(): Observable<OAuthGrantView[]> {
    return this.http.get<OAuthGrantView[]>('/api/v1/oauth-grants/mine', silent());
  }

  revokeMine(id: number): Observable<void> {
    return this.http.delete<void>(`/api/v1/oauth-grants/mine/${id}`, silent());
  }
}

/** Erreur d'un appel quand le module API publique est coupé pour l'agence. */
export function isFeatureDisabled(err: unknown): boolean {
  const e = err as { status?: number; error?: { detail?: string; code?: string } };
  return e?.status === 403 && JSON.stringify(e.error ?? '').includes('FEATURE_DISABLED');
}
