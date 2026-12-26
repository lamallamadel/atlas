import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface WhatsAppReplyResponse {
  outboundMessageId: number;
  messageId: number;
  status: string;
}

export type WhatsAppTemplateName = 'client_follow_up' | 'property_suggestion' | 'visit_feedback';

/** Modèle approuvé par Meta, complété avec les données du dossier. */
export interface WhatsAppTemplateOption {
  name: WhatsAppTemplateName;
  language: 'fr' | 'ar';
  /** null si une donnée manque. */
  text: string | null;
  /** Ce qui empêche l'envoi ; vide si rien. */
  blockers: string[];
}

/** Réponse de l'agent au client sur WhatsApp (fenêtre de 24 h, accord « suivi du dossier »). */
@Injectable({ providedIn: 'root' })
export class DossierWhatsAppApiService {
  private http = inject(HttpClient);

  reply(dossierId: number, message: string): Observable<WhatsAppReplyResponse> {
    return this.http.post<WhatsAppReplyResponse>(`/api/v1/dossiers/${dossierId}/whatsapp/reply`, { message });
  }

  templates(dossierId: number, annonceId: number | null): Observable<WhatsAppTemplateOption[]> {
    const params = annonceId === null ? undefined : new HttpParams().set('annonceId', annonceId);
    return this.http.get<WhatsAppTemplateOption[]>(`/api/v1/dossiers/${dossierId}/whatsapp/templates`, { params });
  }

  /** Part aussi hors de la fenêtre de 24 h. */
  sendTemplate(dossierId: number, name: WhatsAppTemplateName, language: string, annonceId: number | null): Observable<WhatsAppReplyResponse> {
    return this.http.post<WhatsAppReplyResponse>(`/api/v1/dossiers/${dossierId}/whatsapp/templates/send`, { name, language, annonceId });
  }
}
