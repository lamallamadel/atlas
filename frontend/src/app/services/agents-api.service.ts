import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Clés de module des agents IA (SF-33) : l'entrée du menu existe dès que l'une est ouverte. */
export const AGENT_FEATURES = ['module.agent.portal', 'module.agent.follow_up', 'module.agent.valuation', 'module.agent.syndication'] as const;

export type AgentKey = 'PORTAL' | 'FOLLOW_UP' | 'VALUATION' | 'SYNDICATION';
export type AgentState = 'ON' | 'ON_NO_AI' | 'OFF' | 'WAITING' | 'BLOCKED';
export type AgentBlocker =
  | 'MODULE_OFF' | 'SUSPENDED' | 'READ_ONLY' | 'PLAN'
  | 'WHATSAPP_NOT_LINKED' | 'TEMPLATE_NOT_APPROVED'
  | 'AI_ANNEX' | 'AI_QUOTA';

/** `value` vaut `null` tant que le serveur ne compte pas encore ce chiffre. */
export interface AgentFigure { code: string; value: number | null; }

export interface AgentCard {
  key: AgentKey;
  name: string;
  state: AgentState;
  /** Décision de l'administrateur, gardée même quand l'agent IA attend ou est bloqué. */
  enabled: boolean;
  ai: boolean;
  blockers: AgentBlocker[];
  planRequired: string | null;
  figures: AgentFigure[];
  /** `null` : pas encore compté, rien n'est affiché. */
  todo: number | null;
  changedAt: string | null;
  changedByName: string | null;
}

/** `limit` vaut `null` quand l'agence utilise sa propre clé : pas de plafond. */
export interface AgentMeter { used: number; limit: number | null; }

export interface AgentConsumption {
  /** Mois compté, `AAAA-MM`. */
  period: string;
  plan: string | null;
  seats: number;
  aiRequests: AgentMeter;
  messages: AgentMeter;
  messagesCounted: boolean;
}

export interface AgentsView {
  editable: boolean;
  support: boolean;
  suspended: boolean;
  readOnly: boolean;
  aiQuotaReached: boolean;
  consumption: AgentConsumption;
  agents: AgentCard[];
  atlasIa: boolean;
}

/** Écran Agents IA de l'agence (SF-33, UC-AGT1). */
@Injectable({ providedIn: 'root' })
export class AgentsApiService {
  private readonly http = inject(HttpClient);

  view(): Observable<AgentsView> {
    return this.http.get<AgentsView>('/api/v1/agents');
  }

  /** Allume ou éteint un agent IA ; le serveur rend sa carte à jour. */
  switch(key: AgentKey, enabled: boolean): Observable<AgentCard> {
    return this.http.put<AgentCard>(`/api/v1/agents/${key.toLowerCase()}`, { enabled });
  }
}
