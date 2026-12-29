import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { MeetingCodeDialogComponent } from './meeting-code-dialog.component';
import { MeetingLeaveDialogComponent } from './meeting-leave-dialog.component';

describe('dialogues de la salle', () => {
  const close = vi.fn();
  let http: HttpTestingController;
  let f: ComponentFixture<unknown>;
  const text = () => f.nativeElement.textContent.replace(/\s+/g, ' ');
  const buttons = (): HTMLButtonElement[] => [...f.nativeElement.querySelectorAll('ds-dialog-actions button')];
  const press = (name: string) => { buttons().find((b) => b.textContent!.trim() === name)!.click(); f.detectChanges(); };

  function open(component: never, data: unknown = null) {
    close.mockClear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: DialogRef, useValue: { close } }, { provide: DIALOG_DATA, useValue: data }],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(component);
    f.detectChanges();
  }

  it('invité : quitter seul, rien d’autre', () => {
    open(MeetingLeaveDialogComponent as never, { canEnd: false });
    expect(buttons().map((b) => b.textContent!.trim())).toEqual(['Rester', 'Quitter']);
    press('Quitter');
    expect(close).toHaveBeenCalledWith('leave');
  });

  it('hôte : terminer pour tous demande confirmation', () => {
    open(MeetingLeaveDialogComponent as never, { canEnd: true });
    press('Terminer pour tous');
    expect(close).not.toHaveBeenCalled();
    expect(text()).toContain('Terminer la réunion pour tous ?');
    press('Retour');
    expect(text()).toContain('Quitter la réunion ?');
    press('Terminer pour tous');
    press('Terminer pour tous');
    expect(close).toHaveBeenCalledExactlyOnceWith('end');
  });

  it('code : mène à la réunion, garde la saisie après un refus', async () => {
    open(MeetingCodeDialogComponent as never);
    await f.whenStable();
    const field: HTMLInputElement = f.nativeElement.querySelector('input');
    press('Continuer');
    http.expectNone('/api/v1/meetings/join');
    expect(text()).toContain('Entrez le code de la réunion.');
    field.value = ' k7pm-4xqd ';
    field.dispatchEvent(new Event('input'));
    f.detectChanges();
    press('Continuer');
    const r = http.expectOne('/api/v1/meetings/join');
    expect(r.request.body).toEqual({ code: 'k7pm-4xqd' });
    r.flush({ detail: 'MEETING_CODE_UNKNOWN: code inconnu. Vérifiez-le auprès de l’hôte.' }, { status: 404, statusText: 'x' });
    f.detectChanges();
    expect(f.nativeElement.querySelector('[role="alert"]').textContent).toContain('Code inconnu. Vérifiez-le auprès de l’hôte.');
    expect(field.value).toBe(' k7pm-4xqd ');
    press('Continuer');
    http.expectOne('/api/v1/meetings/join').flush({ id: 7 });
    expect(close).toHaveBeenCalledWith(7);
  });
});
