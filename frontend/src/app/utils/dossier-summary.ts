import type { DossierSummary, DossierSummaryNext } from '../services/dossier-api.service';
import type { DossierType } from './dossier-types';
import { formatAnnoncePrice } from './annonce-format';
import { categoryLabel } from './annonce-referentials';

/**
 * Mise en mots du résumé par type d'un dossier (SF-03 EX-CRM-051), pour la liste, son aperçu, la
 * carte du tableau et la carte sur téléphone : un seul endroit dit comment une recherche, un bien, un montant et une
 * prochaine action s'écrivent.
 */

const plural = (n: number, one: string, many: string) => `${n} ${n > 1 ? many : one}`;
const surface = (m2: number) => `${new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(m2)} m²`;

/**
 * La recherche (« Appartement · 3 pièces min. · 90 m² min. ») ou le bien confié (son titre, sinon
 * « Appartement · 92 m² · 4 pièces »). Vide tant que rien n'est connu.
 */
export function summarySubject(s: DossierSummary | null | undefined): string {
  const subject = s?.subject;
  if (!subject) return '';
  const categories = subject.categories.map(c => categoryLabel(c)).filter(Boolean).join(', ');
  if (subject.kind === 'PROPERTY') {
    if (subject.title) return subject.title;
    return [categories, subject.surface ? surface(subject.surface) : '', subject.rooms ? plural(subject.rooms, 'pièce', 'pièces') : '']
      .filter(Boolean).join(' · ');
  }
  const wishes = [
    categories,
    subject.rooms ? `${plural(subject.rooms, 'pièce', 'pièces')} min.` : '',
    !subject.rooms && subject.bedrooms ? `${plural(subject.bedrooms, 'chambre', 'chambres')} min.` : '',
    subject.surface ? `${surface(subject.surface)} min.` : '',
  ].filter(Boolean).join(' · ');
  // Seuls des lieux sont connus : la recherche se dit par eux, et la ligne du lieu reste vide.
  return wishes || summaryPlaces(s);
}

/** Quartiers puis villes : « Malabata, Iberia · Tanger ». */
function summaryPlaces(s: DossierSummary | null | undefined): string {
  const subject = s?.subject;
  if (!subject) return '';
  return [subject.districts.join(', '), subject.cities.join(', ')].filter(Boolean).join(' · ');
}

/** Sous la recherche ou le bien : les secteurs souhaités, ou le quartier et la ville du bien. */
export function summaryPlace(s: DossierSummary | null | undefined): string {
  const places = summaryPlaces(s);
  return places && places !== summarySubject(s) ? places : '';
}

/** Détail du bien confié quand son titre occupe déjà la première ligne : « Appartement · 92 m² · 4 pièces ». */
export function summaryPropertyFacts(s: DossierSummary | null | undefined): string {
  const subject = s?.subject;
  if (!subject || subject.kind !== 'PROPERTY' || !subject.title) return '';
  return [
    subject.categories.map(c => categoryLabel(c)).filter(Boolean).join(', '),
    subject.surface ? surface(subject.surface) : '',
    subject.rooms ? plural(subject.rooms, 'pièce', 'pièces') : '',
  ].filter(Boolean).join(' · ');
}

/** « 2 400 000 MAD » ; vide sans chiffre clé. Les critères de recherche n'ont pas de devise : dirham. */
export function summaryAmount(s: DossierSummary | null | undefined): string {
  const amount = s?.amount;
  return amount ? formatAnnoncePrice({ price: amount.value, currency: amount.currency }) : '';
}

const sameDay = (a: Date, b: Date) => a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();

/**
 * Quand : « Aujourd'hui à 14:30 », « Demain à 09:00 », « 12 janv. à 10:00 ». Une échéance posée à
 * minuit est une date sans heure. Vide pour une tâche sans échéance.
 */
export function summaryWhen(next: DossierSummaryNext | null | undefined, now = new Date()): string {
  if (!next?.at) return '';
  const at = new Date(next.at);
  if (isNaN(at.getTime())) return '';
  const tomorrow = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
  const yesterday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1);
  const day = sameDay(at, now) ? 'Aujourd’hui' : sameDay(at, tomorrow) ? 'Demain' : sameDay(at, yesterday) ? 'Hier'
    : at.toLocaleDateString('fr-FR', at.getFullYear() === now.getFullYear() ? { day: 'numeric', month: 'short' } : { day: 'numeric', month: 'short', year: 'numeric' });
  const midnight = at.getHours() === 0 && at.getMinutes() === 0;
  return midnight ? day : `${day} à ${at.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })}`;
}

/** Ce qu'il y a à faire : l'intitulé de la tâche, ou « Rendez-vous » et son lieu. */
export function summaryNextTitle(next: DossierSummaryNext | null | undefined): string {
  if (!next) return '';
  if (next.kind === 'TASK') return next.title || 'Tâche';
  return next.place ? `Rendez-vous · ${next.place}` : 'Rendez-vous';
}

/** « En retard · Hier » ; « Sans échéance » pour une tâche qui n'en a pas. */
export function summaryNextWhen(next: DossierSummaryNext | null | undefined, now = new Date()): string {
  if (!next) return '';
  const when = summaryWhen(next, now) || 'Sans échéance';
  return next.late ? `En retard · ${when}` : when;
}

/** Ce qui manque encore, quand ni recherche ni bien ne sont connus. */
export function summaryMissingSubject(type: DossierType): string {
  return type.family === 'mandate' ? 'Bien à préciser' : 'Recherche à préciser';
}

/**
 * À côté du montant : ce qu'il mesure quand l'écran mêle les types (« Budget »), et « par mois »
 * pour un loyer. Avec un seul type à l'écran, l'en-tête ou la puce choisie le disent déjà.
 */
export function summaryAmountNote(type: DossierType, mixed: boolean): string {
  const figure = type.keyFigure;
  return [mixed ? figure?.short : '', figure?.perMonth ? 'par mois' : ''].filter(Boolean).join(', ');
}

/**
 * La prochaine action en une ligne : « Rappeler le client · Demain à 09:00 ». Sans rien de prévu :
 * « Aucune action prévue », ou « Dossier clôturé » pour un dossier gagné ou perdu.
 */
export function summaryNextLine(next: DossierSummaryNext | null | undefined, closed: boolean, now = new Date()): string {
  if (next) return `${summaryNextTitle(next)} · ${summaryNextWhen(next, now)}`;
  return closed ? 'Dossier clôturé' : 'Aucune action prévue';
}

/** « 2 sur 4 » pièces attendues reçues ; vide quand le type du dossier n'en attend pas. */
export function summaryPieces(s: DossierSummary | null | undefined): string {
  const p = s?.pieces;
  return p && p.total > 0 ? `${p.received} sur ${p.total}` : '';
}
