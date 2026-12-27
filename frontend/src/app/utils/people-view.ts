import type { DsBadgeStatus } from '../design-system';
import type { AccountKind, AccountStatus, Campaign, Contact, CustomerRole, DealKind } from '../services/people-api.service';

/** Libellés des contacts, clients et comptes (ADR 0015). */
export const ACCOUNT_KIND: Record<AccountKind, string> = {
  SALE: 'Vente', PURCHASE: 'Achat', MANAGEMENT: 'Gestion', TENANCY: 'Location',
};
export const ACCOUNT_STATUS: Record<AccountStatus, string> = {
  OPEN: 'Ouvert', ACTIVE: 'Actif', SUSPENDED: 'Suspendu', CLOSED: 'Clos',
};
export const ACCOUNT_BADGE: Record<AccountStatus, DsBadgeStatus> = {
  OPEN: 'info', ACTIVE: 'success', SUSPENDED: 'warning', CLOSED: 'neutral',
};
export const DEAL_KIND: Record<DealKind, string> = {
  PURCHASE: 'Achat', RENTAL: 'Location', MANDATE: 'Mandat', B2B: 'Démonstration',
};
export const CUSTOMER_ROLE: Record<CustomerRole, string> = {
  HOLDER: 'Titulaire', CO_HOLDER: 'Cotitulaire', REPRESENTATIVE: 'Représentant',
};

const CONTACT_ROLE: Record<string, string> = {
  BUYER: 'Acheteur', SELLER: 'Vendeur', OWNER: 'Propriétaire', TENANT: 'Locataire', LANDLORD: 'Bailleur',
  AGENT: 'Agent', NOTARY: 'Notaire', BANK: 'Banque', ATTORNEY: 'Avocat', PROSPECT: 'Prospect',
};

export function contactRole(code: string): string {
  return CONTACT_ROLE[code] ?? 'Autre';
}

/** Ce que fait le bouton qui mène à cet état. */
export function accountAction(from: AccountStatus, to: AccountStatus): string {
  if (to === 'CLOSED') return 'Clore';
  if (to === 'SUSPENDED') return 'Suspendre';
  return from === 'SUSPENDED' ? 'Reprendre' : 'Démarrer';
}

export function campaignFigures(c: Pick<Campaign, 'leads' | 'qualified' | 'won'>): string {
  const n = (count: number, word: string) => `${count} ${word}${count > 1 ? 's' : ''}`;
  return [n(c.leads, 'lead'), n(c.qualified, 'qualifié'), n(c.won, 'gagné')].join(' · ');
}

export function campaignDates(c: Pick<Campaign, 'startsOn' | 'endsOn'>): string {
  const day = (iso: string) => iso.split('-').reverse().join('/');
  if (c.startsOn && c.endsOn) return `du ${day(c.startsOn)} au ${day(c.endsOn)}`;
  if (c.startsOn) return `depuis le ${day(c.startsOn)}`;
  return c.endsOn ? `jusqu’au ${day(c.endsOn)}` : '';
}

export function contactName(c: Pick<Contact, 'displayName' | 'phone' | 'email'>): string {
  return c.displayName || c.phone || c.email || 'Sans nom';
}

/** Couleur du badge d'une étape de dossier, d'après son code (ADR 0004 : nouveau, qualification, visite, offre, signature). */
export function statusBadge(code: string | null): DsBadgeStatus {
  if (!code) return 'neutral';
  if (/LOST/.test(code)) return 'lost';
  if (/WON|SIGNED|LISTED/.test(code)) return 'won';
  if (/OFFER|NEGOTIATION|COMPROMISE|MANDATE_PENDING/.test(code)) return 'info';
  if (/VISIT|APPOINTMENT|SCHEDULED|DONE/.test(code)) return 'rdv';
  if (/QUALIF/.test(code)) return 'qualification';
  return 'new';
}

/** Où en est une campagne, d'après ses dates (jour au format AAAA-MM-JJ). */
export function campaignState(c: Pick<Campaign, 'startsOn' | 'endsOn'>, today: string): { label: string; badge: DsBadgeStatus } | null {
  if (c.endsOn && c.endsOn < today) return { label: 'Terminée', badge: 'archived' };
  if (c.startsOn && c.startsOn > today) return { label: 'À venir', badge: 'draft' };
  if (c.startsOn || c.endsOn) return { label: 'En cours', badge: 'active' };
  return null;
}

/** Initiales pour un avatar : deux lettres au plus. */
export function initials(name: string | null | undefined): string {
  const words = (name ?? '').trim().split(/\s+/).filter((w) => /\p{L}/u.test(w));
  return words.slice(0, 2).map((w) => w.match(/\p{L}/u)![0].toUpperCase()).join('');
}
