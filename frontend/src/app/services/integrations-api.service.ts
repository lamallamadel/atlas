import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export type WhatsAppState = 'NOT_CONFIGURED' | 'DISABLED' | 'CONNECTED' | 'ERROR';
export type FeedState = 'OFF' | 'WAITING' | 'ACTIVE' | 'STALE';
export type FeedKind = 'mubawab' | 'avito' | 'ical';

export interface WhatsAppTemplateStatus {
  name: string;
  label: string;
  /** APPROVED, PENDING, REJECTED… ou MISSING quand le modèle n'existe pas. */
  status: string;
}

export interface WhatsAppIntegration {
  state: WhatsAppState;
  /** Identifiant du numéro chez Meta, masqué (« •••• 2922 »). */
  phone: string | null;
  sent7d: number;
  failed7d: number;
  lastSentAt: string | null;
  lastReceivedAt: string | null;
  templates: WhatsAppTemplateStatus[];
}

export interface FeedIntegration {
  kind: 'MUBAWAB' | 'AVITO' | 'ICAL';
  state: FeedState;
  /** Adresse privée ; absente pour qui ne gère pas le flux. */
  url: string | null;
  /** Annonces publiées (portails) ou rendez-vous à venir (agenda). */
  listings: number;
  lastFetchedAt: string | null;
  fetchCount: number;
  canManage: boolean;
}

/** `GET /api/v1/integrations` ; `whatsapp` est absent pour un agent. */
export interface Integrations {
  whatsapp: WhatsAppIntegration | null;
  mubawab: FeedIntegration;
  avito: FeedIntegration;
  calendar: FeedIntegration;
}

@Injectable({ providedIn: 'root' })
export class IntegrationsApiService {
  private readonly http = inject(HttpClient);

  status(): Observable<Integrations> {
    return this.http.get<Integrations>('/api/v1/integrations');
  }

  /** Crée l'adresse privée, ou la remplace (l'ancienne cesse de fonctionner). */
  renew(kind: FeedKind): Observable<Integrations> {
    return this.http.post<Integrations>(`/api/v1/integrations/${kind}/feed`, {});
  }

  disable(kind: FeedKind): Observable<Integrations> {
    return this.http.delete<Integrations>(`/api/v1/integrations/${kind}/feed`);
  }
}

/** « il y a 5 min », « il y a 3 h », « le 2 décembre » ; null sans date. */
export function sinceLabel(iso: string | null, now = new Date()): string | null {
  if (!iso) return null;
  const date = new Date(iso);
  if (isNaN(date.getTime())) return null;
  const minutes = Math.max(0, Math.round((now.getTime() - date.getTime()) / 60000));
  if (minutes < 1) return 'à l’instant';
  if (minutes < 60) return `il y a ${minutes}\u00a0min`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `il y a ${hours}\u00a0h`;
  const days = Math.round(hours / 24);
  if (days < 7) return `il y a ${days}\u00a0jour${days > 1 ? 's' : ''}`;
  return 'le ' + date.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long' });
}
