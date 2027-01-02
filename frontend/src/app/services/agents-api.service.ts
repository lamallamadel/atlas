import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import type { AssistantCriteria, AssistantStep } from './portal-assistant.service';

/** Clés de module des agents IA (SF-33) : l'entrée du menu existe dès que l'une est ouverte. */
export const AGENT_FEATURES = ['module.agent.portal', 'module.agent.follow_up', 'module.agent.valuation', 'module.agent.syndication'] as const;

export type AgentKey = 'PORTAL' | 'FOLLOW_UP' | 'VALUATION' | 'SYNDICATION';
export type AgentState = 'ON' | 'ON_NO_AI' | 'OFF' | 'WAITING' | 'BLOCKED';
export type AgentBlocker =
  | 'MODULE_OFF' | 'SUSPENDED' | 'READ_ONLY' | 'PLAN'
  | 'WHATSAPP_NOT_LINKED' | 'TEMPLATE_NOT_APPROVED'
  | 'AI_ANNEX' | 'AI_QUOTA' | 'AI_TRIAL' | 'AI_TEST';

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
  /** L'agent IA peut être essayé depuis l'écran (UC-AGT2). */
  preview: boolean;
  /** Réglages propres à l'agent IA, valeurs par défaut comprises ; vide s'il n'en a pas encore. */
  settings: AgentOwnSettings;
}

/**
 * Assistant du portail : `dailyCap`, conversations par jour au plus sur le domaine de l'agence ;
 * `arabic`, l'arabe y est proposé en plus du français (SF-33, EX-AGT-047).
 */
export interface AgentOwnSettings { delays?: number[]; channels?: string[]; managerApproval?: boolean; dailyCap?: number; arabic?: boolean; }

/** Bornes du plafond du jour de l'assistant du portail (SF-33, EX-AGT-040). */
export const DAILY_CAP_MIN = 10;
export const DAILY_CAP_MAX = 2000;

export type AgentChange = 'SWITCHED_ON' | 'SWITCHED_OFF' | 'AI_ON' | 'AI_OFF' | 'DAILY_CAP' | 'ARABIC_ON' | 'ARABIC_OFF';

/**
 * Une ligne de l'historique d'un agent IA ; `by` vaut `null` quand le nom n'a pas été gardé,
 * `value` porte la nouvelle valeur d'un réglage (`DAILY_CAP`).
 */
export interface AgentHistoryEntry { at: string | null; change: AgentChange; by: string | null; value?: string | null; }

/** Corps de `POST /api/v1/agents/{key}/preview` ; sans `annonceId`, l'essai ne fait que commencer. */
export interface AgentPreviewRequest {
  mode: 'ATLAS' | 'AGENCY';
  language: 'fr' | 'ar';
  annonceId?: number;
  criteria?: AssistantCriteria | null;
  steps?: AssistantStep[];
}

export interface AgentPreview {
  agent: AgentKey;
  mode: 'ATLAS' | 'AGENCY';
  language: 'fr' | 'ar';
  agencyKey: string;
  agencyName: string;
  ai: boolean;
  /** Le passage de main essayé : ce que le serveur écrirait dans le dossier. */
  handoff: { publisher: string | null; text: string } | null;
}

/** Partie de l'adresse qui nomme un agent IA : `/pro/agents-ia/follow_up`, `/api/v1/agents/follow_up`. */
export function agentPath(key: AgentKey): string {
  return key.toLowerCase();
}

export function agentOfPath(path: string | null): AgentKey | null {
  const key = (path ?? '').toUpperCase();
  return (['PORTAL', 'FOLLOW_UP', 'VALUATION', 'SYNDICATION'] as const).find((k) => k === key) ?? null;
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

/** Un cas du jeu d'essai : une question classée, ou un texte rédigé (`expected` = `TEXTE`) à relire. */
export interface AgentTrialResult {
  question: string;
  expected: string;
  passed: boolean;
  answer: string | null;
  reason: string | null;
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
    return this.http.put<AgentCard>(`/api/v1/agents/${agentPath(key)}`, { enabled });
  }

  /** Règle un agent IA ; seuls les réglages nommés changent. */
  testRun(key: AgentKey) {
    return this.http.post<AgentTrialResult[]>('/api/v1/agents/' + agentPath(key) + '/test-runs', null);
  }

  useAi(key: AgentKey, ai: boolean) {
    return this.http.put<AgentCard>('/api/v1/agents/' + agentPath(key), { ai });
  }

  configure(key: AgentKey, settings: AgentOwnSettings): Observable<AgentCard> {
    return this.http.put<AgentCard>(`/api/v1/agents/${agentPath(key)}`, { settings });
  }

  /** Allumages, extinctions et réglages, du plus récent au plus ancien. */
  history(key: AgentKey): Observable<AgentHistoryEntry[]> {
    return this.http.get<AgentHistoryEntry[]>(`/api/v1/agents/${agentPath(key)}/history`);
  }

  /** Essai : le serveur ne crée ni dossier, ni message, ni consentement (EX-AGT-020). */
  preview(key: AgentKey, body: AgentPreviewRequest): Observable<AgentPreview> {
    return this.http.post<AgentPreview>(`/api/v1/agents/${agentPath(key)}/preview`, body);
  }
}
