import { describe, expect, it } from 'vitest';
import type { DossierSummary, DossierSummaryNext } from '../services/dossier-api.service';
import { dossierType } from './dossier-types';
import {
  summaryAmount, summaryAmountNote, summaryMissingSubject, summaryNextLine, summaryNextTitle, summaryNextWhen, summaryPieces, summaryPlace, summaryPropertyFacts,
  summarySubject, summaryWhen,
} from './dossier-summary';

const summary = (over: Partial<DossierSummary> = {}): DossierSummary => ({ id: 1, caseType: 'CRM_LEAD_BUY', subject: null, amount: null, next: null, ...over });
const subject = (over: Partial<NonNullable<DossierSummary['subject']>>): DossierSummary['subject'] =>
  ({ kind: 'SEARCH', title: null, categories: [], surface: null, rooms: null, bedrooms: null, cities: [], districts: [], ...over });
const next = (over: Partial<DossierSummaryNext>): DossierSummaryNext => ({ kind: 'TASK', id: 1, title: null, place: null, at: null, late: false, ...over });

describe('dossier-summary (SF-03 EX-CRM-051)', () => {
  it('une recherche se dit par ses catégories et ses minimums, les secteurs en dessous', () => {
    const s = summary({ subject: subject({ categories: ['APARTMENT', 'HOUSE'], rooms: 3, bedrooms: 2, surface: 90, cities: ['Tanger'], districts: ['Malabata', 'Iberia'] }) });
    expect(summarySubject(s)).toBe('Appartement, Maison · 3 pièces min. · 90 m² min.');
    expect(summaryPlace(s)).toBe('Malabata, Iberia · Tanger');
    expect(summaryPropertyFacts(s)).toBe('');
  });

  it('sans nombre de pièces, la recherche donne les chambres ; une seule ne prend pas de pluriel', () => {
    expect(summarySubject(summary({ subject: subject({ bedrooms: 1 }) }))).toBe('1 chambre min.');
    expect(summarySubject(summary({ subject: subject({ rooms: 1 }) }))).toBe('1 pièce min.');
  });

  it('une recherche dont seuls les lieux sont connus se dit par eux, sans les répéter', () => {
    const s = summary({ subject: subject({ cities: ['Tanger'] }) });
    expect(summarySubject(s)).toBe('Tanger');
    expect(summaryPlace(s)).toBe('');
  });

  it('un bien confié se dit par son titre, son détail et son quartier à part', () => {
    const s = summary({ caseType: 'CRM_MANDATE_SALE',
      subject: subject({ kind: 'PROPERTY', title: 'Villa Cap Spartel', categories: ['HOUSE'], surface: 310, rooms: 7, cities: ['Tanger'], districts: ['Cap Spartel'] }) });
    expect(summarySubject(s)).toBe('Villa Cap Spartel');
    expect(summaryPropertyFacts(s)).toBe('Maison · 310 m² · 7 pièces');
    expect(summaryPlace(s)).toBe('Cap Spartel · Tanger');
  });

  it('un bien sans titre se dit par sa catégorie, sa surface et ses pièces', () => {
    const s = summary({ subject: subject({ kind: 'PROPERTY', categories: ['APARTMENT'], surface: 92, rooms: 4 }) });
    expect(summarySubject(s)).toBe('Appartement · 92 m² · 4 pièces');
    expect(summaryPropertyFacts(s)).toBe('');
  });

  it('sans résumé ou sans sujet, rien n’est affirmé', () => {
    for (const s of [undefined, null, summary()]) {
      expect([summarySubject(s), summaryPlace(s), summaryPropertyFacts(s), summaryAmount(s)]).toEqual(['', '', '', '']);
    }
  });

  it('le montant s’écrit comme un prix d’annonce, en dirhams quand la source n’a pas de devise', () => {
    expect(summaryAmount(summary({ amount: { value: 2400000, currency: null, kind: 'BUDGET_MAX' } }))).toMatch(/^2\s400\s000 MAD$/);
    expect(summaryAmount(summary({ amount: { value: 950, currency: 'EUR', kind: 'ASKED_RENT' } }))).toBe('950 €');
  });

  it('la date se lit par rapport à aujourd’hui ; une échéance à minuit n’a pas d’heure', () => {
    const now = new Date(2026, 11, 31, 10, 0);
    expect(summaryWhen(next({ at: '2026-12-31T14:30:00' }), now)).toBe('Aujourd’hui à 14:30');
    expect(summaryWhen(next({ at: '2027-01-01T09:00:00' }), now)).toBe('Demain à 09:00');
    expect(summaryWhen(next({ at: '2026-12-30T00:00:00' }), now)).toBe('Hier');
    expect(summaryWhen(next({ at: '2026-12-12T00:00:00' }), now)).toBe('12 déc.');
    expect(summaryWhen(next({ at: '2027-01-12T10:00:00' }), now)).toBe('12 janv. 2027 à 10:00');
    expect(summaryWhen(next({ at: null }), now)).toBe('');
    expect(summaryWhen(next({ at: 'pas une date' }), now)).toBe('');
    expect(summaryWhen(null, now)).toBe('');
  });

  it('la prochaine action nomme la tâche ou le rendez-vous et son lieu', () => {
    expect(summaryNextTitle(next({ title: 'Rappeler le client' }))).toBe('Rappeler le client');
    expect(summaryNextTitle(next({ title: null }))).toBe('Tâche');
    expect(summaryNextTitle(next({ kind: 'APPOINTMENT', place: 'Agence Malabata' }))).toBe('Rendez-vous · Agence Malabata');
    expect(summaryNextTitle(next({ kind: 'APPOINTMENT' }))).toBe('Rendez-vous');
    expect(summaryNextTitle(null)).toBe('');
  });

  it('le retard précède la date ; une tâche sans échéance le dit', () => {
    const now = new Date(2026, 11, 31, 10, 0);
    expect(summaryNextWhen(next({ at: '2026-12-30T00:00:00', late: true }), now)).toBe('En retard · Hier');
    expect(summaryNextWhen(next({ at: null }), now)).toBe('Sans échéance');
    expect(summaryNextWhen(undefined, now)).toBe('');
  });

  it('ce qui manque se dit selon la famille du type : un bien pour un mandat, une recherche sinon', () => {
    expect(summaryMissingSubject(dossierType('CRM_MANDATE_RENT'))).toBe('Bien à préciser');
    expect(summaryMissingSubject(dossierType('CRM_LEAD_BUY'))).toBe('Recherche à préciser');
    expect(summaryMissingSubject(dossierType('CRM_LEAD'))).toBe('Recherche à préciser');
  });

  it('à côté du montant : ce qu’il mesure quand les types sont mêlés, « par mois » pour un loyer', () => {
    expect(summaryAmountNote(dossierType('CRM_LEAD_BUY'), true)).toBe('Budget');
    expect(summaryAmountNote(dossierType('CRM_LEAD_BUY'), false)).toBe('');
    expect(summaryAmountNote(dossierType('CRM_MANDATE_RENT'), true)).toBe('Loyer demandé, par mois');
    expect(summaryAmountNote(dossierType('CRM_LEAD_RENT'), false)).toBe('par mois');
    expect(summaryAmountNote(dossierType('CRM_LEAD'), true)).toBe('');
  });

  it('la prochaine action tient en une ligne ; sans rien de prévu, le dossier le dit', () => {
    const now = new Date(2026, 11, 31, 10, 0);
    expect(summaryNextLine(next({ title: 'Rappeler le client', at: '2027-01-01T09:00:00' }), false, now)).toBe('Rappeler le client · Demain à 09:00');
    expect(summaryNextLine(next({ title: 'Relancer', at: '2026-12-30T00:00:00', late: true }), false, now)).toBe('Relancer · En retard · Hier');
    expect(summaryNextLine(null, false, now)).toBe('Aucune action prévue');
    expect(summaryNextLine(undefined, true, now)).toBe('Dossier clôturé');
  });

  it('pièces reçues (EX-CRM-062) : « 2 sur 4 », et rien pour un type qui n’en attend pas', () => {
    expect(summaryPieces(summary({ pieces: { received: 2, total: 4 } }))).toBe('2 sur 4');
    expect(summaryPieces(summary({ pieces: { received: 0, total: 3 } }))).toBe('0 sur 3');
    expect(summaryPieces(summary({ pieces: null }))).toBe('');
    expect(summaryPieces(summary())).toBe('');
    expect(summaryPieces(null)).toBe('');
  });
});
