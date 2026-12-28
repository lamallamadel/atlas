import { DialogRef } from '@angular/cdk/dialog';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { AuthService } from '../../services/auth.service';
import { AbsenceDialogComponent } from './absence-dialog.component';

describe('AbsenceDialogComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<AbsenceDialogComponent>;
  const close = vi.fn();
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const click = (name: string) => { [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === name)!.click(); f.detectChanges(); };

  function open(role = 'AGENT') {
    vi.clearAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: DialogRef, useValue: { close } },
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === role } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(AbsenceDialogComponent);
    f.detectChanges();
    return f.componentInstance;
  }
  afterEach(() => http.verify());

  it('un agent déclare la sienne ; ce qui reste à déplacer s’affiche avant de fermer', () => {
    const c = open();
    expect(text()).not.toContain('Personne');
    c.start.set('2030-01-02'); c.end.set('2030-01-05'); c.reason.set('TRAINING');
    click('Déclarer');
    const r = http.expectOne('/api/v1/absences');
    expect(r.request.body).toEqual({ userId: 'moi', startDate: '2030-01-02', endDate: '2030-01-05', reason: 'TRAINING' });
    r.flush({ absence: {}, appointments: [{ id: 1, start: '2030-01-03T10:00:00', title: null }], meetings: [{ id: 2, start: '2030-01-04T09:00:00', title: 'Point' }, { id: null, start: '2030-01-04T11:00:00', title: null }] });
    f.detectChanges();
    expect(close).not.toHaveBeenCalled();
    expect(text()).toContain('Atlas n’a rien annulé');
    expect(text()).toContain('Rendez-vous client');
    expect(text()).toContain('Point');
    expect(text()).toContain('à 11:00 · Réunion');
    click('Fermer');
    expect(close).toHaveBeenCalledWith(true);
  });

  it('ferme tout de suite quand rien n’était prévu', () => {
    const c = open();
    c.start.set('2030-01-02'); c.end.set('2030-01-02');
    click('Déclarer');
    http.expectOne('/api/v1/absences').flush({ absence: {}, appointments: [], meetings: [] });
    expect(close).toHaveBeenCalledWith(true);
  });

  it('un manager choisit la personne, jamais l’administrateur ; le refus garde la saisie', () => {
    const c = open('MANAGER');
    http.expectOne('/api/v1/team').flush([
      { userId: 'moi', name: 'Moi', role: 'MANAGER' }, { userId: 'nadia', name: 'Nadia', role: 'AGENT' }, { userId: 'chef', name: 'Chef', role: 'ADMIN' },
    ]);
    f.detectChanges();
    expect(c.people().map((p) => p.value)).toEqual(['moi', 'nadia']);
    c.person.set('nadia'); c.start.set('2030-01-02'); c.end.set('2030-01-05');
    click('Déclarer');
    http.expectOne('/api/v1/absences').flush({ detail: 'ABSENCE_OVERLAP: une absence est déjà déclarée sur ces jours.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Une absence est déjà déclarée sur ces jours.');
    expect(close).not.toHaveBeenCalled();
  });

  it('refuse une fin avant le début sans appeler le serveur', () => {
    const c = open();
    c.start.set('2030-01-05'); c.end.set('2030-01-02');
    click('Déclarer');
    expect(text()).toContain('La fin doit suivre le début.');
  });
});
