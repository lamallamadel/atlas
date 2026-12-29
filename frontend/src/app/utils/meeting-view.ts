import type { HttpErrorResponse } from '@angular/common/http';
import type { DsBadgeStatus } from '../design-system';
import type { AbsenceReason, Availability, MeetingAttendance, MeetingReply, MeetingSummary } from '../services/meetings-api.service';
import { durationLabel, minutesBetween, refusalMessage } from './agenda';

export const ABSENCE_REASONS: Record<AbsenceReason, string> = { LEAVE: 'Congé', TRAINING: 'Formation', OTHER: 'Autre' };

export const REPLIES: Record<MeetingReply, { label: string; status: DsBadgeStatus }> = {
  PENDING: { label: 'En attente', status: 'neutral' },
  ACCEPTED: { label: 'Accepté', status: 'success' },
  DECLINED: { label: 'Décliné', status: 'warning' },
};

export const ATTENDANCES: { value: MeetingAttendance; label: string }[] = [
  { value: 'PRESENT', label: 'Présents' },
  { value: 'EXCUSED', label: 'Excusés' },
  { value: 'ABSENT', label: 'Absents' },
];

/** Dit à côté d'un nom, sans raison. */
export const AVAILABILITY: Record<Availability['state'], string | null> = {
  FREE: null,
  BUSY: 'Occupé à cette heure',
  ABSENT: 'Absent ce jour-là',
};

/** Au-delà, un nombre de semaines se lit mieux qu'une suite de dates. */
const NAMED_DAYS = 3;

/** Réunion répétée : « Absent le 14 janvier, occupé le 21 janvier » ; `null` si libre chaque semaine. */
export function weeklyAvailability(a: Availability, day: string, weeks: number, now = new Date()): string | null {
  const taken = [...(a.state === 'FREE' ? [] : [{ date: day, state: a.state }]), ...(a.later ?? [])];
  const parts = ([['ABSENT', 'absent'], ['BUSY', 'occupé']] as const).flatMap(([state, word]) => {
    const days = taken.filter((t) => t.state === state).map((t) => `le ${dateText(t.date, now)}`);
    if (!days.length) return [];
    return [days.length > NAMED_DAYS ? `${word} ${days.length} semaines sur ${weeks}` : `${word} ${days.join(' et ')}`];
  });
  const text = parts.join(', ');
  return text ? text[0].toUpperCase() + text.slice(1) : null;
}

export const NO_VIDEO = 'La visio n’est pas disponible. Réunions, réponses et absences marchent sans elle.';
/** Micro ou caméra demandés, sans succès. */
export const DEVICE_PROBLEMS = {
  denied: 'Micro ou caméra bloqués. Autorisez-les dans la barre d’adresse du navigateur, ou entrez sans eux.',
  missing: 'Micro ou caméra introuvables, ou déjà utilisés par une autre application.',
};
export const MODULE_OFF = 'Atlas Meeting n’est pas activé pour votre agence.';

/** Phrase d'un refus, sans son code ; `fallback` si le serveur n'en donne pas. */
export function meetingMessage(e: HttpErrorResponse, fallback: string): string {
  return refusalMessage(e, /^(MEETING|ABSENCE|AGENDA|VIDEO|SUBSCRIPTION)_[A-Z_]+: /, fallback);
}

function dayText(d: Date, now: Date): string {
  return d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', ...(d.getFullYear() === now.getFullYear() ? {} : { year: 'numeric' }) });
}

/** « Aujourd’hui », « Demain », sinon la date. */
export function meetingDay(iso: string, now = new Date()): string {
  const d = new Date(iso);
  const away = Math.round((new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime() - new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()) / 86_400_000);
  return away === 0 ? 'Aujourd’hui' : away === 1 ? 'Demain' : dayText(d, now);
}

/** « 30 min · 6 participants · organisée par vous ». */
export function meetingInfo(m: MeetingSummary, me: string | null): string {
  const n = m.participantCount;
  return `${durationLabel(minutesBetween(m.startTime, m.endTime))} · ${n} participant${n > 1 ? 's' : ''} · organisée par ${m.hostId === me ? 'vous' : m.hostName}`;
}

/** Commencée à l'heure prévue, même si personne n'est entré dans une salle. */
export function meetingStarted(m: Pick<MeetingSummary, 'status' | 'startTime'>, now = new Date()): boolean {
  return m.status === 'LIVE' || (m.status === 'PLANNED' && new Date(m.startTime) <= now);
}

/** État de la réunion, puis ma réponse ; rien quand tout est normal. */
export function meetingBadge(m: MeetingSummary, now = new Date()): { label: string; status: DsBadgeStatus } | null {
  if (m.status === 'LIVE' || (meetingStarted(m, now) && new Date(m.endTime) > now)) return { label: 'En cours', status: 'success' };
  if (m.status === 'CANCELLED') return { label: 'Annulée', status: 'neutral' };
  if (m.status === 'ENDED') return null;
  if (m.myReply === 'PENDING') return { label: 'Vous êtes invité', status: 'info' };
  return m.myReply === 'DECLINED' ? { label: 'Vous avez décliné', status: 'neutral' } : null;
}

/** Jour sans heure : « 9 janvier », avec l'année si ce n'est pas celle-ci. */
export function dateText(day: string, now = new Date()): string {
  return dayText(new Date(`${day}T00:00:00`), now);
}

/** Le compte rendu s'ouvre dès le début : sans visio, l'hôte note pendant la réunion. */
export function meetingReported(m: Pick<MeetingSummary, 'status' | 'startTime'>): boolean {
  return m.status === 'ENDED' || meetingStarted(m);
}

/** Jours sans heure : « Du 29 décembre au 2 janvier 2027 ». */
export function absenceDates(start: string, end: string, now = new Date()): string {
  return start === end ? `Le ${dateText(start, now)}` : `Du ${dateText(start, now)} au ${dateText(end, now)}`;
}
