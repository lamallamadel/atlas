import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AssistantSkillsComponent } from './assistant-skills.component';
import { AssistantApiService } from '../../services/assistant-api.service';
import { AuthService } from '../../services/auth.service';

const skills = [
  { code: 'MES_RELANCES', label: 'Mes relances', description: 'd', prompt: 'p', icon: 'clock', enabled: true, managersOnly: false },
  { code: 'SEMAINE_EN_CHIFFRES', label: 'Ma semaine en chiffres', description: 'd', prompt: 'p', icon: 'chart', enabled: false, managersOnly: true },
];

describe('AssistantSkillsComponent', () => {
  let fixture: ComponentFixture<AssistantSkillsComponent>;
  let api: Record<string, ReturnType<typeof vi.fn>>;
  const el = () => fixture.nativeElement as HTMLElement;

  async function render(role: string): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [AssistantSkillsComponent],
      providers: [
        provideRouter([]),
        { provide: AssistantApiService, useValue: api },
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(AssistantSkillsComponent);
    fixture.detectChanges();
  }

  beforeEach(() => {
    api = {
      skills: vi.fn().mockReturnValue(of(skills)),
      setSkill: vi.fn().mockReturnValue(of({ ...skills[1], enabled: true })),
      usage: vi.fn().mockReturnValue(of({ used: 214, limit: 1000 })),
      settings: vi.fn().mockReturnValue(of({ suggestions: 'SANS_IA', editable: false })),
      setSuggestions: vi.fn().mockReturnValue(of({ suggestions: 'CLAUDE', editable: true })),
    };
  });

  it('l’administrateur a un interrupteur par compétence et en active une', async () => {
    await render('ADMIN');
    expect(el().querySelectorAll('ds-switch').length).toBe(2);
    fixture.componentInstance.toggle(skills[1], true);
    fixture.detectChanges();
    expect(api['setSkill']).toHaveBeenCalledWith('SEMAINE_EN_CHIFFRES', true);
    expect(fixture.componentInstance.skills()[1].enabled).toBe(true);
    expect(el().textContent).toContain('214 sur 1000');
  });

  it('un agent voit l’état sans pouvoir le changer', async () => {
    await render('AGENT');
    expect(el().querySelectorAll('ds-switch').length).toBe(0);
    expect(el().textContent).toContain('Active');
    expect(el().textContent).toContain('Coupée');
    expect(el().textContent).toContain('Seul l’administrateur');
  });

  it('un refus est dit et la compétence garde son état', async () => {
    api['setSkill'].mockReturnValue(throwError(() => new Error('403')));
    await render('ADMIN');
    fixture.componentInstance.toggle(skills[0], false);
    fixture.detectChanges();
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('n’a pas pu être coupée');
    expect(fixture.componentInstance.skills()[0].enabled).toBe(true);
  });

  it('l’administrateur choisit la source de la suggestion au Tab', async () => {
    api['settings'].mockReturnValue(of({ suggestions: 'SANS_IA', editable: true }));
    await render('ADMIN');
    const radios = Array.from(el().querySelectorAll<HTMLInputElement>('input[name="tab-mode"]'));
    expect(radios.map((r) => r.checked)).toEqual([true, false, false]);
    radios[1].click();
    fixture.detectChanges();
    expect(api['setSuggestions']).toHaveBeenCalledWith('CLAUDE');
    expect(el().querySelector<HTMLFieldSetElement>('fieldset.tab-mode')!.disabled).toBe(false);
  });

  it('un agent voit le réglage sans pouvoir le changer', async () => {
    await render('AGENT');
    expect(el().querySelector<HTMLFieldSetElement>('fieldset.tab-mode')!.disabled).toBe(true);
    expect(el().textContent).toContain('Seul l’administrateur de l’agence choisit ce réglage.');
  });

  it('un refus remet le choix enregistré et le dit', async () => {
    api['settings'].mockReturnValue(of({ suggestions: 'SANS_IA', editable: true }));
    api['setSuggestions'].mockReturnValue(throwError(() => new Error('x')));
    await render('ADMIN');
    el().querySelectorAll<HTMLInputElement>('input[name="tab-mode"]')[2].click();
    fixture.detectChanges();
    expect(el().querySelectorAll<HTMLInputElement>('input[name="tab-mode"]')[0].checked).toBe(true);
    expect(el().textContent).toContain('n’a pas pu être enregistré');
  });
});
