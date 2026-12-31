import { ChangeDetectorRef, Component, Inject, OnInit, inject } from '@angular/core';
import { FormBuilder, FormGroup, Validators, ReactiveFormsModule } from '@angular/forms';
import { DialogRef, DIALOG_DATA } from '@angular/cdk/dialog';
import { DsDialogHeaderComponent, DsDialogContentComponent, DsDialogActionsComponent } from '../design-system';
import { TaskApiService, TaskResponse, TaskPriority } from '../services/task-api.service';
import { TeamApiService, canFollowDossiers } from '../services/team-api.service';
import { serverText } from '../utils/server-text';
import { FocusTrapDirective } from '../directives/focus-trap.directive';
import { DsSkeletonComponent, DsSelectComponent, type DsSelectOption, DsInputComponent, DsIconComponent, DsButtonComponent } from '../design-system';

export interface TaskFormData {
  task?: TaskResponse;
  /** Jour et heure choisis dans la vue semaine, pour une nouvelle tâche. */
  dueDate?: string;
  /** Dossier d'où la tâche est créée (fiche du dossier). */
  dossierId?: number;
}

/** Heure d'une échéance dont on n'a choisi que le jour. */
const DEFAULT_TIME = '09:00:00';

/** « 2027-01-04T14:00:00 », à l'heure de l'écran : le serveur attend une date sans fuseau. */
export function localDateTime(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:00`;
}

@Component({
    selector: 'app-task-form-dialog',
    standalone: true,
    templateUrl: './task-form-dialog.component.html',
    styleUrls: ['./task-form-dialog.component.css'],
    imports: [FocusTrapDirective, DsDialogHeaderComponent, DsDialogContentComponent, DsDialogActionsComponent, ReactiveFormsModule, DsSkeletonComponent, DsSelectComponent, DsInputComponent, DsIconComponent, DsButtonComponent]
})
export class TaskFormDialogComponent implements OnInit {
  taskForm: FormGroup;
  users: { id: string; name: string }[] = [];
  error = '';
  private readonly team = inject(TeamApiService);
  private readonly cdr = inject(ChangeDetectorRef);
  priorities: DsSelectOption[] = [
    { value: TaskPriority.HIGH, label: 'Haute' },
    { value: TaskPriority.MEDIUM, label: 'Moyenne' },
    { value: TaskPriority.LOW, label: 'Basse' }
  ];
  isEditMode = false;
  loading = false;

  get userOptions(): DsSelectOption[] {
    return [
      { value: '', label: 'Non assigné' },
      ...this.users.map(u => ({ value: u.id, label: u.name }))
    ];
  }

  constructor(
    private fb: FormBuilder,
    private dialogRef: DialogRef<any>,
    private taskApiService: TaskApiService,
    @Inject(DIALOG_DATA) public data: TaskFormData | null
  ) {
    this.isEditMode = !!data?.task?.id;
    
    this.taskForm = this.fb.group({
      title: ['', [Validators.required, Validators.maxLength(200)]],
      description: ['', Validators.maxLength(1000)],
      assignedTo: [''],
      dueDate: [''],
      priority: [TaskPriority.MEDIUM, Validators.required]
    });
  }

  ngOnInit(): void {
    this.loadUsers();
    
    if (this.isEditMode && this.data?.task) {
      this.taskForm.patchValue({
        title: this.data.task.title,
        description: this.data.task.description || '',
        assignedTo: this.data.task.assignedTo || '',
        dueDate: this.data.task.dueDate?.slice(0, 10) || '',
        priority: this.data.task.priority
      });
    } else if (this.data?.dueDate) {
      this.taskForm.patchValue({ dueDate: this.data.dueDate.slice(0, 10) });
    }
  }

  loadUsers(): void {
    this.team.members().subscribe({
      next: members => {
        this.users = members.filter(canFollowDossiers).map(m => ({ id: m.userId, name: m.name }));
        // Tâche d'un membre parti : son nom reste affiché au lieu d'un choix vide.
        const task = this.data?.task;
        if (task?.assignedTo && !this.users.some(u => u.id === task.assignedTo)) {
          this.users = [...this.users, { id: task.assignedTo, name: task.assignedToName || 'Ancien membre' }];
        }
        this.cdr.markForCheck();
      },
      error: () => { this.error = 'La liste de l’équipe n’a pas pu être chargée.'; this.cdr.markForCheck(); }
    });
  }

  /** Le jour choisi, avec l'heure déjà connue de la tâche ou de la case cliquée. */
  private dueDate(day: string): string | undefined {
    if (!day) return undefined;
    const known = this.data?.task?.dueDate ?? this.data?.dueDate;
    return `${day}T${known?.slice(11, 19) || DEFAULT_TIME}`;
  }

  onSubmit(): void {
    if (!this.taskForm.valid || this.loading) return;
    this.loading = true;
    this.error = '';
    const v = this.taskForm.value;
    const dueDate = this.dueDate(v.dueDate);
    const editing = this.isEditMode ? this.data?.task : undefined;
    const save = editing
      ? this.taskApiService.update(editing.id, {
          title: v.title, description: v.description ?? '', assignedTo: v.assignedTo ?? '',
          dueDate, clearDueDate: !dueDate, priority: v.priority
        })
      : this.taskApiService.create({
          title: v.title, description: v.description || undefined, assignedTo: v.assignedTo || undefined,
          dueDate, priority: v.priority, dossierId: this.data?.dossierId
        });
    save.subscribe({
      next: task => this.dialogRef.close(task),
      error: err => {
        this.loading = false;
        this.error = serverText(err?.error?.detail, 'La tâche n’a pas été enregistrée. Vérifiez les champs et réessayez.');
        this.cdr.markForCheck();
      }
    });
  }

  onCancel(): void {
    this.dialogRef.close();
  }

  get titleError(): string {
    const control = this.taskForm.get('title');
    if (control?.hasError('required')) {
      return 'Le titre est requis';
    }
    if (control?.hasError('maxlength')) {
      return 'Le titre est trop long (max 200)';
    }
    return '';
  }

  get descriptionError(): string {
    const control = this.taskForm.get('description');
    if (control?.hasError('maxlength')) {
      return 'La description est trop longue (max 1000)';
    }
    return '';
  }
}
