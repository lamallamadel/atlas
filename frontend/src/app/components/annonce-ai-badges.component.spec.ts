import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import {
  AnnonceAiBadgesComponent,
  AnnonceAiFields,
  computeAiAlertBadges,
} from './annonce-ai-badges.component';

describe('computeAiAlertBadges', () => {
  it('ne signale rien pour une annonce saine ou non analysée', () => {
    expect(computeAiAlertBadges({})).toEqual([]);
    expect(computeAiAlertBadges({ fraudStatut: 'SAIN', fraudScore: 0 })).toEqual([]);
  });

  it('signale une fraude suspecte avec ses alertes dans l’infobulle', () => {
    const badges = computeAiAlertBadges({
      fraudStatut: 'SUSPECT',
      fraudScore: 35,
      fraudAlertes: ['Prix/m² très bas', 'Vendeur sans historique'],
    });
    expect(badges).toHaveLength(1);
    expect(badges[0]).toMatchObject({ kind: 'fraud', status: 'warning', label: 'Suspecte, 35 sur 100' });
    expect(badges[0].tooltip).toContain('35/100');
    expect(badges[0].tooltip).toContain('Vendeur sans historique');
  });

  it('signale une fraude probable en erreur', () => {
    const [badge] = computeAiAlertBadges({ fraudStatut: 'FRAUDULEUX', fraudScore: 80 });
    expect(badge).toMatchObject({ status: 'error', label: 'Fraude probable, 80 sur 100' });
  });

  it('signale un doublon avec l’annonce d’origine et la similarité', () => {
    const [badge] = computeAiAlertBadges({
      duplicateStatut: 'DOUBLON_CERTAIN',
      duplicateOfId: 42,
      duplicateSimilarity: 96.4,
    });
    expect(badge).toMatchObject({ kind: 'duplicate', status: 'error', label: 'Doublon, 96 %' });
    expect(badge.tooltip).toBe("Ressemble à l'annonce #42 (96 % similaire)");
  });

  it('ignore un statut de doublon sans annonce liée', () => {
    expect(computeAiAlertBadges({ duplicateStatut: 'DOUBLON_PROBABLE' })).toEqual([]);
  });

  it('affiche fraude et doublon ensemble', () => {
    const badges = computeAiAlertBadges({
      fraudStatut: 'SUSPECT',
      duplicateStatut: 'DOUBLON_PROBABLE',
      duplicateOfId: 7,
    });
    expect(badges.map((b) => b.kind)).toEqual(['fraud', 'duplicate']);
  });
});

describe('AnnonceAiBadgesComponent', () => {
  let fixture: ComponentFixture<AnnonceAiBadgesComponent>;

  function render(annonce: AnnonceAiFields): HTMLElement {
    fixture.componentRef.setInput('annonce', annonce);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AnnonceAiBadgesComponent],
      providers: [provideRouter([])],
    }).compileComponents();
    fixture = TestBed.createComponent(AnnonceAiBadgesComponent);
  });

  it('rien pour une annonce saine', () => {
    const el = render({ fraudStatut: 'SAIN' });
    expect(el.querySelector('[data-testid="annonce-ai-badges"]')).toBeNull();
  });

  it('badges de risque', () => {
    const el = render({ fraudStatut: 'FRAUDULEUX', duplicateStatut: 'DOUBLON_CERTAIN', duplicateOfId: 3 });
    const text = el.querySelector('[data-testid="annonce-ai-badges"]')?.textContent ?? '';
    expect(text).toContain('Fraude probable');
    expect(text).toContain('Doublon');
  });
});
