import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { Observable } from 'rxjs';

export type WhatsAppState = 'NOT_CONFIGURED' | 'DISABLED' | 'CONNECTED' | 'ERROR';
export type FeedState = 'OFF' | 'WAITING' | 'ACTIVE' | 'STALE';
export type FeedKind = 'mubawab' | 'avito' | 'ical';

export interface WhatsAppTemplateStatus {
  name: string;
  label: string;
  language: string;
  /** APPROVED, PENDING, REJECTED… ou MISSING quand le modèle n'existe pas. */
  status: string;
  /** Absent tant que le modèle n'existe pas. */
  id: number | null;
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

/** Configuration WhatsApp de l'agence (administrateur) : jamais de secret, sauf le jeton de vérification. */
export interface WhatsAppConfig {
  configured: boolean;
  enabled: boolean;
  phoneNumberId: string | null;
  businessAccountId: string | null;
  displayPhoneNumber: string | null;
  verifiedName: string | null;
  /** GREEN, YELLOW, RED (note de qualité Meta). */
  qualityRating: string | null;
  verifiedAt: string | null;
  hasAccessToken: boolean;
  hasAppSecret: boolean;
  /** Adresse de rappel à coller dans Meta. */
  webhookUrl: string;
  /** Jeton de vérification généré par Atlas, à coller dans Meta. */
  verifyToken: string | null;
  updatedAt: string | null;
}

/** Secrets vides : inchangés. */
export interface WhatsAppConfigUpdate {
  phoneNumberId: string;
  businessAccountId: string | null;
  accessToken: string | null;
  appSecret: string | null;
}

/** L'écran affiche lui-même l'erreur : pas de seconde notification globale. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class IntegrationsApiService {
  private readonly http = inject(HttpClient);

  status(): Observable<Integrations> {
    return this.http.get<Integrations>('/api/v1/integrations');
  }

  /** Crée l'adresse privée, ou la remplace (l'ancienne cesse de fonctionner). */
  renew(kind: FeedKind): Observable<Integrations> {
    return this.http.post<Integrations>(`/api/v1/integrations/${kind}/feed`, {}, silent());
  }

  disable(kind: FeedKind): Observable<Integrations> {
    return this.http.delete<Integrations>(`/api/v1/integrations/${kind}/feed`, silent());
  }

  private readonly whatsapp = '/api/v1/integrations/whatsapp/config';

  whatsappConfig(): Observable<WhatsAppConfig> {
    return this.http.get<WhatsAppConfig>(this.whatsapp);
  }

  /** Enregistre après contrôle du numéro auprès de Meta (400 avec la raison sinon). */
  saveWhatsappConfig(body: WhatsAppConfigUpdate): Observable<WhatsAppConfig> {
    // L'écran affiche lui-même la raison du refus de Meta, sous le formulaire.
    return this.http.put<WhatsAppConfig>(this.whatsapp, body, silent());
  }

  testWhatsappConfig(): Observable<WhatsAppConfig> {
    return this.http.post<WhatsAppConfig>(`${this.whatsapp}/test`, {}, silent());
  }

  setWhatsappEnabled(enabled: boolean): Observable<WhatsAppConfig> {
    return this.http.put<WhatsAppConfig>(`${this.whatsapp}/enabled`, { enabled }, silent());
  }

  deleteWhatsappConfig(): Observable<WhatsAppConfig> {
    return this.http.delete<WhatsAppConfig>(this.whatsapp, silent());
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
