import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { OAuthGrantView } from './oauth-apps-api.service';

export type McpAssistant = 'CLAUDE' | 'CLAUDE_CODE' | 'CHATGPT';

/** Un assistant connecté à l'agence ; son identifiant n'est pas un secret. */
export interface McpConnection {
  id: number;
  assistant: McpAssistant;
  name: string;
  clientId: string;
  members: number;
  createdAt: string | null;
}

export interface McpOverview {
  serverUrl: string;
  connections: McpConnection[];
}

export interface McpConnectRequest {
  assistant: McpAssistant;
  redirectUri: string | null;
  transferAccepted: boolean;
}

export interface McpPlatformAccess {
  serverUrl: string;
  clientId: string;
}

/** Les écrans affichent eux-mêmes les erreurs de ces appels. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Assistants externes (Claude, ChatGPT) reliés à Atlas par MCP (SF-29). */
@Injectable({ providedIn: 'root' })
export class McpConnectionsService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/integrations/mcp';

  overview(): Observable<McpOverview> {
    return this.http.get<McpOverview>(this.base, silent());
  }

  connect(request: McpConnectRequest): Observable<McpConnection> {
    return this.http.post<McpConnection>(this.base, request, silent());
  }

  disconnect(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`, silent());
  }

  myGrants(): Observable<OAuthGrantView[]> {
    return this.http.get<OAuthGrantView[]>(`${this.base}/grants/mine`, silent());
  }

  revokeMine(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/grants/mine/${id}`, silent());
  }

  agencyGrants(): Observable<OAuthGrantView[]> {
    return this.http.get<OAuthGrantView[]>(`${this.base}/grants`, silent());
  }

  revoke(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/grants/${id}`, silent());
  }

  platformAccess(): Observable<McpPlatformAccess> {
    return this.http.get<McpPlatformAccess>('/api/v1/admin/mcp', silent());
  }
}
