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
