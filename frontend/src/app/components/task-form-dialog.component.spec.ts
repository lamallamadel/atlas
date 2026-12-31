import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DialogRef, DIALOG_DATA } from '@angular/cdk/dialog';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TaskFormData, TaskFormDialogComponent, localDateTime } from './task-form-dialog.component';
import { TaskPriority, TaskResponse, TaskStatus } from '../services/task-api.service';

const TASK: TaskResponse = {
  id: 7, title: 'Rappeler', description: 'Le matin', assignedTo: 'u-parti', assignedToName: 'Nadia Parti', dueDate: '2027-01-04T14:30:00',
  priority: TaskPriority.HIGH, status: TaskStatus.TODO, createdAt: '2026-12-30T10:00:00', updatedAt: '2026-12-30T10:00:00',
};

describe('TaskFormDialogComponent', () => {
  let fixture: ComponentFixture<TaskFormDialogComponent>;
  let component: TaskFormDialogComponent;
  let http: HttpTestingController;
  const close = vi.fn();

  const open = (data: TaskFormData) => {
    close.mockReset();
    TestBed.configureTestingModule({
      imports: [NoopAnimationsModule, TaskFormDialogComponent],
      providers: [{ provide: DialogRef, useValue: { close } }, { provide: DIALOG_DATA, useValue: data }, provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(TaskFormDialogComponent);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/v1/team').flush([
      { userId: 'u-1', name: 'Imane Alaoui', role: 'AGENT' }, { userId: 'u-2', name: 'Compta', role: 'ACCOUNTANT' },
    ]);
  };

  it('propose les membres de l’équipe, sans le comptable', () => {
    open({});
    expect(component.userOptions.map(o => o.label)).toEqual(['Non assigné', 'Imane Alaoui']);
  });

  it('crée la tâche avec une date que le serveur sait lire', () => {
    open({});
    component.taskForm.patchValue({ title: 'Rappeler', dueDate: '2027-01-04', assignedTo: 'u-1' });
    component.onSubmit();
    const req = http.expectOne({ method: 'POST', url: '/api/v1/tasks' });
    expect(req.request.body).toEqual(expect.objectContaining({ title: 'Rappeler', dueDate: '2027-01-04T09:00:00', assignedTo: 'u-1' }));
    req.flush(TASK);
    expect(close).toHaveBeenCalled();
  });

  it('créée depuis la fiche d’un dossier, la tâche y est rattachée (SF-03 EX-CRM-056)', () => {
    open({ dossierId: 42 });
    component.taskForm.patchValue({ title: 'Envoyer le compromis' });
    component.onSubmit();
    const req = http.expectOne({ method: 'POST', url: '/api/v1/tasks' });
    expect(req.request.body.dossierId).toBe(42);
    req.flush(TASK);
  });

  it('modifie en gardant l’heure, et retire l’échéance quand on la vide', () => {
    open({ task: TASK });
    expect(component.taskForm.value.dueDate).toBe('2027-01-04');
    expect(component.userOptions.map(o => o.label)).toContain('Nadia Parti');
    component.taskForm.patchValue({ dueDate: '2027-01-05' });
    component.onSubmit();
    const moved = http.expectOne({ method: 'PUT', url: '/api/v1/tasks/7' });
    expect(moved.request.body).toEqual(expect.objectContaining({ dueDate: '2027-01-05T14:30:00', clearDueDate: false }));
    moved.flush(TASK);
    component.loading = false;
    component.taskForm.patchValue({ dueDate: '', assignedTo: '' });
    component.onSubmit();
    expect(http.expectOne({ method: 'PUT', url: '/api/v1/tasks/7' }).request.body).toEqual(expect.objectContaining({ clearDueDate: true, assignedTo: '' }));
  });

  it('une case de la semaine ouvre une nouvelle tâche, à l’heure cliquée', () => {
    open({ dueDate: localDateTime(new Date(2027, 0, 4, 16)) });
    expect(component.isEditMode).toBe(false);
    component.taskForm.patchValue({ title: 'Visite' });
    component.onSubmit();
    expect(http.expectOne({ method: 'POST', url: '/api/v1/tasks' }).request.body.dueDate).toBe('2027-01-04T16:00:00');
  });

  it('dit pourquoi la tâche est refusée, en français', () => {
    open({});
    component.taskForm.patchValue({ title: 'Rappeler' });
    component.onSubmit();
    http.expectOne('/api/v1/tasks').flush({ detail: 'Invalid request body' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    const shown = (fixture.nativeElement as HTMLElement).querySelector('[data-testid="task-error"]')!.textContent;
    expect(shown).toContain('n’a pas été enregistrée');
    expect(close).not.toHaveBeenCalled();
  });
});
