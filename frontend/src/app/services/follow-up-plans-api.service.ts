import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export type FollowUpPlanStatus = 'PROPOSED' | 'ACTIVE' | 'PAUSED' | 'STOPPED' | 'DONE' | 'DISMISSED';
export type FollowUpChannel = 'WHATSAPP' | 'EMAIL' | 'SMS';

export interface FollowUpStep {
  position: number;
  /** J+n : jours après la validation du plan. */
  delayDays: number;
  /** Jour prévu ; pour un plan proposé, celui où l'étape partirait s'il était validé aujourd'hui. */
  dueOn: string | null;
  channel: FollowUpChannel;
  /** `OTHER_LISTINGS` : l'étape propose d'autres biens et demande l'accord de prospection. */
  category: 'FOLLOW_UP' | 'OTHER_LISTINGS';
  templateName: string;
  text: string;
  queued?: boolean;
  postponements?: number;
  status: 'PLANNED' | 'SENT' | 'POSTPONED' | 'SKIPPED' | 'FAILED';
}

/** Plan de suivi d'un client qui ne répond plus (SF-33, UC-AGT4). Rien ne part avant sa validation. */
export interface FollowUpPlan {
  id: number;
  dossierId: number;
  clientName: string;
  /** Membre qui suit le dossier ; `null` quand personne ne s'en occupe. */
  agentName: string | null;
  canManage?: boolean;
  canValidate?: boolean;
  canEdit?: boolean;
  status: FollowUpPlanStatus;
  language: 'fr' | 'ar';
  silentSince: string;
  createdAt: string;
  /** `MEMBER` : écarté par un membre ; `CASE_CLOSED` : le dossier a été clos. */
  stopReason: string | null;
  stoppedByName: string | null;
  stoppedAt: string | null;
  steps: FollowUpStep[];
}

/** `enabled` : l'agent IA « Suivi des leads » travaille pour l'agence. */
export interface FollowUpInbox { enabled: boolean; plans: FollowUpPlan[]; }
export interface FollowUpOverview { enabled: boolean; plan: FollowUpPlan | null; }

const silent = () => new HttpContext().set(SILENT_HTTP_ERRORS, true);

/**
 * Plans de suivi. Les lectures se taisent sur un refus : module fermé pour l'agence ou rôle sans
 * accès aux dossiers, l'écran n'affiche alors simplement pas le bloc.
 */
@Injectable({ providedIn: 'root' })
export class FollowUpPlansApiService {
  private readonly http = inject(HttpClient);

  /** Plans proposés qui attendent une décision ; `mine` : seulement les dossiers que je suis. */
  toValidate(mine: boolean): Observable<FollowUpInbox> {
    return this.http.get<FollowUpInbox>('/api/v1/follow-up-plans', { params: { status: 'PROPOSED', mine }, context: silent() });
  }

  /** Dernier plan du dossier, ouvert ou non. */
  of(dossierId: number): Observable<FollowUpOverview> {
    return this.http.get<FollowUpOverview>(`/api/v1/dossiers/${dossierId}/follow-up-plan`, { context: silent() });
  }

  decide(id: number, action: 'validate' | 'stop' | 'edit', position = 0, text = '') {
    const url = '/api/v1/follow-up-plans/' + id;
    return action === 'edit' ? this.http.put<FollowUpPlan>(url + '/steps/' + position, { text })
      : this.http.post<FollowUpPlan | null>(url + '/' + action, null);
  }

  dismiss(id: number): Observable<void> {
    return this.http.post<void>(`/api/v1/follow-up-plans/${id}/dismiss`, null, { context: silent() });
  }
}
