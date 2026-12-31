import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { DossierStatus, type DossierResponse, type DossierSummary } from '../services/dossier-api.service';
import { MobileDossierCardComponent } from './mobile-dossier-card.component';

const dossier = (over: Partial<DossierResponse> = {}): DossierResponse =>
  ({ id: 1, leadName: 'Nadia Idrissi', leadPhone: '+212600000101', status: DossierStatus.NEW, caseType: 'CRM_LEAD_BUY', updatedAt: '2024-01-02T10:00:00', ...over }) as DossierResponse;

const summary = (over: Partial<DossierSummary> = {}): DossierSummary => ({ id: 1, caseType: 'CRM_LEAD_BUY', subject: null, amount: null, next: null, ...over });

describe('MobileDossierCardComponent : résumé par type (SF-03 EX-CRM-051)', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [MobileDossierCardComponent] }));

  const lines = (d: DossierResponse, s?: DossierSummary) => {
    const fixture = TestBed.createComponent(MobileDossierCardComponent);
    fixture.componentRef.setInput('dossier', d);
    fixture.componentRef.setInput('summary', s);
    fixture.detectChanges();
    const text = (e: Element | null) => e!.textContent!.replace(/\s+/g, ' ').trim();
    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.card-summary > div'))
      .map(r => [text(r.querySelector('dt')), text(r.querySelector('dd'))]);
    return { rows, late: (fixture.nativeElement as HTMLElement).querySelector('.card-summary__late') !== null };
  };

  it('un acquéreur : sa recherche, son budget maximum et sa prochaine action, en toutes lettres', () => {
    const { rows, late } = lines(dossier(), summary({
      subject: { kind: 'SEARCH', title: null, categories: ['APARTMENT'], surface: 90, rooms: 3, bedrooms: null, cities: ['Tanger'], districts: ['Malabata'] },
      amount: { value: 2400000, currency: null, kind: 'BUDGET_MAX' },
      next: { kind: 'TASK', id: 7, title: 'Rappeler le client', place: null, at: '2020-03-04T00:00:00', late: true },
    }));
    expect(rows.map(r => r[0])).toEqual(['Recherche', 'Budget maximum', 'Prochaine action']);
    expect(rows[0][1]).toBe('Appartement · 3 pièces min. · 90 m² min. Malabata · Tanger');
    expect(rows[1][1]).toMatch(/^2\s400\s000 MAD$/);
    expect(rows[2][1]).toBe('Rappeler le client · En retard · 4 mars 2020');
    expect(late).toBe(true);
  });

  it('un bailleur : le bien confié et le loyer demandé par mois', () => {
    const { rows, late } = lines(dossier({ caseType: 'CRM_MANDATE_RENT' }), summary({
      caseType: 'CRM_MANDATE_RENT',
      subject: { kind: 'PROPERTY', title: 'Studio meublé', categories: ['STUDIO'], surface: 38, rooms: 1, bedrooms: null, cities: ['Tanger'], districts: ['Centre'] },
      amount: { value: 6500, currency: 'MAD', kind: 'ASKED_RENT' },
    }));
    expect(rows.map(r => r[0])).toEqual(['Bien confié', 'Loyer demandé par mois', 'Prochaine action']);
    expect(rows[2][1]).toBe('Aucune action prévue');
    expect(late).toBe(false);
  });

  it('un prospect sans rien de connu ne garde que la prochaine action ; un dossier clos le dit', () => {
    expect(lines(dossier({ caseType: 'CRM_LEAD', status: DossierStatus.LOST }), summary({ caseType: 'CRM_LEAD' })).rows)
      .toEqual([['Prochaine action', 'Dossier clôturé']]);
  });

  it('tant que le résumé n’est pas arrivé, la carte reste celle d’avant', () => {
    expect(lines(dossier()).rows).toEqual([]);
  });
});
