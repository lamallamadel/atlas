import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError, Subject } from 'rxjs';
import { vi } from 'vitest';

import { AnnonceVisitPlannerComponent, addMinutesLocal, defaultStart, toLocalInput } from './annonce-visit-planner.component';
import { AnnonceBuyerMatchesApiService, BuyerMatch } from '../services/annonce-buyer-matches-api.service';
import { AuthService } from '../services/auth.service';
import { DsToastService } from '../design-system';

const FUTURE = '2099-11-21T10:00:00';

function match(p: Partial<BuyerMatch> = {}): BuyerMatch {
  return {
    id: 3, dossierId: 10, leadName: 'Youssef', dossierStatus: 'QUALIFIED', score: 88, reasons: [], alerts: [],
    status: 'SEEN', createdAt: null, pitchedAt: null, pitchChannel: null,
    replyIntent: 'VISITE', replyExcerpt: 'samedi 10h', replyAt: null,
    proposedStart: FUTURE, proposedEnd: '2099-11-21T10:45:00', visitAppointmentId: null, followUpKind: null,
    ...p,
  };
}

describe('dates locales', () => {
  it('conversions sans fuseau', () => {
    expect(toLocalInput('2026-11-21T10:00:00')).toBe('2026-11-21T10:00');
    expect(toLocalInput(null)).toBe('');
    expect(addMinutesLocal('2026-11-21T10:30', 45)).toBe('2026-11-21T11:15');
    expect(addMinutesLocal('2026-11-30T23:30', 60)).toBe('2026-12-01T00:30');
    expect(defaultStart(new Date(2026, 10, 19, 8, 20))).toBe('2026-11-19T10:00');
    // Trop tôt : à l'ouverture. Trop tard : le lendemain. Dimanche (ou samedi soir) : lundi.
    expect(defaultStart(new Date(2026, 10, 19, 5, 10))).toBe('2026-11-19T09:00');
    expect(defaultStart(new Date(2026, 10, 19, 20, 0))).toBe('2026-11-20T09:00');
    expect(defaultStart(new Date(2026, 10, 19, 23, 30))).toBe('2026-11-20T09:00');
    expect(defaultStart(new Date(2026, 10, 22, 5, 0))).toBe('2026-11-23T09:00');
    expect(defaultStart(new Date(2026, 10, 21, 19, 0))).toBe('2026-11-23T09:00');
  });
});

describe('AnnonceVisitPlannerComponent', () => {
  let fixture: ComponentFixture<AnnonceVisitPlannerComponent>;
  let role = 'AGENT';
  let api: { planVisit: ReturnType<typeof vi.fn>; visitSlot: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn>; info: ReturnType<typeof vi.fn> };

  function create(m: BuyerMatch = match()) {
    fixture = TestBed.createComponent(AnnonceVisitPlannerComponent);
    fixture.componentRef.setInput('annonceId', 5);
    fixture.componentRef.setInput('match', m);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  beforeEach(() => {
    api = { planVisit: vi.fn(), visitSlot: vi.fn().mockReturnValue(of(null)) };
    toast = { success: vi.fn(), error: vi.fn(), info: vi.fn() };
    TestBed.configureTestingModule({
      imports: [AnnonceVisitPlannerComponent],
      providers: [
        { provide: AnnonceBuyerMatchesApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === role } },
      ],
    });
  });

  it('prérempli avec le créneau proposé et sa durée', () => {
    const c = create();
    expect(c.start()).toBe('2099-11-21T10:00');
    expect(c.duration()).toBe(45);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Créneau libre dans votre agenda');
  });

  it('crée le rendez-vous avec la durée choisie et signale les chevauchements', () => {
    const c = create();
    const planned = vi.fn();
    c.planned.subscribe(planned);
    c.duration.set(60);
    api.planVisit.mockReturnValue(of({ appointmentId: 9, startTime: FUTURE, endTime: '2099-11-21T11:00:00', warnings: ['Chevauche un autre rendez-vous'] }));
    c.save();
    expect(api.planVisit).toHaveBeenCalledWith(5, 3, { startTime: '2099-11-21T10:00:00', endTime: '2099-11-21T11:00:00' });
    expect(toast.success).toHaveBeenCalledWith('Visite planifiée');
    expect(toast.info).toHaveBeenCalledWith('Chevauche un autre rendez-vous');
    expect(planned).toHaveBeenCalled();
  });

  it('date passée : envoi impossible', () => {
    const c = create();
    c.start.set('2020-01-01T10:00');
    expect(c.startError()).toBe('Cette date est passée');
    expect(c.canSave()).toBe(false);
  });

  it('sans créneau proposé : prochaine heure pleine', () => {
    const c = create(match({ proposedStart: null, proposedEnd: null }));
    expect(c.start()).toMatch(/T\d{2}:00$/);
    expect(c.duration()).toBe(45);
  });

  it('sans créneau proposé : le premier créneau libre de l’agenda, sans écraser le choix de l’agent', () => {
    api.visitSlot.mockReturnValue(of({ startTime: '2099-11-21T11:30:00', endTime: '2099-11-21T12:15:00' }));
    const c = create(match({ proposedStart: null, proposedEnd: null }));
    expect(c.start()).toBe('2099-11-21T11:30');
    const late = new Subject<{ startTime: string; endTime: string }>();
    api.visitSlot.mockReturnValue(late);
    const d = create(match({ proposedStart: null, proposedEnd: null }));
    d.start.set('2099-12-01T15:00');
    late.next({ startTime: '2099-11-21T11:30:00', endTime: '2099-11-21T12:15:00' });
    expect(d.start()).toBe('2099-12-01T15:00');
  });

  it('hors horaires : l’agent est refusé, la direction garde l’heure en cliquant à nouveau', () => {
    const outside = throwError(() => new HttpErrorResponse({ status: 409, error: { detail: 'AGENDA_OUTSIDE_HOURS: trop tard.' } }));
    api.planVisit.mockReturnValue(outside);
    create().save();
    expect(toast.error).toHaveBeenCalledWith('Trop tard.');
    role = 'MANAGER';
    const c = create();
    c.save();
    expect(c.outsideHours()).toBe(true);
    c.save();
    expect(api.planVisit.mock.lastCall![2].confirmOutsideHours).toBe(true);
    role = 'AGENT';
  });

  it('refus du serveur affiché', () => {
    const c = create();
    api.planVisit.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 409, error: { detail: 'Une visite est déjà planifiée' } })));
    c.save();
    expect(toast.error).toHaveBeenCalledWith('Une visite est déjà planifiée');
    expect(c.saving()).toBe(false);
  });
});
