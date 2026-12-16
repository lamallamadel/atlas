import { buyersLabel, listingTodo, visitWhen } from './listing-todo';
import type { AnnonceResponse, ListingWork } from '../services/annonce-api.service';

const now = new Date(2026, 11, 16, 9, 0);
const annonce = (o: Partial<AnnonceResponse> = {}) => ({ id: 1, status: 'PUBLISHED', ...o }) as AnnonceResponse;
const work = (o: Partial<ListingWork> = {}): ListingWork => ({ annonceId: 1, buyers: 0, toNotify: 0, repliesToHandle: 0, ...o });

describe('listingTodo', () => {
  it('names the most urgent thing first', () => {
    const all = work({ repliesToHandle: 2, nextVisit: '2026-12-17T15:00:00', toNotify: 4 });
    expect(listingTodo(annonce({ toCheck: true, duplicateStatut: 'DOUBLON_CERTAIN', duplicateOfId: 7 }), all, now)).toBe('Comparer avec l’annonce n° 7');
    expect(listingTodo(annonce({ toCheck: true, fraudStatut: 'FRAUDULEUX' }), all, now)).toBe('Vérifier le prix et la surface');
    expect(listingTodo(annonce(), all, now)).toBe('2 réponses à traiter');
    expect(listingTodo(annonce(), { ...all, repliesToHandle: 0 }, now)).toBe('Visite demain à 15 h');
    expect(listingTodo(annonce(), work({ toNotify: 1 }), now)).toBe('1 acheteur à prévenir');
    expect(listingTodo(annonce(), work(), now)).toBe('Rien à faire');
  });

  it('says what keeps a draft offline, and does not ask to notify buyers of it', () => {
    expect(listingTodo(annonce({ status: 'DRAFT' as never }), work({ missing: 'Au moins 3 photos', toNotify: 3 }), now)).toBe('Manque : au moins 3 photos');
    expect(listingTodo(annonce({ status: 'DRAFT' as never }), work({ toNotify: 3 }), now)).toBe('Prête à publier');
    expect(listingTodo(annonce({ status: 'ARCHIVED' as never }), work({ toNotify: 3 }), now)).toBe('Rien à faire');
  });

  it('stays silent until the figures arrive', () => {
    expect(listingTodo(annonce(), undefined, now)).toBeNull();
  });

  it('writes visit times the French way', () => {
    expect(visitWhen('2026-12-16T18:30:00', now)).toBe('aujourd’hui à 18 h 30');
    expect(visitWhen('2026-12-19T10:00:00', now)).toBe('samedi à 10 h');
    expect(visitWhen('2027-01-12T09:05:00', now)).toBe('le 12 janvier à 9 h 05');
    expect(buyersLabel(0)).toBe('Pas encore d’acheteur');
    expect(buyersLabel(3)).toBe('3 acheteurs');
  });
});
