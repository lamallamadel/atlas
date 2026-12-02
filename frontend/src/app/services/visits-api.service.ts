import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** Réglages de la réservation de visites en ligne d'une agence (`/api/v1/visits/settings`). */
export interface VisitSettings {
  enabled: boolean;
  /** 1 = lundi … 7 = dimanche. */
  days: number[];
  /** « 10:00 ». */
  start: string;
  end: string;
  slotMinutes: number;
  minNoticeHours: number;
  horizonDays: number;
}

/** Nombre de visites possibles dans une journée avec ces réglages. */
export function slotsPerDay(s: Pick<VisitSettings, 'start' | 'end' | 'slotMinutes'>): number {
  const toMin = (t: string) => { const [h, m] = t.split(':').map(Number); return h * 60 + m; };
  const span = toMin(s.end) - toMin(s.start);
  return s.slotMinutes > 0 && span > 0 ? Math.floor(span / s.slotMinutes) : 0;
}

@Injectable({ providedIn: 'root' })
export class VisitsApiService {
  private readonly http = inject(HttpClient);

  settings(): Observable<VisitSettings> {
    return this.http.get<VisitSettings>('/api/v1/visits/settings');
  }

  updateSettings(settings: VisitSettings): Observable<VisitSettings> {
    return this.http.put<VisitSettings>('/api/v1/visits/settings', settings);
  }
}
