import { HttpErrorResponse } from '@angular/common/http';
import { agendaCode, agendaMessage, lastDay, localIso, minutesBetween, isOpenSlot } from './agenda';

const err = (detail?: string) => new HttpErrorResponse({ status: 409, error: detail ? { detail } : null });

describe('agenda', () => {
  it('sépare le code d’un refus de sa phrase', () => {
    const e = err('AGENDA_CONFLICT: ce créneau est déjà pris.');
    expect(agendaCode(e)).toBe('AGENDA_CONFLICT');
    expect(agendaMessage(e, 'x')).toBe('Ce créneau est déjà pris.');
    expect(agendaCode(err('Autre refus'))).toBeNull();
    expect(agendaMessage(err(), 'secours')).toBe('secours');
    expect(agendaMessage(err('An unexpected error occurred'), 'secours')).toBe('secours');
  });

  it('écrit l’heure locale et compte 3 mois', () => {
    expect(localIso(new Date(2026, 11, 9, 8, 5))).toBe('2026-12-09T08:05:00');
    expect(localIso(lastDay(new Date(2026, 11, 28))).slice(0, 10)).toBe('2027-03-28');
    // Le 30 novembre + 3 mois tombe le dernier jour de février, comme sur le serveur.
    expect(localIso(lastDay(new Date(2026, 10, 30))).slice(0, 10)).toBe('2027-02-28');
    expect(minutesBetween('2026-12-29T10:00', '2026-12-29T11:30:00')).toBe(90);
  });

  it('isOpenSlot : lundi à samedi, 9 h-19 h, 3 mois au plus', () => {
    const now = new Date(2026, 11, 28, 9);
    expect(isOpenSlot('2026-12-30T10:00', 60, now)).toBe(true);
    expect(isOpenSlot('2026-12-30T18:00', 60, now)).toBe(true);
    expect(isOpenSlot('2026-12-30T18:30', 60, now)).toBe(false);
    expect(isOpenSlot('2027-01-03T10:00', 60, now)).toBe(false);
    expect(isOpenSlot('2027-05-12T10:00', 60, now)).toBe(false);
    expect(isOpenSlot('2026-12-27T10:00', 60, now)).toBe(false);
  });
});
