import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export type NextActionRule = 'LEAD_UNANSWERED' | 'STAGE_STALLED' | 'PRICE_ABOVE_REFERENCE';
export type NextActionMode = 'OFF' | 'SHADOW' | 'ON';
export type NextActionFeedback = 'DONE' | 'NOT_RELEVANT';

/** Une suggestion d'action sur un dossier, avec les chiffres de l'agence qui la justifient. */
export interface NextAction {
  id: number;
  rule: NextActionRule;
  title: string;
  message: string;
  detectedAt: string;
}

export interface NextActionRuleReport {
  rule: NextActionRule;
  label: string;
  raised: number;
  open: number;
  cleared: number;
  closedWhileOpen: number;
  shown: number;
  done: number;
  notRelevant: number;
  wonAfterClearedRate: number | null;
  clearedClosed: number;
  wonWhileOpenRate: number | null;
  openClosed: number;
}

export interface NextActionReport {
  mode: NextActionMode;
  months: number;
  minSample: number;
  rules: NextActionRuleReport[];
}

export const NEXT_ACTIONS_FEATURE = 'module.next_actions';

export const NEXT_ACTION_MODES: { value: NextActionMode; label: string; hint: string }[] = [
  { value: 'SHADOW', label: 'Observation', hint: 'Les suggestions sont calculées et mesurées, sans être montrées aux agents.' },
  { value: 'ON', label: 'Affichées', hint: 'Les suggestions apparaissent sur la fiche des dossiers concernés.' },
  { value: 'OFF', label: 'Arrêtées', hint: 'Aucune suggestion n’est calculée.' },
];

@Injectable({ providedIn: 'root' })
export class NextActionsApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/next-actions';

  forDossier(dossierId: number): Observable<NextAction[]> {
    return this.http.get<NextAction[]>(this.base, { params: new HttpParams().set('dossierId', dossierId) });
  }

  feedback(id: number, value: NextActionFeedback): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/feedback`, { value });
  }

  report(months = 12): Observable<NextActionReport> {
    return this.http.get<NextActionReport>(`${this.base}/report`, { params: new HttpParams().set('months', months) });
  }

  setMode(mode: NextActionMode): Observable<NextActionReport> {
    return this.http.put<NextActionReport>(`${this.base}/mode`, { mode });
  }
}
