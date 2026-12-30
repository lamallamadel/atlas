import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';

import { AppointmentFormData, AppointmentFormDialogComponent } from './appointment-form-dialog.component';
import { AppointmentApiService, AppointmentResponse } from '../services/appointment-api.service';
import { AuthService } from '../services/auth.service';
import { DossierApiService } from '../services/dossier-api.service';
import { TeamApiService } from '../services/team-api.service';
import { DsToastService } from '../design-system';
import { localIso } from '../utils/agenda';

const inDays = (days: number, hour: number) => {
  const d = new Date();
  return localIso(new Date(d.getFullYear(), d.getMonth(), d.getDate() + days, hour));
};
const refuse = (detail: string) => throwError(() => new HttpErrorResponse({ status: 409, error: { detail } }));

describe('AppointmentFormDialogComponent', () => {
  let fixture: ComponentFixture<AppointmentFormDialogComponent>;
  const close = vi.fn();
  const api = {
    create: vi.fn(), update: vi.fn(), createBlock: vi.fn(), updateBlock: vi.fn(), deleteBlock: vi.fn(),
  };
  const dossiers = { list: vi.fn(), getById: vi.fn(() => of({ id: 3, leadEmail: 'leila@exemple.ma' })) };
  const team = { members: vi.fn() };
  const visit = (p: Partial<AppointmentResponse> = {}) =>
    ({ id: 7, dossierId: 3, leadName: 'Leïla', ownerId: 'moi', startTime: inDays(2, 10), endTime: inDays(2, 11), status: 'SCHEDULED', editable: true, ...p }) as AppointmentResponse;

  function open(data: AppointmentFormData, role = 'AGENT') {
    TestBed.configureTestingModule({
      imports: [AppointmentFormDialogComponent],
      providers: [
        { provide: DialogRef, useValue: { close } },
        { provide: DIALOG_DATA, useValue: data },
        { provide: AppointmentApiService, useValue: api },
        { provide: DossierApiService, useValue: dossiers },
        { provide: TeamApiService, useValue: team },
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === role } },
        { provide: DsToastService, useValue: { success: vi.fn(), error: vi.fn() } },
      ],
    });
    fixture = TestBed.createComponent(AppointmentFormDialogComponent);
    fixture.detectChanges();
    return fixture.componentInstance;
  }
  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const click = (name: string) => {
    [...el().querySelectorAll('button')].find(b => b.textContent!.trim() === name)!.click();
    fixture.detectChanges();
  };

  beforeEach(() => {
    vi.clearAllMocks();
    team.members.mockReturnValue(of([
      { userId: 'moi', name: 'Moi', role: 'MANAGER' }, { userId: 'a2', name: 'Amine', role: 'AGENT' },
      { userId: 'chef', name: 'Chef', role: 'ADMIN' }, { userId: 'c', name: 'Compta', role: 'ACCOUNTANT' },
    ]));
  });

  it('un agent planifie pour lui, sans choisir d’agent ni de statut', () => {
    api.create.mockReturnValue(of({}));
    const c = open({ dossierId: 3, startTime: inDays(2, 10), endTime: inDays(2, 11) });
    expect(text()).not.toContain('Assigné à');
    expect(text()).not.toContain('Statut');
    expect(team.members).not.toHaveBeenCalled();
    c.duration.set(90);
    click('Planifier');
    expect(api.create).toHaveBeenCalledWith({ dossierId: 3, startTime: inDays(2, 10), endTime: inDays(2, 11).replace(':00:00', ':30:00'), location: '', notes: '', remote: false, inviteClient: false });
    expect(close).toHaveBeenCalledWith(true);
  });

  it('ne propose pas de date au-delà de 3 mois', () => {
    const c = open({ dossierId: 3 });
    const day = el().querySelector<HTMLInputElement>('#af-day')!;
    expect(day.min).toBe(c.minDay);
    expect(day.max).toBe(c.maxDay);
  });

  it('depuis l’agenda, le client se cherche avant d’enregistrer', () => {
    vi.useFakeTimers();
    dossiers.list.mockReturnValue(of({ content: [{ id: 12, leadName: 'Karim', leadPhone: '+212600000000' }] }));
    api.create.mockReturnValue(of({}));
    const c = open({});
    expect(c.canSave()).toBe(false);
    c.search('kar');
    vi.advanceTimersByTime(300);
    vi.useRealTimers();
    fixture.detectChanges();
    el().querySelector<HTMLButtonElement>('.af-found button')!.click();
    fixture.detectChanges();
    expect(text()).toContain('Karim');
    click('Planifier');
    expect(api.create.mock.calls[0][0].dossierId).toBe(12);
  });

  it('« Planifier » dit ce qui manque, hors de la zone qui défile', () => {
    const c = open({});
    click('Planifier');
    const alerte = el().querySelector('[role=alert]')!;
    expect(alerte.textContent).toContain('Choisissez un client');
    expect(alerte.closest('ds-dialog-content')).toBeNull();
    c.query.set('kar');
    click('Planifier');
    expect(text()).toContain('Cliquez sur le client dans la liste');
    c.kind.set('PERSONAL');
    click('Planifier');
    expect(text()).toContain('Donnez un titre');
    expect(api.create).not.toHaveBeenCalled();
  });

  it('un refus reste dans le formulaire, la saisie aussi', () => {
    api.create.mockReturnValue(refuse('AGENDA_CONFLICT: ce créneau est déjà pris.'));
    const c = open({ dossierId: 3 });
    c.notes.set('Apporter les clés');
    click('Planifier');
    expect(el().querySelector('[role=alert]')!.textContent).toContain('Ce créneau est déjà pris.');
    expect(close).not.toHaveBeenCalled();
    expect(c.notes()).toBe('Apporter les clés');
  });

  it('hors horaires : l’agent est refusé, la direction confirme', () => {
    api.create.mockReturnValue(refuse('AGENDA_OUTSIDE_HOURS: les rendez-vous se prennent du lundi au samedi.'));
    open({ dossierId: 3 });
    click('Planifier');
    expect(text()).toContain('Les rendez-vous se prennent');
    expect(text()).not.toContain('Garder cet horaire');

    TestBed.resetTestingModule();
    open({ dossierId: 3 }, 'MANAGER');
    click('Planifier');
    api.create.mockReturnValue(of({}));
    click('Garder cet horaire');
    expect(api.create.mock.lastCall![0].confirmOutsideHours).toBe(true);
    expect(close).toHaveBeenCalledWith(true);
  });

  it('un manager choisit l’agent, jamais l’administrateur ni le comptable', () => {
    const c = open({ dossierId: 3 }, 'MANAGER');
    expect(c.assignees().map(o => o.label)).toEqual(['Moi', 'Amine']);
    TestBed.resetTestingModule();
    expect(open({ dossierId: 3 }, 'ADMIN').assignees().map(o => o.label)).toEqual(['Moi', 'Amine', 'Chef']);
  });

  it('bloque un créneau personnel, sans client', () => {
    api.createBlock.mockReturnValue(of({}));
    const c = open({ startTime: inDays(1, 8), endTime: inDays(1, 9) });
    c.kind.set('PERSONAL');
    c.title.set('  Médecin ');
    fixture.detectChanges();
    click('Bloquer ce créneau');
    expect(api.createBlock).toHaveBeenCalledWith({ title: 'Médecin', startTime: inDays(1, 8), endTime: inDays(1, 9) });
  });

  it('annule après confirmation, sans toucher au reste', () => {
    api.update.mockReturnValue(of({}));
    open({ appointment: visit() });
    click('Annuler le rendez-vous');
    expect(api.update).not.toHaveBeenCalled();
    expect(text()).toContain('Le client ne sera pas prévenu');
    click('Oui, annuler le rendez-vous');
    expect(api.update).toHaveBeenCalledWith(7, { status: 'CANCELLED' });
  });

  it('un rendez-vous passé garde son heure et son agent', () => {
    api.update.mockReturnValue(of({}));
    const c = open({ appointment: visit({ startTime: inDays(-2, 10), endTime: inDays(-2, 11) }) }, 'ADMIN');
    expect(text()).not.toContain('Assigné à');
    c.status.set('COMPLETED');
    click('Enregistrer');
    expect(api.update).toHaveBeenCalledWith(7, { location: '', notes: '', remote: false, inviteClient: false, status: 'COMPLETED' });
  });

  it('supprime un créneau personnel', () => {
    api.deleteBlock.mockReturnValue(of(undefined));
    open({ block: { kind: 'PERSONAL', blockId: 4, title: 'Congé', startTime: inDays(1, 0), endTime: inDays(6, 0) } });
    click('Supprimer le créneau');
    click('Oui, supprimer');
    expect(api.deleteBlock).toHaveBeenCalledWith(4);
  });

  // ── SF-16 : à distance, invitation, supprimé de l'agenda ────────────────────

  it('un rendez-vous à distance laisse l’agenda créer le lien, et n’invite le client que coché', () => {
    api.create.mockReturnValue(of({}));
    const c = open({ dossierId: 3, startTime: inDays(2, 10), endTime: inDays(2, 11) });
    expect(dossiers.getById).toHaveBeenCalledWith(3, true);
    expect(c.inviteClient()).toBe(false);
    c.remote.set(true);
    fixture.detectChanges();
    expect(text()).toContain('Laissez vide : votre agenda relié crée le lien Meet ou Teams.');
    c.inviteClient.set(true);
    click('Planifier');
    expect(api.create).toHaveBeenCalledWith(expect.objectContaining({ remote: true, meetingUrl: '', inviteClient: true }));
  });

  it('grise « Inviter le client » sans son e-mail', () => {
    const c = open({ appointment: visit({ clientEmailKnown: false }) });
    expect(text()).toContain('Ajoutez l’e-mail du client pour l’inviter');
    expect(c.clientEmail()).toBe(false);
  });

  it('montre le lien Meet enregistré, et dit quand Teams manque', () => {
    open({ appointment: visit({ remote: true, meetingUrl: 'https://meet.google.com/abc-defg-hij' }) });
    const link = el().querySelector<HTMLAnchorElement>('[data-testid="af-meeting-link"] a')!;
    expect(link.href).toBe('https://meet.google.com/abc-defg-hij');
    expect(text()).toContain('Rejoindre la visioconférence');
    TestBed.resetTestingModule();
    open({ appointment: visit({ remote: true, meetingUrl: null, meetingLinkUnavailable: true }) });
    expect(text()).toContain('Lien Teams indisponible pour un compte personnel. Ajoutez un lien vous-même.');
  });

  it('un rendez-vous supprimé de l’agenda est à confirmer : « Le garder » le remet', () => {
    api.update.mockReturnValue(of({}));
    open({ appointment: visit({ calendarRemovedAt: inDays(0, 9) }) });
    expect(text()).toContain('À confirmer : ce rendez-vous a été supprimé de votre agenda.');
    click('Le garder');
    expect(api.update).toHaveBeenCalledWith(7, {});
    expect(close).toHaveBeenCalledWith(true);
  });
});
