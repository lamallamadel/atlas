import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AssistantSchedulesComponent } from './assistant-schedules.component';
import { AssistantApiService, AssistantSchedule } from '../../services/assistant-api.service';
import { AssistantService } from '../../services/assistant.service';

const brief: AssistantSchedule = {
  kind: 'BRIEF', label: 'Brief du matin', description: 'd', when: 'En semaine à 8 h 00',
  enabled: true, email: true, whatsapp: false, available: true, lastRunAt: '2026-12-22T08:00:00', lastConversationId: 9,
};
const visits: AssistantSchedule = { ...brief, kind: 'VISITES', label: 'Préparer mes visites', enabled: false, lastConversationId: null };

describe('AssistantSchedulesComponent', () => {
  let fixture: ComponentFixture<AssistantSchedulesComponent>;
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let service: AssistantService;
  const el = () => fixture.nativeElement as HTMLElement;

  async function render(): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [AssistantSchedulesComponent],
      providers: [provideRouter([]), { provide: AssistantApiService, useValue: api }],
    }).compileComponents();
    fixture = TestBed.createComponent(AssistantSchedulesComponent);
    service = TestBed.inject(AssistantService);
    fixture.detectChanges();
  }

  beforeEach(() => {
    api = {
      schedules: vi.fn().mockReturnValue(of([brief, visits])),
      setSchedule: vi.fn().mockReturnValue(of({ ...visits, enabled: true })),
      runSchedule: vi.fn().mockReturnValue(of({ conversationId: 12, title: 'Brief', message: 'Page prête dans vos conversations.' })),
      whatsapp: vi.fn().mockReturnValue(of({ agencyReady: true, agencyNumber: '+212 5 22 00 00 00', linked: false, phone: null, codePending: false, templateStatus: null, canPrepareTemplate: false })),
      get: vi.fn().mockReturnValue(of({ id: 9, title: 'Brief du lundi 21 décembre', messages: [{ role: 'ASSISTANT', content: '**À relancer**\n- [Karim](/pro/dossiers/3) : 5 jours' }] })),
    };
  });

  it('montre chaque tâche, son heure, et le dernier brief avec ses liens', async () => {
    await render();
    expect(el().textContent).toContain('En semaine à 8 h 00');
    expect(el().querySelector('.sched-preview__title')?.textContent).toContain('Brief du lundi 21 décembre');
    expect(el().querySelector('.sched-preview__text a')?.getAttribute('href')).toBe('/pro/dossiers/3');
    expect(el().textContent).toContain('Recevoir aussi par e-mail');
  });

  it('active une tâche et garde l’e-mail choisi', async () => {
    await render();
    fixture.componentInstance.save(visits, true, true);
    expect(api['setSchedule']).toHaveBeenCalledWith('VISITES', true, true, undefined);
    expect(fixture.componentInstance.schedules()[1].enabled).toBe(true);
  });

  it('« Recevoir maintenant » ouvre la page dans le panneau', async () => {
    await render();
    const open = vi.spyOn(service, 'openConversation');
    fixture.componentInstance.runNow(brief);
    fixture.detectChanges();
    expect(open).toHaveBeenCalledWith(12);
    expect(el().querySelector('[role="status"]')?.textContent).toContain('Page prête');
  });

  it('dit quand une compétence coupée bloque la tâche, et quand l’enregistrement échoue', async () => {
    api['schedules'].mockReturnValue(of([{ ...visits, available: false }]));
    api['setSchedule'].mockReturnValue(throwError(() => new Error('x')));
    await render();
    expect(el().textContent).toContain('Compétence coupée par l’administrateur');
    fixture.componentInstance.save(visits, true, true);
    fixture.detectChanges();
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('n’a pas pu être enregistrée');
  });

  it('la case WhatsApp attend un numéro relié, puis part avec la tâche', async () => {
    await render();
    const box = () => Array.from(el().querySelectorAll<HTMLLabelElement>('label.sched-email')).find((l) => l.textContent?.includes('WhatsApp'))!;
    expect(box().querySelector('input')!.disabled).toBe(true);
    expect(box().textContent).toContain('reliez d’abord votre WhatsApp');

    fixture.componentInstance.whatsappLinked.set(true);
    fixture.detectChanges();
    box().querySelector('input')!.click();
    expect(api['setSchedule']).toHaveBeenCalledWith('BRIEF', true, true, true);
  });
});
