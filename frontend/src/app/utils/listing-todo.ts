import type { AnnonceResponse, ListingWork } from '../services/annonce-api.service';

const plural = (n: number, one: string, many: string): string => `${n} ${n > 1 ? many : one}`;

const sameDay = (a: Date, b: Date): boolean => a.toDateString() === b.toDateString();

/** « demain à 15 h », « jeudi à 10 h 30 », « le 12 janvier à 9 h ». */
export function visitWhen(iso: string, now = new Date()): string {
  const d = new Date(iso);
  const hour = `${d.getHours()} h${d.getMinutes() ? ` ${String(d.getMinutes()).padStart(2, '0')}` : ''}`;
  const tomorrow = new Date(now);
  tomorrow.setDate(now.getDate() + 1);
  if (sameDay(d, now)) return `aujourd’hui à ${hour}`;
  if (sameDay(d, tomorrow)) return `demain à ${hour}`;
  const days = (d.getTime() - now.getTime()) / 86_400_000;
  const day = days < 7 ? d.toLocaleDateString('fr-FR', { weekday: 'long' }) : `le ${d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long' })}`;
  return `${day} à ${hour}`;
}

/** La première chose à faire sur une annonce ; `null` tant que les chiffres ne sont pas arrivés. */
export function listingTodo(a: AnnonceResponse, work: ListingWork | undefined, now = new Date()): string | null {
  if (a.toCheck) {
    return a.duplicateStatut && a.duplicateOfId ? `Comparer avec l’annonce n° ${a.duplicateOfId}` : 'Vérifier le prix et la surface';
  }
  if (!work) return null;
  if (work.repliesToHandle) return plural(work.repliesToHandle, 'réponse à traiter', 'réponses à traiter');
  if (work.nextVisit) return `Visite ${visitWhen(work.nextVisit, now)}`;
  if (work.missing) return `Manque : ${work.missing.charAt(0).toLowerCase()}${work.missing.slice(1)}`;
  if (a.status === 'DRAFT') return 'Prête à publier';
  if (a.status !== 'PUBLISHED') return 'Rien à faire';
  if (work.toNotify) return plural(work.toNotify, 'acheteur à prévenir', 'acheteurs à prévenir');
  return 'Rien à faire';
}

export const buyersLabel = (n: number): string => (n ? plural(n, 'acheteur', 'acheteurs') : 'Pas encore d’acheteur');
