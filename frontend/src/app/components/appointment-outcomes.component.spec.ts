import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AppointmentOutcomesComponent, withoutOutcome } from './appointment-outcomes.component';
import { AppointmentApiService, AppointmentResponse, AppointmentStatus } from '../services/appointment-api.service';
import { DsToastService } from '../design-system';

const rdv = (id: number, day: string, status = 'SCHEDULED', notes?: string) => ({
  id, dossierId: 5, leadName: `Client ${id}`, startTime: `${day}T10:00:00`, endTime: `${day}T11:00:00`, status, notes,
}) as unknown as AppointmentResponse;

describe('AppointmentOutcomesComponent', () => {
  const api = { update: vi.fn() };
  const toast = { success: vi.fn(), error: vi.fn() };

  function create(list: AppointmentResponse[]) {
    api.update.mockReset();
    TestBed.configureTestingModule({
      imports: [AppointmentOutcomesComponent],
      providers: [provideRouter([]), { provide: AppointmentApiService, useValue: api }, { provide: DsToastService, useValue: toast }],
    });
    const fixture = TestBed.createComponent(AppointmentOutcomesComponent);
    fixture.componentRef.setInput('appointments', list);
    fixture.detectChanges();
    return { cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('garde les rendez-vous passés sans suite, le plus récent d’abord', () => {
    const list = [rdv(1, '2020-01-01'), rdv(2, '2020-01-03', 'CONFIRMED'), rdv(3, '2020-01-02', 'COMPLETED'), rdv(4, '2020-01-02', 'CANCELLED'), rdv(5, '2099-01-01')];
    expect(withoutOutcome(list).map(a => a.id)).toEqual([2, 1]);
  });

  it('enregistre la suite et garde les notes déjà prises', () => {
    const { cmp, el } = create([rdv(1, '2020-01-01', 'SCHEDULED', 'Visite du riad')]);
    expect(el.textContent).toContain('Comment ça s’est passé ?');
    const updated = vi.fn();
    cmp.updated.subscribe(updated);
    api.update.mockReturnValue(of(rdv(1, '2020-01-01', 'COMPLETED')));
    cmp.setNote(1, ' Très intéressée ');
    cmp.close(cmp.waiting()[0], AppointmentStatus.COMPLETED);
    expect(api.update).toHaveBeenCalledWith(1, expect.objectContaining({ status: 'COMPLETED', notes: 'Visite du riad\nCompte rendu : Très intéressée' }));
    expect(updated).toHaveBeenCalled();
  });

  it('échec : le dit et laisse réessayer', () => {
    const { cmp } = create([rdv(1, '2020-01-01')]);
    api.update.mockReturnValue(throwError(() => new Error('x')));
    cmp.close(cmp.waiting()[0], AppointmentStatus.CANCELLED);
    expect(toast.error).toHaveBeenCalled();
    expect(cmp.busy()).toBeNull();
  });

  it('client absent : noté comme tel, et plus rien à demander', () => {
    const { cmp, el } = create([rdv(1, '2020-01-01')]);
    api.update.mockReturnValue(of(rdv(1, '2020-01-01', 'NO_SHOW')));
    [...el.querySelectorAll('button')].find(b => b.textContent?.includes('Client absent'))!.click();
    expect(api.update).toHaveBeenCalledWith(1, { status: 'NO_SHOW' });
    expect(withoutOutcome([rdv(1, '2020-01-01', 'NO_SHOW')])).toEqual([]);
  });

  it('rien à montrer sans rendez-vous passé', () => {
    expect(create([rdv(5, '2099-01-01')]).el.textContent?.trim()).toBe('');
  });
});
