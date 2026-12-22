import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, forkJoin, of } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Page ouverte, envoyée comme contexte à l'assistant. */
export interface AssistantPage {
  type: 'dossier' | 'annonce';
  id: number;
}

/** Carte d'action proposée par l'assistant : rien n'est fait avant « Confirmer ». */
export interface AssistantAction {
  id: number;
  kind: 'WHATSAPP' | 'TACHE' | 'RENDEZ_VOUS' | 'STATUT';
  summary: string;
  /** Texte modifiable avant confirmation (message, titre de tâche), ou objet du rendez-vous. */
  text: string | null;
  status: 'PROPOSEE' | 'FAITE' | 'ANNULEE';
  /** Résultat, ou raison du dernier refus quand la carte reste proposée. */
  outcome: string | null;
  link: string | null;
  editable: boolean;
}

export interface AssistantMessage {
  id: number;
  role: 'USER' | 'ASSISTANT';
  content: string;
  /** Ce que l'assistant a consulté pour répondre (« vos dossiers », « l’agenda »…). */
  consulted: string[];
  createdAt: string;
  actions?: AssistantAction[];
  /** Pièces jointes de la question : nom, type et taille seulement (le fichier n'est pas gardé). */
  attachments?: AssistantAttachmentInfo[];
}

export interface AssistantAttachmentInfo {
  name: string;
  kind: 'PDF' | 'PHOTO';
  size: number;
}

/** Compétence d'Atlas IA, activée ou non pour l'agence par l'administrateur. */
export interface AssistantSkill {
  code: string;
  label: string;
  description: string;
  prompt: string;
  icon: string;
  enabled: boolean;
  managersOnly: boolean;
}

/** Carte de « À traiter aujourd'hui », tirée des données de l'utilisateur. */
export interface AssistantTodayCard {
  kind: string;
  icon: string;
  count: number;
  title: string;
  detail: string;
  action: string;
  prompt: string;
}

/** Messages du mois de l'agence ; limit null = sans limite. */
export interface AssistantUsage {
  used: number;
  limit: number | null;
}

/** Tâche programmée de la personne connectée. */
export interface AssistantSchedule {
  kind: 'BRIEF' | 'VISITES' | 'RELANCES' | 'SEMAINE';
  label: string;
  description: string;
  when: string;
  enabled: boolean;
  email: boolean;
  /** Aussi par WhatsApp (numéro relié). */
  whatsapp: boolean;
  /** Faux quand l'administrateur a coupé la compétence dont elle dépend. */
  available: boolean;
  lastRunAt: string | null;
  lastConversationId: number | null;
}

export interface AssistantRunResult {
  conversationId: number | null;
  title: string | null;
  message: string;
}

/** Dossier ou annonce cité avec @. */
export interface AssistantMention extends AssistantPage {
  label: string;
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

/** WhatsApp de la personne pour Atlas IA (étape 5c). */
export interface AssistantWhatsAppStatus {
  /** L'agence a branché son numéro WhatsApp. */
  agencyReady: boolean;
  agencyNumber: string | null;
  linked: boolean;
  /** Numéro relié, masqué. */
  phone: string | null;
  codePending: boolean;
  /** Statut du modèle « atlas_ia_page » dans l'agence (DRAFT, PENDING, APPROVED…), ou null. */
  templateStatus: string | null;
  canPrepareTemplate: boolean;
}

export interface AssistantWhatsAppCode {
  code: string;
  expiresAt: string;
  agencyNumber: string | null;
  /** Lien wa.me qui ouvre WhatsApp avec le message prêt, ou null. */
  link: string | null;
}

/** D'où viennent les suggestions au Tab : choisi par l'administrateur de l'agence. */
export type AssistantSuggestionMode = 'SANS_IA' | 'CLAUDE' | 'COUPEE';

export interface AssistantAgencySettings {
  suggestions: AssistantSuggestionMode;
  editable: boolean;
}

export interface AssistantSuggestion {
  completion: string | null;
  source: 'SANS_IA' | 'CLAUDE' | null;
}

/** Les erreurs sont dites dans le panneau : pas de second message par l'intercepteur. */
const SILENT = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

@Injectable({ providedIn: 'root' })
export class AssistantApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/assistant';

  ask(
    text: string,
    conversationId: number | null,
    page: AssistantPage | null,
    mentions: AssistantPage[] = [],
    attachments: { name: string; data: string }[] = [],
  ): Observable<AssistantReply> {
    const body = {
      text,
      conversationId,
      page,
      mentions: mentions.map(({ type, id }) => ({ type, id })),
      attachments: attachments.map(({ name, data }) => ({ name, data })),
    };
    return this.http.post<AssistantReply>(`${this.base}/messages`, body, SILENT);
  }

  /** Suite proposée pour la question en cours (Tab pour l'accepter) ; rien en cas d'erreur. */
  suggest(text: string, page: AssistantPage | null): Observable<string | null> {
    const params: Record<string, string> = { text };
    if (page) {
      params['pageType'] = page.type;
      params['pageId'] = String(page.id);
    }
    return this.http.get<AssistantSuggestion>(`${this.base}/suggest`, { params, ...SILENT }).pipe(
      map((r) => r?.completion || null),
      catchError(() => of(null)),
    );
  }

  settings(): Observable<AssistantAgencySettings> {
    return this.http.get<AssistantAgencySettings>(`${this.base}/settings`, SILENT);
  }

  setSuggestions(mode: AssistantSuggestionMode): Observable<AssistantAgencySettings> {
    return this.http.put<AssistantAgencySettings>(`${this.base}/settings`, { suggestions: mode }, SILENT);
  }

  skills(): Observable<AssistantSkill[]> {
    return this.http.get<AssistantSkill[]>(`${this.base}/skills`, SILENT);
  }

  setSkill(code: string, enabled: boolean): Observable<AssistantSkill> {
    return this.http.put<AssistantSkill>(`${this.base}/skills/${code}`, { enabled }, SILENT);
  }

  schedules(): Observable<AssistantSchedule[]> {
    return this.http.get<AssistantSchedule[]>(`${this.base}/schedules`, SILENT);
  }

  setSchedule(kind: string, enabled: boolean, email: boolean, whatsapp?: boolean): Observable<AssistantSchedule> {
    const body = whatsapp === undefined ? { enabled, email } : { enabled, email, whatsapp };
    return this.http.put<AssistantSchedule>(`${this.base}/schedules/${kind}`, body, SILENT);
  }

  whatsapp(): Observable<AssistantWhatsAppStatus> {
    return this.http.get<AssistantWhatsAppStatus>(`${this.base}/whatsapp`, SILENT);
  }

  linkWhatsapp(): Observable<AssistantWhatsAppCode> {
    return this.http.post<AssistantWhatsAppCode>(`${this.base}/whatsapp/link`, {}, SILENT);
  }

  unlinkWhatsapp(): Observable<void> {
    return this.http.delete<void>(`${this.base}/whatsapp`, SILENT);
  }

  prepareWhatsappTemplate(): Observable<AssistantWhatsAppStatus> {
    return this.http.post<AssistantWhatsAppStatus>(`${this.base}/whatsapp/template`, {}, SILENT);
  }

  runSchedule(kind: string): Observable<AssistantRunResult> {
    return this.http.post<AssistantRunResult>(`${this.base}/schedules/${kind}/run`, {}, SILENT);
  }

  today(): Observable<AssistantTodayCard[]> {
    return this.http.get<AssistantTodayCard[]>(`${this.base}/today`, SILENT);
  }

  usage(): Observable<AssistantUsage> {
    return this.http.get<AssistantUsage>(`${this.base}/usage`, SILENT);
  }

  confirm(id: number, text: string | null): Observable<AssistantAction> {
    return this.http.post<AssistantAction>(`${this.base}/actions/${id}/confirm`, text ? { text } : {}, SILENT);
  }

  cancel(id: number): Observable<AssistantAction> {
    return this.http.post<AssistantAction>(`${this.base}/actions/${id}/cancel`, {}, SILENT);
  }

  /** Dossiers et annonces à citer avec @ (5 de chaque au plus). */
  mentionCandidates(q: string): Observable<AssistantMention[]> {
    const params = { q, size: 5 };
    type Page<T> = { content: T[] };
    return forkJoin([
      this.http.get<Page<{ id: number; leadName?: string }>>('/api/v1/dossiers', { params, ...SILENT }).pipe(catchError(() => of({ content: [] }))),
      this.http.get<Page<{ id: number; title?: string }>>('/api/v1/annonces', { params, ...SILENT }).pipe(catchError(() => of({ content: [] }))),
    ]).pipe(
      map(([d, a]) => [
        ...d.content.map((x) => ({ type: 'dossier' as const, id: x.id, label: x.leadName || `Dossier n° ${x.id}` })),
        ...a.content.map((x) => ({ type: 'annonce' as const, id: x.id, label: x.title || `Annonce n° ${x.id}` })),
      ]),
    );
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
