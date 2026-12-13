import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TarifsComponent } from './tarifs.component';

describe('Vitrine — tarifs', () => {
  function render() {
    TestBed.configureTestingModule({ imports: [TarifsComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(TarifsComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('montre les mêmes fonctions sur chaque palier : seuls les utilisateurs changent', () => {
    const el = render().nativeElement as HTMLElement;
    const cards = Array.from(el.querySelectorAll('.at-pricing-card'));
    expect(cards.length).toBe(3);
    for (const c of cards) {
      expect(c.textContent).toContain('Toutes les fonctions incluses');
      expect(c.textContent).toContain('Bourse aux mandats');
    }
    const text = el.textContent ?? '';
    expect(text).not.toMatch(/Le plus choisi|Annonces illimitées|en un clic/);
    expect(text).toContain('Aucune commission sur vos ventes');
  });

  it('ouvre le tableau de toutes les fonctions', () => {
    const fixture = render();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.tf-compare-table')).toBeNull();
    const btn = Array.from(el.querySelectorAll('button')).find(b => b.textContent?.includes('Voir toutes les fonctions'));
    btn!.click();
    fixture.detectChanges();
    const table = el.querySelector('.tf-compare-table');
    expect(table).not.toBeNull();
    expect(table!.textContent).toContain('Accès API');
    expect(table!.textContent).not.toMatch(/Mubawab|darija/);
  });
});
