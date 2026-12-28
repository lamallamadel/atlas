import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { AssistantAction } from './assistant-api.service';
import type { CriteriaSuggestion } from './dossier-matching-api.service';

export interface FollowUpDraft {
  message?: string;
  matchId?: number;
}

/** Ce qu'Atlas a préparé seul pour un dossier ; rien n'est fait sans l'agent. */
export interface AiProposal {
  id: number;
  kind: 'CRITERIA' | 'FOLLOW_UP';
  status: 'PROPOSED' | 'ACCEPTED' | 'DISMISSED';
  reason: string;
  content: CriteriaSuggestion | FollowUpDraft;
  annonceId: number | null;
  createdAt: string;
  decidedBy: string | null;
  decidedAt: string | null;
}

export interface AiOverview {
  enabled: boolean;
  proposals: AiProposal[];
  actions: AssistantAction[];
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class AiProposalsApiService {
  private readonly http = inject(HttpClient);

  list(dossierId: number): Observable<AiOverview> {
    return this.http.get<AiOverview>(this.base(dossierId), silent());
  }

  decide(dossierId: number, id: number, accept: boolean): Observable<AiProposal> {
    return this.http.post<AiProposal>(`${this.base(dossierId)}/${id}/${accept ? 'accept' : 'dismiss'}`, null, silent());
  }

  private base(dossierId: number): string {
    return `/api/v1/dossiers/${dossierId}/ai-proposals`;
  }
}
