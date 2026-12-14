import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { VitrineHomeComponent } from './vitrine-home.component';
import { PortailService } from '../../../services/portail.service';
import { VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';
import { SHOW_CAPTURE_PLACEHOLDERS } from '../shared/product-captures.component';

describe('Vitrine — accueil', () => {
  function render(trial: boolean, placeholders = false) {
    TestBed.configureTestingModule({
      imports: [VitrineHomeComponent],
      providers: [
        provideRouter([]),
        { provide: PortailService, useValue: { getOverview: () => of({ listings: 0, verifiedAgencies: 0 }) } },
        { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: trial },
        { provide: SHOW_CAPTURE_PLACEHOLDERS, useValue: placeholders },
      ],
    });
    const fixture = TestBed.createComponent(VitrineHomeComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('affiche le titre orienté résultat et les atouts marocains', () => {
    const el = render(false);
    expect(el.querySelector('h1')?.textContent).toContain('Plus de mandats, moins de leads perdus');
    const text = el.textContent ?? '';
    for (const t of ['Fait pour le Maroc', 'WhatsApp officiel', 'Flux Mubawab et Avito', 'Bourse aux mandats', 'Facture en dirhams']) {
      expect(text).toContain(t);
    }
    // Mubawab / Avito : un flux, jamais une synchronisation.
    expect(text).not.toMatch(/synchronis/i);
  });

  it('essai fermé (avant le lancement) : aucun lien vers l’inscription, la démo reste le seul accès', () => {
    const el = render(false);
    expect(el.querySelector('a[href="/signup"]')).toBeNull();
    expect(el.querySelector('a[href="/biz/demo"]')?.textContent).toContain('Demander une démo');
  });

  it('essai ouvert (au lancement) : « Essayer 14 jours » mène à l’inscription, la démo en second', () => {
    const el = render(true);
    const trial = el.querySelector('.vz-hero-actions a[href="/signup"]');
    expect(trial?.textContent).toContain('Essayer 14 jours');
    expect(el.querySelector('.vz-hero-actions a[href="/biz/demo"]')).not.toBeNull();
  });

  it('ne montre aucune capture tant qu’aucune n’est prête, sauf en développement', () => {
    expect(render(false, false).querySelector('.vz-captures')).toBeNull();
    TestBed.resetTestingModule();
    const dev = render(false, true);
    expect(dev.querySelectorAll('.vz-capture').length).toBe(4);
    expect(dev.textContent).toContain('Capture à venir');
  });
});
