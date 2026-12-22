import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Page ouverte, envoyée comme contexte à l'assistant. */
export interface AssistantPage {
  type: 'dossier' | 'annonce';
  id: number;
}

export interface AssistantMessage {
  id: number;
  role: 'USER' | 'ASSISTANT';
  content: string;
  /** Ce que l'assistant a consulté pour répondre (« vos dossiers », « l’agenda »…). */
  consulted: string[];
  createdAt: string;
}

export interface AssistantConversation {
  id: number;
  title: string;
  updatedAt: string;
}

export interface AssistantReply {
  conversation: AssistantConversation;
  question: AssistantMessage;
  answer: AssistantMessage;
}

/** Les erreurs sont dites dans le panneau : pas de second message par l'intercepteur. */
const SILENT = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

@Injectable({ providedIn: 'root' })
export class AssistantApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/assistant';

  ask(text: string, conversationId: number | null, page: AssistantPage | null): Observable<AssistantReply> {
    return this.http.post<AssistantReply>(`${this.base}/messages`, { text, conversationId, page }, SILENT);
  }

  list(q = ''): Observable<AssistantConversation[]> {
    const params = q.trim() ? { q: q.trim() } : undefined;
    return this.http.get<AssistantConversation[]>(`${this.base}/conversations`, { params, ...SILENT });
  }

  get(id: number): Observable<{ id: number; title: string; messages: AssistantMessage[] }> {
    return this.http.get<{ id: number; title: string; messages: AssistantMessage[] }>(`${this.base}/conversations/${id}`, SILENT);
  }

  rename(id: number, title: string): Observable<AssistantConversation> {
    return this.http.patch<AssistantConversation>(`${this.base}/conversations/${id}`, { title }, SILENT);
  }

  remove(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/conversations/${id}`, SILENT);
  }
}
