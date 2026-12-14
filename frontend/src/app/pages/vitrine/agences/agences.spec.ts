import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AgencesComponent } from './agences.component';
import { VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';
import { SHOW_CAPTURE_PLACEHOLDERS } from '../shared/product-captures.component';

describe('Vitrine — agences', () => {
  function render(trial: boolean) {
    TestBed.configureTestingModule({
      imports: [AgencesComponent],
      providers: [
        provideRouter([]),
        { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: trial },
        { provide: SHOW_CAPTURE_PLACEHOLDERS, useValue: false },
      ],
    });
    const fixture = TestBed.createComponent(AgencesComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('parle bénéfices et montre le bandeau « Fait pour le Maroc », sans promesse excessive', () => {
    const text = render(false).textContent ?? '';
    expect(text).toContain('Des mandats en plus');
    expect(text).toContain('Fait pour le Maroc');
    expect(text).not.toMatch(/décuplez|synchronis/i);
  });

  it('suit le réglage de l’essai libre-service', () => {
    expect(render(false).querySelector('a[href="/signup"]')).toBeNull();
    TestBed.resetTestingModule();
    expect(render(true).querySelector('a[href="/signup"]')?.textContent).toContain('Essayer 14 jours');
  });
});
