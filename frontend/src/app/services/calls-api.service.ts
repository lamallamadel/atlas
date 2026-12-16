import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export type CallOutcome = 'ANSWERED' | 'NO_ANSWER' | 'VOICEMAIL' | 'BUSY' | 'WRONG_NUMBER';
export type CallDirection = 'OUTBOUND' | 'INBOUND';
export type CallChannel = 'PHONE' | 'WHATSAPP';

/** Un appel noté sur un dossier (`/api/v1/dossiers/{id}/calls`). */
export interface CallLog {
  id: number;
  calledAt: string;
  outcome: CallOutcome;
  outcomeLabel: string;
  direction: CallDirection;
  channel: CallChannel;
  durationMinutes: number | null;
  note: string | null;
  by: string | null;
  callbackAt: string | null;
  taskId: number | null;
}

export interface CallLogRequest {
  outcome: CallOutcome;
  direction: CallDirection;
  channel: CallChannel;
  durationMinutes: number | null;
  note: string | null;
  /** Heure choisie par l'agent ; null : `minutesAgo` compté par le serveur (fuseau de l'appareil pas toujours à jour). */
  calledAt: string | null;
  minutesAgo: number | null;
  callbackAt: string | null;
}

export const CALL_OUTCOMES: { value: CallOutcome; label: string }[] = [
  { value: 'ANSWERED', label: 'Joint' },
  { value: 'NO_ANSWER', label: 'Pas de réponse' },
  { value: 'VOICEMAIL', label: 'Messagerie' },
  { value: 'BUSY', label: 'Occupé' },
  { value: 'WRONG_NUMBER', label: 'Mauvais numéro' },
];

/** Lien d'appel : `tel:+2126…` (numéro sans espaces). */
export function telLink(phone: string | null | undefined): string | null {
  const digits = (phone ?? '').replace(/[^\d+]/g, '');
  return digits.length >= 6 ? `tel:${digits}` : null;
}

/** Conversation WhatsApp du numéro (l'appel WhatsApp se lance depuis la conversation). */
export function whatsAppLink(phone: string | null | undefined): string | null {
  let digits = (phone ?? '').replace(/\D/g, '');
  if (digits.startsWith('00')) digits = digits.slice(2);
  if (digits.length === 10 && digits.startsWith('0')) digits = '212' + digits.slice(1);
  return digits.length >= 8 ? `https://wa.me/${digits}` : null;
}

/** Date et heure locales au format des champs `datetime-local` (« 2026-12-04T10:00 »). */
export function localDateTime(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

@Injectable({ providedIn: 'root' })
export class CallsApiService {
  private readonly http = inject(HttpClient);

  /** Dossier dont la fiche doit ouvrir « Noter l'appel » (bouton d'appel des actions rapides). */
  readonly logRequested = signal<number | null>(null);

  list(dossierId: number): Observable<CallLog[]> {
    return this.http.get<CallLog[]>(`/api/v1/dossiers/${dossierId}/calls`);
  }

  log(dossierId: number, body: CallLogRequest): Observable<CallLog> {
    return this.http.post<CallLog>(`/api/v1/dossiers/${dossierId}/calls`, body);
  }
}
