import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { Observable } from 'rxjs';

export type ClosingParty = 'BUYER' | 'SELLER' | 'AGENCY';
export type ClosingStatus = 'PENDING' | 'MET' | 'WAIVED' | 'FAILED';
export type ReminderIssue = 'NO_CONTACT' | 'NO_CONSENT' | 'SEND_FAILED';

/** Une condition suspensive ou une étape jusqu'à l'acte. */
export interface ClosingCondition {
  id: number;
  code: string;
  label: string;
  party: ClosingParty;
  dueDate: string | null;
  daysLeft: number | null;
  overdue: boolean;
  status: ClosingStatus;
  remindClient: boolean;
  lastReminderAt: string | null;
  reminderCount: number;
  reminderIssue: ReminderIssue | null;
  note: string | null;
  taskId: number | null;
}

export interface Closing {
  dossierId: number;
  compromiseSigned: boolean;
  pending: number;
  overdue: number;
  conditions: ClosingCondition[];
}

export interface DraftSection {
  heading: string;
  paragraphs: string[];
}

/** Projet de compromis : brouillon à faire relire par le notaire ou l'adoul. */
export interface CompromisDraft {
  title: string;
  notice: string;
  sections: DraftSection[];
  missing: string[];
  warnings: string[];
}

export interface UpdateConditionBody {
  status?: ClosingStatus;
  dueDate?: string;
  remindClient?: boolean;
  note?: string;
  label?: string;
}

export const CLOSING_FEATURE = 'module.closing';
export const DRAFT_PLACEHOLDER = '[à compléter]';

export const PARTY_LABELS: Record<ClosingParty, string> = {
  BUYER: 'Acquéreur',
  SELLER: 'Vendeur',
  AGENCY: 'Agence',
};

export const STATUS_LABELS: Record<ClosingStatus, string> = {
  PENDING: 'En attente',
  MET: 'Levée',
  WAIVED: 'Renoncée',
  FAILED: 'Non levée',
};

export const REMINDER_ISSUES: Record<ReminderIssue, string> = {
  NO_CONSENT: 'Rappel non envoyé : le client n’a pas donné son accord au suivi du dossier (onglet Personnes et accords).',
  NO_CONTACT: 'Rappel non envoyé : ni téléphone ni e-mail pour cette partie (onglet Personnes et accords).',
  SEND_FAILED: 'Rappel non envoyé : erreur d’envoi, il sera retenté au prochain rappel.',
};

@Injectable({ providedIn: 'root' })
export class ClosingApiService {
  private readonly http = inject(HttpClient);

  get(dossierId: number): Observable<Closing> {
    return this.http.get<Closing>(`/api/v1/dossiers/${dossierId}/closing`);
  }

  init(dossierId: number, compromiseDate: string, includeLoan: boolean): Observable<Closing> {
    return this.http.post<Closing>(`/api/v1/dossiers/${dossierId}/closing/init`, { compromiseDate, includeLoan });
  }

  add(dossierId: number, body: { label: string; party: ClosingParty; dueDate: string | null; remindClient: boolean }): Observable<Closing> {
    return this.http.post<Closing>(`/api/v1/dossiers/${dossierId}/closing/conditions`, body);
  }

  update(conditionId: number, body: UpdateConditionBody): Observable<Closing> {
    return this.http.patch<Closing>(`/api/v1/closing/conditions/${conditionId}`, body);
  }

  remove(conditionId: number): Observable<Closing> {
    return this.http.delete<Closing>(`/api/v1/closing/conditions/${conditionId}`);
  }

  draft(dossierId: number, depositPercent: number): Observable<CompromisDraft> {
    return this.http.get<CompromisDraft>(`/api/v1/dossiers/${dossierId}/closing/draft`, {
      params: new HttpParams().set('depositPercent', depositPercent),
    });
  }

  /** Conditions particulières enregistrées, et si la rédaction par l'IA est disponible. */
  clauses(dossierId: number): Observable<CompromisClauses> {
    return this.http.get<CompromisClauses>(`/api/v1/dossiers/${dossierId}/closing/clauses`);
  }

  /** L'IA met en forme les points convenus ; rien n'est enregistré. Erreur affichée par l'écran. */
  suggestClauses(dossierId: number, points: string): Observable<ClauseSuggestions> {
    return this.http.post<ClauseSuggestions>(`/api/v1/dossiers/${dossierId}/closing/clauses/suggestions`, { points }, {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  saveClauses(dossierId: number, clauses: CompromisClause[]): Observable<CompromisClauses> {
    return this.http.put<CompromisClauses>(`/api/v1/dossiers/${dossierId}/closing/clauses`, { clauses });
  }

  saveDraft(dossierId: number, depositPercent: number): Observable<{ id: number; fileName: string }> {
    return this.http.post<{ id: number; fileName: string }>(`/api/v1/dossiers/${dossierId}/closing/draft/document`, null, {
      params: new HttpParams().set('depositPercent', depositPercent),
    });
  }
}

export interface CompromisClause {
  text: string;
  /** Proposée par l'IA puis relue par l'agent. */
  aiDrafted: boolean;
}

export interface CompromisClauses {
  clauses: CompromisClause[];
  aiAvailable: boolean;
}

export interface ClauseSuggestion {
  text: string;
  /** Nombres de la proposition absents des points convenus. */
  unsupportedNumbers: string[];
}

export interface ClauseSuggestions {
  suggestions: ClauseSuggestion[];
  engine: string;
}

/** « dans 5 j », « aujourd’hui », « en retard de 2 j ». */
export function dueLabel(c: ClosingCondition): string {
  if (c.daysLeft === null) return 'sans échéance';
  if (c.status !== 'PENDING') return '';
  if (c.daysLeft === 0) return 'aujourd’hui';
  return c.daysLeft > 0 ? `dans ${c.daysLeft}\u00a0j` : `en retard de ${-c.daysLeft}\u00a0j`;
}

/** Découpe un paragraphe autour des champs à compléter, pour les surligner sans HTML. */
export function draftParts(paragraph: string): { text: string; missing: boolean }[] {
  const out: { text: string; missing: boolean }[] = [];
  paragraph.split(DRAFT_PLACEHOLDER).forEach((text, i, all) => {
    if (text) out.push({ text, missing: false });
    if (i < all.length - 1) out.push({ text: DRAFT_PLACEHOLDER, missing: true });
  });
  return out;
}
