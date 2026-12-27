import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TaskCardComponent } from './task-card.component';
import { TaskPriority, TaskStatus } from '../services/task-api.service';

describe('TaskCardComponent', () => {
  let component: TaskCardComponent;
  let fixture: ComponentFixture<TaskCardComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
    imports: [
        NoopAnimationsModule,
        TaskCardComponent
    ]
})
    .compileComponents();

    fixture = TestBed.createComponent(TaskCardComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('task', {
      id: 1,
      title: 'Test Task',
      priority: TaskPriority.MEDIUM,
      status: TaskStatus.PENDING,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    });
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('range « Supprimer » dans un menu et ne dit plus « Aujourd’hui » d’une tâche finie', () => {
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).not.toContain('Supprimer');
    const deleted = vi.fn();
    component.taskDeleted.subscribe(deleted);
    el.querySelector<HTMLButtonElement>('button[aria-label="Autres actions : Test Task"]')!.click();
    fixture.detectChanges();
    const item = [...document.querySelectorAll<HTMLButtonElement>('.task-menu button')].find(b => b.textContent?.includes('Supprimer'))!;
    item.click();
    expect(deleted).toHaveBeenCalledWith(1);
    expect(component.menuOpen()).toBe(false);

    fixture.componentRef.setInput('task', { ...component.task(), status: TaskStatus.COMPLETED, dueDate: new Date().toISOString() });
    expect(component.dueDateLabel).toMatch(/^Échéance : /);
  });

  it('compte les échéances en jours du calendrier', () => {
    const at = (days: number, hour: number) => {
      const d = new Date();
      return new Date(d.getFullYear(), d.getMonth(), d.getDate() + days, hour, 59).toISOString();
    };
    const label = (dueDate: string) => {
      fixture.componentRef.setInput('task', { ...component.task(), status: TaskStatus.PENDING, dueDate });
      return component.dueDateLabel;
    };
    expect(label(at(0, 23))).toBe("Aujourd'hui");
    expect(label(at(1, 0))).toBe('Demain');
    expect(label(at(1, 23))).toBe('Demain');
    expect(label(at(2, 0))).toBe('Dans 2 jours');
    expect(label(at(-1, 23))).toBe('En retard de 1 jour');
  });
});
