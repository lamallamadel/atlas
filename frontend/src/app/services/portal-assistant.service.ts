import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, of, shareReplay } from 'rxjs';

/** Réponse de `GET /api/v1/portal/assistant/config`. */
export interface PortalAssistantConfig {
  enabled: boolean;
  /** ATLAS sur le portail commun, AGENCY sur le domaine propre d'une agence. */
  mode: 'ATLAS' | 'AGENCY' | null;
  /** Lot 1 : toujours faux, aucun modèle n'est appelé. */
  ai: boolean;
  agencyKey: string | null;
  agencyName: string | null;
}

export interface AssistantCriteria {
  transaction?: 'SALE' | 'RENT' | null;
  city?: string | null;
  district?: string | null;
  budgetMax?: number | null;
  rooms?: number | null;
}

export interface AssistantLine { from: 'VISITOR' | 'ASSISTANT'; text: string; }

/** Corps de `POST /api/v1/portal/assistant/handoff`. */
export interface AssistantHandoff {
  annonceId: number;
  name: string;
  phone: string | null;
  email: string | null;
  consent: boolean;
  language: string;
  criteria: AssistantCriteria | null;
  transcript: AssistantLine[];
}

const OFF: PortalAssistantConfig = { enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null };

/** Assistant du portail : interrupteur et passage de main (le reste vit dans le navigateur). */
@Injectable({ providedIn: 'root' })
export class PortalAssistantService {
  private readonly http = inject(HttpClient);
  private config$?: Observable<PortalAssistantConfig>;

  /** Une seule question par visite ; sans réponse, l'assistant reste fermé. */
  config(): Observable<PortalAssistantConfig> {
    this.config$ ??= this.http.get<PortalAssistantConfig>('/api/v1/portal/assistant/config').pipe(
      catchError(() => of(OFF)),
      shareReplay(1),
    );
    return this.config$;
  }

  handoff(body: AssistantHandoff): Observable<{ status: string; agency?: string }> {
    return this.http.post<{ status: string; agency?: string }>('/api/v1/portal/assistant/handoff', body);
  }
}
