import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PromoTeursComponent } from './promoteurs.component';

describe('Vitrine — promoteurs', () => {
  it('ne promet que ce que l’espace Pro sait faire', () => {
    TestBed.configureTestingModule({ imports: [PromoTeursComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(PromoTeursComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Programmes et lots');
    expect(text).toContain('Réservations suivies');
    // Absents de l'application : pas de promesse.
    expect(text).not.toMatch(/3D|Simulateur|simulateur|Analytics|en ligne depuis le portail|automatiquement les mises à jour/);
  });
});
