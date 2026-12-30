import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export interface WhatsAppReplyResponse {
  outboundMessageId: number;
  messageId: number;
  status: string;
}

/** Modèle de l'agence, complété avec les données du dossier. */
export interface WhatsAppTemplateOption {
  /** null : modèle d'Atlas que l'agence n'a pas encore préparé. */
  id: number | null;
  name: string;
  title: string;
  language: 'fr' | 'ar';
  category: string;
  status: string;
  /** null si une donnée manque. */
  text: string | null;
  /** Ce qui empêche l'envoi ; vide si rien. */
  blockers: string[];
}

/** Ce que l'agent peut écrire maintenant. */
export interface WhatsAppWindow {
  state: 'OPEN' | 'TEMPLATE_ONLY' | 'NOT_LINKED' | 'NO_PHONE';
  /** Fin de la réponse libre. */
  until: string | null;
}

/** Conversation WhatsApp d'un dossier. Les écrans disent les refus eux-mêmes. */
@Injectable({ providedIn: 'root' })
export class DossierWhatsAppApiService {
  private readonly http = inject(HttpClient);
  private readonly context = new HttpContext().set(SILENT_HTTP_ERRORS, true);

  window(dossierId: number): Observable<WhatsAppWindow> {
    return this.http.get<WhatsAppWindow>(`/api/v1/dossiers/${dossierId}/whatsapp/window`, { context: this.context });
  }

  reply(dossierId: number, message: string): Observable<WhatsAppReplyResponse> {
    return this.http.post<WhatsAppReplyResponse>(`/api/v1/dossiers/${dossierId}/whatsapp/reply`, { message }, { context: this.context });
  }

  templates(dossierId: number, annonceId: number | null): Observable<WhatsAppTemplateOption[]> {
    const params = annonceId === null ? undefined : new HttpParams().set('annonceId', annonceId);
    return this.http.get<WhatsAppTemplateOption[]>(`/api/v1/dossiers/${dossierId}/whatsapp/templates`, { params, context: this.context });
  }

  /** Part aussi hors de la fenêtre de 24 h. */
  sendTemplate(dossierId: number, name: string, language: string, annonceId: number | null): Observable<WhatsAppReplyResponse> {
    return this.http.post<WhatsAppReplyResponse>(`/api/v1/dossiers/${dossierId}/whatsapp/templates/send`, { name, language, annonceId },
      { context: this.context });
  }
}
