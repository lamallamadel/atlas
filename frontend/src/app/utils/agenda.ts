import { HttpErrorResponse } from '@angular/common/http';

/** Mêmes limites que le serveur (`agenda/AgendaRules`) : l'écran les propose, le serveur les impose. */
export const MONTHS_AHEAD = 3;
export const OUTSIDE_HOURS = 'AGENDA_OUTSIDE_HOURS';

const CODE = /^(AGENDA_[A-Z_]+): /;

function detailOf(e: HttpErrorResponse | null | undefined): string {
  const detail = e?.error?.detail;
  return typeof detail === 'string' && detail !== 'An unexpected error occurred' ? detail : '';
}

/** Code d'un refus de l'agenda, sinon `null`. */
export function agendaCode(e: HttpErrorResponse | null | undefined): string | null {
  return CODE.exec(detailOf(e))?.[1] ?? null;
}

/** Phrase d'un refus, sans son code ; `fallback` si le serveur n'en donne pas. */
export function agendaMessage(e: HttpErrorResponse | null | undefined, fallback: string): string {
  const text = detailOf(e).replace(CODE, '');
  return text ? text.charAt(0).toUpperCase() + text.slice(1) : fallback;
}

/** Heure locale sans fuseau, comme le serveur l'attend : « 2026-12-29T10:00:00 ». */
export function localIso(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:00`;
}

/** Dernier jour ouvert à la planification : aujourd'hui + 3 mois, ou la fin de ce mois-là s'il est plus court. */
export function lastDay(now = new Date()): Date {
  const d = new Date(now.getFullYear(), now.getMonth() + MONTHS_AHEAD, 1);
  const days = new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate();
  d.setDate(Math.min(now.getDate(), days));
  return d;
}

/** Créneau que l'agenda d'une agence accepte : à venir, lundi à samedi, 9 h-19 h, 3 mois au plus. */
export function isOpenSlot(start: string, minutes: number, now = new Date()): boolean {
  const from = new Date(start);
  if (Number.isNaN(from.getTime()) || from <= now) return false;
  const limit = lastDay(now);
  limit.setHours(23, 59, 59);
  const begin = from.getHours() * 60 + from.getMinutes();
  return from <= limit && from.getDay() !== 0 && begin >= 9 * 60 && begin + minutes <= 19 * 60;
}

export function minutesBetween(start: string, end: string): number {
  return Math.round((new Date(end).getTime() - new Date(start).getTime()) / 60000);
}
