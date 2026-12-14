import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { AccessState } from './billing-api.service';

export type TrialStepKey = 'leads' | 'whatsapp' | 'team' | 'listings';

export interface TrialChecklist {
  subscriptionState: AccessState | null;
  /** Fin de l'essai, seulement pendant l'essai. */
  trialEndsAt: string | null;
  steps: { key: TrialStepKey; done: boolean }[];
  doneCount: number;
  totalCount: number;
}

/** Liste de démarrage de l'essai, lue dans les données de l'agence (rien à cocher à la main). */
@Injectable({ providedIn: 'root' })
export class TrialChecklistApiService {
  private readonly http = inject(HttpClient);

  get(): Observable<TrialChecklist> {
    return this.http.get<TrialChecklist>('/api/v1/onboarding/checklist', {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }
}
