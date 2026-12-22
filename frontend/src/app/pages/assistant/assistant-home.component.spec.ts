import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AssistantHomeComponent } from './assistant-home.component';
import { AssistantApiService } from '../../services/assistant-api.service';
import { AccountApiService } from '../../services/account-api.service';
import { AssistantService } from '../../services/assistant.service';

const skill = (code: string, enabled = true) => ({
  code, label: `Compétence ${code}`, description: 'd', prompt: `Question ${code}`, icon: 'sun', enabled, managersOnly: false,
});

describe('AssistantHomeComponent', () => {
  let fixture: ComponentFixture<AssistantHomeComponent>;
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let service: AssistantService;
  const el = () => fixture.nativeElement as HTMLElement;

  async function render(): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [AssistantHomeComponent],
      providers: [
        provideRouter([]),
        { provide: AssistantApiService, useValue: api },
        { provide: AccountApiService, useValue: { me: () => of({ firstName: 'Nadia' }) } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(AssistantHomeComponent);
    service = TestBed.inject(AssistantService);
    fixture.detectChanges();
  }

  beforeEach(() => {
    api = {
      skills: vi.fn().mockReturnValue(of([skill('A'), skill('B', false)])),
      today: vi.fn().mockReturnValue(of([{ kind: 'RELANCES', icon: 'clock', count: 2, title: '2 relances en retard', detail: 'Karim et Sara attendent.', action: 'Rédiger les relances', prompt: 'Mes relances ?' }])),
      list: vi.fn().mockReturnValue(of([{ id: 4, title: 'Relance Karim', updatedAt: '' }])),
      usage: vi.fn().mockReturnValue(of({ used: 12, limit: null })),
    };
  });

  it('salue la personne et ne montre que les compétences actives', async () => {
    await render();
    expect(el().querySelector('h1')?.textContent).toContain('Nadia');
    expect(el().textContent).toContain('Compétence A');
    expect(el().textContent).not.toContain('Compétence B');
    expect(el().textContent).toContain('Messages de l’agence ce mois : 12.');
  });

  it('une carte du jour, une compétence ou la saisie ouvrent le panneau et envoient la question', async () => {
    await render();
    const open = vi.spyOn(service, 'openPanel');
    const btn = [...el().querySelectorAll('button')].find((b) => b.textContent?.includes('Rédiger les relances'))!;
    btn.click();
    expect(open).toHaveBeenLastCalledWith('Mes relances ?', true);
    (el().querySelector('.home-skill') as HTMLButtonElement).click();
    expect(open).toHaveBeenLastCalledWith('Question A', true);
    fixture.componentInstance.question = '  Qui relancer ?  ';
    fixture.componentInstance.ask(fixture.componentInstance.question);
    expect(open).toHaveBeenLastCalledWith('Qui relancer ?', true);
  });

  it('dit quand il n’y a rien à traiter, ou quand la lecture échoue', async () => {
    api['today'].mockReturnValue(of([]));
    await render();
    expect(el().textContent).toContain('Rien en retard');
    TestBed.resetTestingModule();
    api['today'].mockReturnValue(throwError(() => new Error('x')));
    await render();
    expect(el().textContent).toContain('Impossible de lire vos dossiers');
  });

  it('rouvre une conversation récente dans le panneau', async () => {
    await render();
    const reopen = vi.spyOn(service, 'openConversation');
    ([...el().querySelectorAll('button')].find((b) => b.textContent?.includes('Relance Karim')) as HTMLButtonElement).click();
    expect(reopen).toHaveBeenCalledWith(4);
  });
});
