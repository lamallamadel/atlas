import type { AgencyRequest } from '../services/marketplace-api.service';
import { awaitsAnswer, closedReason, commissionText, dayAndHour, propertyPlace, propertyPrice, propertyTitle, requestTag, termsLabel } from './marketplace-view';

const request = (o: Partial<AgencyRequest> = {}) =>
  ({ id: 7, direct: false, objective: 'SALE', propertyType: 'Villa', city: 'Tanger', district: 'Achakar', surface: 280, rooms: 6, expectedPrice: 3900000, canPropose: true, cannotProposeReason: null, myProposal: null, invited: false, declined: false, answerBefore: null, ...o }) as AgencyRequest;
const plain = (s: string) => s.replace(/\s/g, ' ');

describe('marketplace-view', () => {
  it('names a property for sale or for rent, with what is known', () => {
    expect(propertyTitle(request())).toBe('Villa à vendre');
    expect(propertyTitle(request({ propertyType: null, objective: 'RENT' }))).toBe('Bien à louer');
    expect(propertyPlace(request())).toBe('Achakar, Tanger · 280 m² · 6 pièces');
    expect(propertyPlace(request({ district: null, surface: null, rooms: 1 }))).toBe('Tanger · 1 pièce');
    expect(plain(propertyPrice(request()))).toBe('3 900 000 MAD');
    expect(plain(propertyPrice(request({ objective: 'RENT', expectedPrice: 6500 })))).toBe('6 500 MAD par mois');
    expect(propertyPrice(request({ expectedPrice: null }))).toBe('Prix non indiqué');
  });

  it('writes the terms of a mandate', () => {
    expect(termsLabel({ mandateType: 'EXCLUSIVE', durationMonths: 3 })).toBe('Exclusif, 3 mois');
    expect(commissionText({ commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'BUYER' })).toBe('2,5 %, payée par l’acquéreur');
  });

  it('says what a request waits for', () => {
    const now = new Date('2026-12-17T09:00:00');
    expect(requestTag(request(), now).label).toBe('À proposer');
    expect(requestTag(request({ invited: true }), now).label).toBe('Vous invite');
    expect(requestTag(request({ direct: true, answerBefore: '2026-12-18T10:00:00' }), now).label).toBe('Répondre avant ven. 18 déc. à 10 h');
    expect(requestTag(request({ direct: true, answerBefore: '2026-12-16T10:00:00' }), now).label).toBe('À répondre');
    expect(requestTag(request({ canPropose: false, cannotProposeReason: 'REQUEST_FULL: cette demande a déjà reçu 5 propositions.' }), now).label).toBe('Complet');
    expect(requestTag(request({ canPropose: false, myProposal: { status: 'MPROP_SENT' } as never }), now).label).toBe('En attente');
  });

  it('a declined direct request no longer waits for an answer', () => {
    const declined = request({ direct: true, declined: true });
    expect(requestTag(declined).label).toBe('Déclinée');
    expect(awaitsAnswer(declined)).toBe(false);
    expect(awaitsAnswer(request({ direct: true }))).toBe(true);
  });

  it('writes the hour and the server reason plainly', () => {
    expect(dayAndHour('2026-12-18T10:30:00')).toBe('ven. 18 déc. à 10 h 30');
    expect(closedReason(request({ cannotProposeReason: 'REQUEST_FULL: cette demande a déjà reçu 5 propositions.' }))).toBe('Cette demande a déjà reçu 5 propositions.');
  });
});
