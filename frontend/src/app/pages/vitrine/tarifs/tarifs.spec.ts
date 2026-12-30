import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TarifsComponent } from './tarifs.component';
import { VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';

describe('Vitrine — tarifs', () => {
  function render(trial = false) {
    TestBed.configureTestingModule({
      imports: [TarifsComponent],
      providers: [provideRouter([]), { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: trial }],
    });
    const fixture = TestBed.createComponent(TarifsComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('montre quatre niveaux par utilisateur, chacun avec ce qu’il ajoute au précédent', () => {
    const el = render().nativeElement as HTMLElement;
    const cards = Array.from(el.querySelectorAll('.at-pricing-card'));
    expect(cards.length).toBe(4);
    expect(cards.map(c => c.querySelector('.at-pricing-plan-name')?.textContent?.trim())).toEqual(['Essentiel', 'Agence', 'Premium', 'Réseau']);
    for (const c of cards) {
      expect(c.textContent).toContain('HT par utilisateur et par mois');
    }
    expect(cards[0].textContent).toContain('Bourse aux mandats');
    expect(cards[0].textContent).toContain('50 messages WhatsApp par utilisateur et par mois');
    expect(cards[2].textContent).toContain('Tout Agence, plus :');
    const text = el.textContent ?? '';
    expect(text).not.toMatch(/utilisateurs inclus|(^|[^\d])99 MAD/);
    expect(text).not.toMatch(/Le plus choisi|Annonces illimitées|en un clic/);
    expect(text).toContain('Aucune commission sur vos ventes');
  });

  it('affiche le prix fondateur : moitié prix les 12 premiers mois, réservé aux 20 premières agences', () => {
    const fixture = render();
    const el = fixture.nativeElement as HTMLElement;
    const nbsp = (t: string | null | undefined) => (t ?? '').replace(/\u00a0/g, ' ');
    expect(el.querySelector('.tf-founder-banner')?.textContent).toContain('Prix fondateur');
    expect(el.querySelector('.tf-founder-banner')?.textContent).toContain('20 premières agences');
    const agence = Array.from(el.querySelectorAll('.at-pricing-card'))[1];
    // 189 MAD par utilisateur, moitié prix au centime comme sur la facture.
    expect(nbsp(agence.querySelector('.at-pricing-price')?.textContent)).toContain('94,50');
    expect(nbsp(agence.querySelector('.tf-founder-note s')?.textContent)).toContain('189');

    fixture.componentInstance.annual = true;
    fixture.detectChanges();
    expect(nbsp(agence.querySelector('.at-pricing-price')?.textContent)).toContain('75,50');
    expect(nbsp(agence.querySelector('.tf-founder-note s')?.textContent)).toContain('151');
    expect(el.textContent).toContain('Comment fonctionne le prix fondateur ?');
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
    expect(table!.textContent).toContain('Export des leads');
    expect(table!.textContent).toContain('Accès API et webhooks');
    expect(table!.textContent).toContain('Messages WhatsApp inclus, par utilisateur et par mois');
    expect(table!.textContent).not.toMatch(/Mubawab|darija/);
    // Une ligne d'un niveau supérieur : absente en Essentiel, présente ensuite.
    const row = Array.from(table!.querySelectorAll('tbody tr')).find(r => r.querySelector('th')?.textContent?.trim() === 'Gagnés / perdus')!;
    expect(Array.from(row.querySelectorAll('td')).map(td => td.textContent?.trim())).toEqual(['—', '✓', '✓', '✓']);
  });

  it('avant le lancement, les cartes mènent à la démo : aucun lien vers l’inscription', () => {
    const el = render(false).nativeElement as HTMLElement;
    const ctas = Array.from(el.querySelectorAll('.at-pricing-card a.at-btn'));
    expect(ctas.length).toBe(4);
    for (const a of ctas) {
      expect(a.getAttribute('href')).toBe('/biz/demo');
      expect(a.textContent).toContain('Demander une démo');
    }
    expect(el.querySelector('a[href="/signup"]')).toBeNull();
  });

  it('au lancement, « Essayer 14 jours » mène à l’inscription, avec la démo en second', () => {
    const el = render(true).nativeElement as HTMLElement;
    const ctas = Array.from(el.querySelectorAll('.at-pricing-card a.at-btn'));
    for (const a of ctas) {
      expect(a.getAttribute('href')).toBe('/signup');
      expect(a.textContent).toContain('Essayer 14 jours');
    }
    expect(el.querySelectorAll('.at-pricing-card a.tf-demo-link').length).toBe(4);
  });

  it('répond aux questions d’achat : données, départ, migration, aide', () => {
    const text = (render().nativeElement as HTMLElement).textContent ?? '';
    for (const q of ['Où sont mes données', 'Puis-je récupérer mes données et partir', 'Comment passer de mon outil actuel', 'Qui m\'aide si je bloque']) {
      expect(text).toContain(q);
    }
    // Import des annonces (vague 3) : la FAQ le dit, et renvoie le reste à un échange.
    expect(text).toContain('vos annonces avec leurs propriétaires depuis Excel ou CSV');
    expect(text).not.toContain('L\'import des annonces n\'existe pas encore');
  });
});
