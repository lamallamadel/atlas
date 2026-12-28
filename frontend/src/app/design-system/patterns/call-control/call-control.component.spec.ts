import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { CallControlComponent } from './call-control.component';

describe('CallControlComponent', () => {
  function create(inputs: Record<string, unknown>) {
    const fixture = TestBed.createComponent(CallControlComponent);
    for (const [k, v] of Object.entries({ icon: 'mic', label: 'Micro', ...inputs })) fixture.componentRef.setInput(k, v);
    fixture.detectChanges();
    return { fixture, button: (fixture.nativeElement as HTMLElement).querySelector('button') as HTMLButtonElement };
  }

  it('annonce l’état d’une bascule sans changer son libellé', () => {
    const { fixture, button } = create({ pressed: true });
    expect(button.getAttribute('aria-pressed')).toBe('true');
    fixture.componentRef.setInput('pressed', false);
    fixture.componentRef.setInput('tone', 'off');
    fixture.detectChanges();
    expect(button.getAttribute('aria-pressed')).toBe('false');
    expect(button.className).toContain('ds-call-control--off');
    expect(button.textContent?.trim()).toBe('Micro');
  });

  it('n’a pas d’état pour une simple action', () => {
    expect(create({ label: 'Quitter', tone: 'leave' }).button.hasAttribute('aria-pressed')).toBe(false);
  });

  it('marque une commande réservée à l’ordinateur', () => {
    expect((create({ desktopOnly: true }).fixture.nativeElement as HTMLElement).classList).toContain('desktop-only');
  });

  it('émet le clic, sauf désactivé', () => {
    const { fixture, button } = create({});
    const spy = vi.fn();
    fixture.componentInstance.dsClick.subscribe(spy);
    button.click();
    fixture.componentRef.setInput('disabled', true);
    fixture.detectChanges();
    button.click();
    expect(spy).toHaveBeenCalledTimes(1);
  });
});
