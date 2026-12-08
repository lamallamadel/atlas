import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PromoTeursComponent } from './promoteurs.component';

describe('Vitrine — promoteurs', () => {
  it('présente les fonctions promoteurs qui existent, avec un lien vers les programmes en ligne', () => {
    TestBed.configureTestingModule({ imports: [PromoTeursComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(PromoTeursComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const text = el.textContent ?? '';
    for (const f of ['Programmes et lots', 'Réservations suivies', 'Visite 3D', 'Simulateur de crédit', 'Réservation en ligne par l’acheteur', 'Statistiques par programme']) {
      expect(text).toContain(f);
    }
    expect(el.querySelector('a[href="/programmes"]')?.textContent).toContain('Voir les programmes en ligne');
    // Toujours rien d'inventé : pas de synchronisation automatique ni de paiement en ligne.
    expect(text).not.toMatch(/automatiquement les mises à jour|paiement en ligne/);
  });
});
