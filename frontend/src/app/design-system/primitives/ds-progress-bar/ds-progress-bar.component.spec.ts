import { TestBed } from '@angular/core/testing';
import { DsProgressBarComponent } from './ds-progress-bar.component';

describe('DsProgressBarComponent', () => {
  it('nomme la barre, donne sa valeur, et sa teinte suit la variante quand elle change', () => {
    const fixture = TestBed.createComponent(DsProgressBarComponent);
    fixture.componentRef.setInput('label', 'Pièces reçues : 2 sur 3');
    fixture.componentRef.setInput('value', 67);
    fixture.detectChanges();
    const bar = (fixture.nativeElement as HTMLElement).querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-label')).toBe('Pièces reçues : 2 sur 3');
    expect(bar.getAttribute('aria-valuenow')).toBe('67');
    expect(bar.className).toBe('ds-progress ds-progress--primary');

    fixture.componentRef.setInput('variant', 'success');
    fixture.componentRef.setInput('value', 100);
    fixture.detectChanges();
    expect(bar.className).toBe('ds-progress ds-progress--success');
    expect(bar.getAttribute('aria-valuenow')).toBe('100');
  });
});
