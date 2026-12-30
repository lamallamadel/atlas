import { commissionLabel, madLabel } from '../services/mandate-api.service';
import { categoryLabel } from './annonce-referentials';
import type { DsBadgeStatus } from '../design-system';
import type { AgencyProposal, AgencyRequest } from '../services/marketplace-api.service';

/** Ce que l'écran de la bourse dit d'un bien, d'une demande ou d'une proposition. */
type Property = Pick<AgencyProposal, 'objective' | 'propertyType' | 'city' | 'district' | 'surface' | 'rooms' | 'expectedPrice'>;

export interface Tag {
  label: string;
  status: DsBadgeStatus;
}

/** « Appartement à vendre ». */
export function propertyTitle(p: Pick<Property, 'objective' | 'propertyType'>): string {
  return `${categoryLabel(p.propertyType) || 'Bien'} à ${p.objective === 'RENT' ? 'louer' : 'vendre'}`;
}

/** « Malabata, Tanger · 92 m² · 3 pièces ». */
export function propertyPlace(p: Pick<Property, 'city' | 'district' | 'surface' | 'rooms'>): string {
  return [
    p.district ? `${p.district}, ${p.city}` : p.city,
    p.surface ? `${p.surface} m²` : '',
    p.rooms ? `${p.rooms} pièce${p.rooms > 1 ? 's' : ''}` : '',
  ].filter(Boolean).join(' · ');
}

/** « 6 500 MAD par mois », « Prix non indiqué ». */
export function propertyPrice(p: Pick<Property, 'objective' | 'expectedPrice'>): string {
  if (!p.expectedPrice) return 'Prix non indiqué';
  return madLabel(p.expectedPrice) + (p.objective === 'RENT' ? ' par mois' : '');
}

export function buyersLabel(n: number): string {
  return n === 0 ? 'Pas d’acheteur' : `${n} acheteur${n > 1 ? 's' : ''}`;
}

/** « Exclusif, 3 mois ». */
export function termsLabel(m: Pick<AgencyProposal, 'mandateType' | 'durationMonths'>): string {
  return `${m.mandateType === 'EXCLUSIVE' ? 'Exclusif' : 'Simple'}, ${m.durationMonths} mois`;
}

const PAYERS: Record<string, string> = { SELLER: 'payée par le propriétaire', BUYER: 'payée par l’acquéreur', SHARED: 'partagée' };

/** « 2,5 %, payée par le propriétaire ». */
export function commissionText(c: Pick<AgencyProposal, 'commissionKind' | 'commissionValue' | 'commissionPayer'>): string {
  return `${commissionLabel(c.commissionKind, c.commissionValue)}, ${PAYERS[c.commissionPayer] ?? c.commissionPayer}`;
}

/** Statut d'une proposition vu par l'agence qui l'a envoyée (le propriétaire, lui, la « reçoit »). */
const PROPOSAL_TAGS: Record<string, Tag> = {
  MPROP_SENT: { label: 'En attente', status: 'neutral' },
  MPROP_SHORTLISTED: { label: 'Présélectionnée', status: 'info' },
  MPROP_ACCEPTED: { label: 'Acceptée', status: 'success' },
  MPROP_DECLINED: { label: 'Non retenue', status: 'neutral' },
  MPROP_WITHDRAWN: { label: 'Retirée', status: 'neutral' },
  MPROP_EXPIRED: { label: 'Expirée', status: 'neutral' },
};

export function proposalTag(status: string): Tag {
  return PROPOSAL_TAGS[status] ?? { label: status, status: 'neutral' };
}

export function isPending(p: Pick<AgencyProposal, 'status'>): boolean {
  return p.status === 'MPROP_SENT' || p.status === 'MPROP_SHORTLISTED';
}

/** « ven. 18 déc. à 10 h », « 10 h 30 ». */
export function dayAndHour(iso: string): string {
  const d = new Date(iso);
  const day = d.toLocaleDateString('fr-FR', { weekday: 'short', day: 'numeric', month: 'short' });
  const minutes = d.getMinutes();
  return `${day} à ${d.getHours()} h${minutes ? ' ' + String(minutes).padStart(2, '0') : ''}`;
}

const CLOSED_TAGS: Record<string, string> = {
  REQUEST_FULL: 'Complet',
  QUOTA_REACHED: 'Quota du mois atteint',
  REQUEST_CLOSED: 'Close',
};

/** L'étiquette d'une demande : votre réponse si elle existe, sinon ce qu'elle attend de vous. */
export function requestTag(r: AgencyRequest, now = new Date()): Tag {
  if (r.myProposal) return proposalTag(r.myProposal.status);
  if (r.declined) return { label: 'Déclinée', status: 'neutral' };
  if (!r.canPropose) return { label: CLOSED_TAGS[(r.cannotProposeReason ?? '').split(':')[0]] ?? 'Fermée', status: 'neutral' };
  if (r.direct) {
    const late = !r.answerBefore || new Date(r.answerBefore) < now;
    return { label: late ? 'À répondre' : `Répondre avant ${dayAndHour(r.answerBefore!)}`, status: 'warning' };
  }
  return r.invited ? { label: 'Vous invite', status: 'info' } : { label: 'À proposer', status: 'warning' };
}

/** La demande attend une réponse de l'agence. */
export function awaitsAnswer(r: AgencyRequest): boolean {
  return r.canPropose && !r.myProposal && !r.declined;
}

/** Raison lisible du refus de proposer (« CODE: texte » côté serveur). */
export function closedReason(r: AgencyRequest): string {
  const raw = r.cannotProposeReason ?? '';
  const i = raw.indexOf(': ');
  const text = i > 0 ? raw.slice(i + 2) : raw || 'cette demande n’accepte plus de proposition.';
  return text.charAt(0).toUpperCase() + text.slice(1);
}
