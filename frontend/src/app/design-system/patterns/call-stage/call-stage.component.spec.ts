import { TestBed } from '@angular/core/testing';
import { CallStageComponent } from './call-stage.component';

describe('CallStageComponent', () => {
  function create(inputs: Record<string, unknown> = {}) {
    const fixture = TestBed.createComponent(CallStageComponent);
    for (const [k, v] of Object.entries({ title: 'Point d’équipe', ...inputs })) fixture.componentRef.setInput(k, v);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const get = (name: string) => el.querySelector('.ds-call-stage__' + name) as HTMLElement;
    return { fixture, el, get };
  }

  it('reste sombre et nomme la salle, les participants et les commandes', () => {
    const { el } = create();
    const section = el.querySelector('section') as HTMLElement;
    expect(section.dataset['theme']).toBe('dark');
    expect(section.getAttribute('aria-label')).toBe('Point d’équipe');
    expect(el.querySelector('[role="list"]')?.getAttribute('aria-label')).toBe('Participants');
    expect(el.querySelector('[role="group"]')?.getAttribute('aria-label')).toBe('Commandes de la réunion');
  });

  it.each([[0, 1], [1, 1], [2, 2], [4, 2], [6, 3], [30, 6]])('%i vignettes : %i colonnes', (count, columns) => {
    expect(create({ count }).fixture.componentInstance.columns).toBe(columns);
  });

  it('montre le partage et rend les vignettes défilables au clavier', () => {
    const { fixture, get } = create();
    expect(get('shared').hidden).toBe(true);
    expect(get('tiles').hasAttribute('tabindex')).toBe(false);
    fixture.componentRef.setInput('sharing', true);
    fixture.detectChanges();
    expect(get('shared').hidden).toBe(false);
    expect(get('tiles').getAttribute('tabindex')).toBe('0');
  });

  it('ouvre le panneau', () => {
    expect(create().get('panel').hidden).toBe(true);
    expect(create({ panelOpen: true }).get('panel').hidden).toBe(false);
  });
});
