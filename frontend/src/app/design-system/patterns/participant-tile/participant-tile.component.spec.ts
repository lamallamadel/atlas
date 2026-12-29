import { TestBed } from '@angular/core/testing';
import { ParticipantTileComponent } from './participant-tile.component';

describe('ParticipantTileComponent', () => {
  function create(inputs: Record<string, unknown> = {}): HTMLElement {
    const fixture = TestBed.createComponent(ParticipantTileComponent);
    for (const [k, v] of Object.entries({ name: 'Omar Bennani', ...inputs })) fixture.componentRef.setInput(k, v);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }
  const signals = (el: HTMLElement) =>
    Array.from(el.querySelectorAll('svg[aria-label]')).map((s) => s.getAttribute('aria-label'));

  it('est un élément de liste, avec les initiales sans vidéo', () => {
    const el = create();
    expect(el.getAttribute('role')).toBe('listitem');
    expect(el.querySelector('.ds-avatar__initials')?.textContent).toBe('OB');
    expect(signals(el)).toEqual([]);
  });

  it('remplace les initiales par la vidéo', () => {
    const el = create({ video: true });
    expect(el.querySelector('ds-avatar')).toBeNull();
    expect((el.querySelector('.ds-participant-tile__video') as HTMLElement).hidden).toBe(false);
  });

  it('dit la parole et la main levée autrement que par la couleur', () => {
    expect(signals(create({ speaking: true, handRaised: true }))).toEqual(['Parle', 'Main levée']);
  });

  it('montre le micro coupé de préférence à la parole', () => {
    expect(signals(create({ speaking: true, muted: true }))).toEqual(['Micro coupé']);
  });

  it('affiche le libellé choisi', () => {
    expect(create({ label: 'Vous' }).querySelector('.ds-participant-tile__label')?.textContent).toBe('Vous');
  });
});
