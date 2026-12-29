import { HttpErrorResponse } from '@angular/common/http';
import { MeetingSummary } from '../services/meetings-api.service';
import { absenceDates, meetingBadge, meetingDay, meetingInfo, meetingMessage, weeklyAvailability } from './meeting-view';

const NOW = new Date(2026, 11, 28, 9, 0);
const m = (p: Partial<MeetingSummary> = {}): MeetingSummary => ({
  id: 1, title: 'Point', startTime: '2026-12-28T09:30:00', endTime: '2026-12-28T10:00:00', status: 'PLANNED',
  hostId: 'moi', hostName: 'Yasmine Alaoui', participantCount: 6, myReply: 'ACCEPTED', canEdit: true, canEnter: false, weekly: false, ...p,
});

describe('meeting-view', () => {
  it('dit le jour comme on le dit', () => {
    expect(meetingDay('2026-12-28T09:30:00', NOW)).toBe('Aujourd’hui');
    expect(meetingDay('2026-12-29T09:30:00', NOW)).toBe('Demain');
    expect(meetingDay('2026-12-21T09:30:00', NOW)).toBe('21 décembre');
    expect(meetingDay('2027-01-04T09:30:00', NOW)).toBe('4 janvier 2027');
  });

  it('résume la durée, les participants et l’hôte', () => {
    expect(meetingInfo(m(), 'moi')).toBe('30 min · 6 participants · organisée par vous');
    expect(meetingInfo(m({ endTime: '2026-12-28T11:00:00', participantCount: 1 }), 'autre')).toBe('1 h 30 · 1 participant · organisée par Yasmine Alaoui');
  });

  it('marque l’état de la réunion avant ma réponse', () => {
    expect(meetingBadge(m(), NOW)).toBeNull();
    const during = new Date(2026, 11, 28, 9, 40);
    expect(meetingBadge(m({ myReply: 'PENDING' }), during)?.label).toBe('En cours');
    expect(meetingBadge(m(), new Date(2026, 11, 28, 10, 0))).toBeNull();
    expect(meetingBadge(m({ status: 'CANCELLED' }), during)?.label).toBe('Annulée');
    expect(meetingBadge(m({ myReply: 'PENDING' }), NOW)).toEqual({ label: 'Vous êtes invité', status: 'info' });
    expect(meetingBadge(m({ myReply: 'DECLINED' }), NOW)?.label).toBe('Vous avez décliné');
    expect(meetingBadge(m({ status: 'LIVE', myReply: 'PENDING' }))).toEqual({ label: 'En cours', status: 'success' });
    expect(meetingBadge(m({ status: 'CANCELLED' }))?.label).toBe('Annulée');
    expect(meetingBadge(m({ status: 'ENDED' }))).toBeNull();
  });

  it('écrit les dates d’une absence', () => {
    expect(absenceDates('2026-12-29', '2026-12-29', NOW)).toBe('Le 29 décembre');
    expect(absenceDates('2026-12-29', '2027-01-02', NOW)).toBe('Du 29 décembre au 2 janvier 2027');
  });

  it('retire le code d’un refus et garde une phrase', () => {
    const refusal = (detail?: string) => new HttpErrorResponse({ status: 400, error: { detail } });
    expect(meetingMessage(refusal('ABSENCE_OVERLAP: une absence est déjà déclarée sur ces jours.'), 'x')).toBe('Une absence est déjà déclarée sur ces jours.');
    expect(meetingMessage(refusal('SUBSCRIPTION_READ_ONLY: l’abonnement est échu.'), 'x')).toBe('L’abonnement est échu.');
    expect(meetingMessage(refusal('MEETING_TITLE: Donnez un titre à la réunion.'), 'x')).toBe('Donnez un titre à la réunion.');
    expect(meetingMessage(refusal(), 'Réessayez.')).toBe('Réessayez.');
  });

  it('réunion répétée : nomme les semaines prises, ou les compte', () => {
    const later = (...days: number[]) => days.map((d) => ({ date: `2027-01-${String(d).padStart(2, '0')}`, state: 'BUSY' as const }));
    expect(weeklyAvailability({ userId: 'a', state: 'FREE' }, '2026-12-31', 4, NOW)).toBeNull();
    expect(weeklyAvailability({ userId: 'a', state: 'ABSENT', later: later(7) }, '2026-12-31', 4, NOW)).toBe('Absent le 31 décembre, occupé le 7 janvier 2027');
    expect(weeklyAvailability({ userId: 'a', state: 'BUSY', later: later(7, 14, 21) }, '2026-12-31', 6, NOW)).toBe('Occupé 4 semaines sur 6');
  });
});
