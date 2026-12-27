import type { DsBadgeStatus } from '../design-system';
import type {
  FeeKind, FeeRequest, FeeRequestStatus, FindingKind, OutboxOperation, PaymentMethod, PaymentStatus, ReviewAction,
} from '../services/accounting-api.service';

/** Libellés de la facturation des honoraires (SF-25). Atlas ne numérote jamais une facture. */

const MAD = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

/** « 12 000,00 MAD » ; les montants arrivent en centimes. */
export function formatCents(cents: number | null | undefined): string {
  if (cents == null) return '—';
  // Espace insécable fine du format français remplacée par une espace simple, comme le serveur.
  return `${MAD.format(cents / 100).replace(/\u202f|\u00a0/g, ' ')} MAD`;
}

/** Saisie « 1 234,50 » → centimes ; `null` si illisible. */
export function parseAmount(text: string | null | undefined): number | null {
  if (text == null) return null;
  const clean = String(text).replace(/\s|\u202f|\u00a0|MAD/gi, '').replace(',', '.');
  if (!/^\d+(\.\d{1,2})?$/.test(clean)) return null;
  return Math.round(Number(clean) * 100);
}

export const FEE_STATUS_LABEL: Record<FeeRequestStatus, string> = {
  DRAFT: 'En préparation',
  READY: 'En attente d’émission',
  ISSUING: 'En attente d’émission',
  ISSUED: 'Émise',
  PARTIALLY_PAID: 'Partiellement réglée',
  PAID: 'Réglée',
  CREDITED: 'Annulée par avoir',
  REVIEW: 'À traiter',
  CANCELLED: 'Abandonnée',
};

const FEE_STATUS_BADGE: Record<FeeRequestStatus, DsBadgeStatus> = {
  DRAFT: 'draft',
  READY: 'info',
  ISSUING: 'info',
  ISSUED: 'active',
  PARTIALLY_PAID: 'warning',
  PAID: 'success',
  CREDITED: 'neutral',
  REVIEW: 'error',
  CANCELLED: 'archived',
};

export function feeStatusBadge(s: FeeRequestStatus): DsBadgeStatus {
  return FEE_STATUS_BADGE[s] ?? 'neutral';
}

/** Libellé de l'état d'une demande ; un avoir émis reste « Émis ». */
export function feeStatusLabel(r: Pick<FeeRequest, 'status' | 'kind'>): string {
  if (r.kind === 'CREDIT_NOTE' && r.status === 'ISSUED') return 'Avoir émis';
  return FEE_STATUS_LABEL[r.status] ?? r.status;
}

/** Qui paie les honoraires : une vente ou une location. */
export const PAYER_LABEL: Record<string, string> = {
  SELLER: 'vendeur ou propriétaire',
  BUYER: 'acquéreur ou locataire',
};

export const FEE_KIND_LABEL: Record<FeeKind, string> = {
  SALE_COMMISSION: 'Honoraires de vente',
  RENTAL_COMMISSION: 'Honoraires de location',
  FLAT_FEE: 'Forfait',
  MANAGEMENT_FEE: 'Honoraires de gestion',
};

export const PAYMENT_METHOD_LABEL: Record<PaymentMethod, string> = {
  TRANSFER: 'Virement',
  CARD_TERMINAL: 'Carte (TPE)',
  CHECK: 'Chèque',
  CASH: 'Espèces',
};

export const PAYMENT_STATUS_LABEL: Record<PaymentStatus, string> = {
  RECORDED: 'Compté',
  REVIEW: 'Au-delà du reste dû, à traiter',
  CANCELLED: 'Annulé',
};

export const OPERATION_LABEL: Record<OutboxOperation, string> = {
  PARTNER: 'Client facturé',
  INVOICE: 'Facture',
  CREDIT_NOTE: 'Avoir',
  PAYMENT: 'Règlement',
  PAYMENT_CANCEL: 'Annulation d’un règlement',
};

export const REVIEW_ACTION_LABEL: Record<ReviewAction, string> = {
  RETRY: 'Relancer',
  LINK: 'Lier à un document du logiciel',
  HANDLED: 'Traité dans le logiciel',
  CANCEL: 'Annuler',
};

export const FINDING_LABEL: Record<FindingKind, string> = {
  MISSING: 'Introuvable dans le logiciel',
  NOT_POSTED: 'Plus validée dans le logiciel',
  AMOUNT_CHANGED: 'Montant changé',
  RESIDUAL_MISMATCH: 'Reste dû différent',
};

/** TVA proposées (EX-CPT-007) ; 20 % pour les honoraires, à confirmer par un comptable (D-CPT-11). */
export const TVA_RATES = [20, 14, 10, 7, 0] as const;

/** Un document émis ne se modifie plus : seul un avoir le corrige (R-CPT-03). */
export function isIssued(s: FeeRequestStatus): boolean {
  return s === 'ISSUED' || s === 'PARTIALLY_PAID' || s === 'PAID' || s === 'CREDITED';
}
