import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export interface AgencyFeedbackView {
  status: 'ANSWERED' | 'DISMISSED';
  rating: number | null;
  comment: string | null;
  publicationConsent: boolean;
  answeredAt: string | null;
}

export interface AgencyFeedbackPrompt {
  /** Vrai quand l'agence peut être invitée à donner son avis maintenant (30 jours passés). */
  due: boolean;
  /** Texte exact de l'accord de publication, gardé avec l'avis quand la case est cochée. */
  consentText: string;
  review: AgencyFeedbackView | null;
}

export interface AgencyUsageRow {
  orgId: string;
  agencyName: string;
  agencySince: string | null;
  /** Null : l'annuaire des comptes ne répond pas. */
  members: number | null;
  dossiers: number;
  dossiersLast30Days: number;
  publishedListings: number;
  messagesLast30Days: number;
  lastDossierActivity: string | null;
}

export interface PlatformFeedback {
  orgId: string;
  agencyName: string;
  rating: number;
  comment: string | null;
  publicationConsent: boolean;
  consentText: string | null;
  consentAt: string | null;
  answeredAt: string;
}

/** Avis de l'agence (administrateur) et, pour la plateforme, usage et avis de toutes les agences. */
@Injectable({ providedIn: 'root' })
export class AgencyFeedbackApiService {
  private readonly http = inject(HttpClient);

  prompt(): Observable<AgencyFeedbackPrompt> {
    return this.http.get<AgencyFeedbackPrompt>('/api/v1/agency-feedback', {
      context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
    });
  }

  submit(rating: number, comment: string | null, publicationConsent: boolean): Observable<AgencyFeedbackView> {
    return this.http.post<AgencyFeedbackView>('/api/v1/agency-feedback', { rating, comment, publicationConsent });
  }

  dismiss(): Observable<AgencyFeedbackPrompt> {
    return this.http.post<AgencyFeedbackPrompt>('/api/v1/agency-feedback/dismiss', {});
  }

  usage(): Observable<AgencyUsageRow[]> {
    return this.http.get<AgencyUsageRow[]>('/api/v1/admin/adoption/usage');
  }

  reviews(): Observable<PlatformFeedback[]> {
    return this.http.get<PlatformFeedback[]>('/api/v1/admin/adoption/reviews');
  }
}
