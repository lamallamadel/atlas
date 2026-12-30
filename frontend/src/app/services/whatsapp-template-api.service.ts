import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export type TemplateStatus = 'DRAFT' | 'PENDING' | 'APPROVED' | 'REJECTED' | 'PAUSED' | 'INACTIVE';
export type TemplateUse = 'UTILITY' | 'MARKETING';

/** Modèle dans une langue ; ses parties variables sont nommées : `{{CLIENT_FIRST_NAME}}`. */
export interface WhatsAppTemplateView {
  id: number;
  name: string;
  title: string;
  source: 'ATLAS' | 'AGENCY';
  language: 'fr' | 'ar';
  category: string;
  status: TemplateStatus;
  text: string | null;
  /** Texte retouché, pas encore envoyé : l'ancien reste en service. */
  draft: string | null;
  automatic: boolean;
  sentToMeta: boolean;
  rejectionReason: string | null;
  submittedAt: string | null;
  checkedAt: string | null;
  updatedAt: string | null;
}

export interface TemplateField { code: string; label: string; exampleFr: string; exampleAr: string }

export interface TemplateLibraryEntry {
  name: string;
  title: string;
  category: string;
  languages: string[];
  text: string;
  automatic: boolean;
}

export interface TemplatesOverview {
  connection: 'READY' | 'NOT_CONNECTED' | 'ACCOUNT_ID_MISSING';
  templates: WhatsAppTemplateView[];
  library: TemplateLibraryEntry[];
  /** Toutes les parties connues ; `offered` : celles que l'agence peut choisir. */
  fields: (TemplateField & { offered: boolean })[];
}

export interface TemplateWrite {
  title: string;
  category: string;
  language: string;
  text: string;
  translationOf?: number | null;
}

/** Modèles WhatsApp de l'agence (administrateur et managers). Les écrans disent les refus eux-mêmes. */
@Injectable({ providedIn: 'root' })
export class WhatsAppTemplateApiService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/whatsapp/templates';
  private readonly options = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

  overview(): Observable<TemplatesOverview> {
    return this.http.get<TemplatesOverview>(this.url, this.options);
  }

  create(body: TemplateWrite): Observable<WhatsAppTemplateView> {
    return this.http.post<WhatsAppTemplateView>(this.url, body, this.options);
  }

  /** Ajoute un modèle de la bibliothèque, en brouillon dans chaque langue. */
  prepare(name: string): Observable<WhatsAppTemplateView[]> {
    return this.http.post<WhatsAppTemplateView[]>(`${this.url}/prepare`, { name }, this.options);
  }

  update(id: number, body: TemplateWrite): Observable<WhatsAppTemplateView> {
    return this.http.put<WhatsAppTemplateView>(`${this.url}/${id}`, body, this.options);
  }

  submit(id: number): Observable<WhatsAppTemplateView> {
    return this.http.post<WhatsAppTemplateView>(`${this.url}/${id}/submit`, {}, this.options);
  }

  refresh(): Observable<TemplatesOverview> {
    return this.http.post<TemplatesOverview>(`${this.url}/refresh`, {}, this.options);
  }

  withdraw(id: number): Observable<WhatsAppTemplateView> {
    return this.http.post<WhatsAppTemplateView>(`${this.url}/${id}/withdraw`, {}, this.options);
  }

  restore(id: number): Observable<WhatsAppTemplateView> {
    return this.http.post<WhatsAppTemplateView>(`${this.url}/${id}/restore`, {}, this.options);
  }

  remove(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`, this.options);
  }
}
