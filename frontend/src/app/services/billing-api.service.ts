import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Les quatre niveaux de la grille par utilisateur (décision du 2026-12-29). */
export type PlanCode = 'ESSENTIEL' | 'AGENCE' | 'PREMIUM' | 'RESEAU';
export type BillingPeriod = 'MONTHLY' | 'ANNUAL';
export type PaymentMethod = 'CARD' | 'TRANSFER';
export type AccessState = 'TRIAL' | 'ACTIVE' | 'PAYMENT_DUE' | 'READ_ONLY' | 'COMPLIMENTARY';
export type InvoiceStatus = 'OPEN' | 'PAID' | 'VOID';

/** Quotas d'un niveau (serveur : `PlanLimits`) ; « par siège » = multiplié par les utilisateurs payés. */
export interface PlanLimits {
  messagesPerSeat: number;
  aiRequestsPerSeat: number;
  advancedAiRequestsPerSeat: number;
  deeperAiThinking: boolean;
  aiReadsFiles: boolean;
  storageGbPerSeat: number;
  signedMandatesPerSeat: number;
  activeDossiersPerSeat: number;
  /** -1 : sans limite. */
  listingsPerSeat: number;
  marketplaceProposalsPerSeat: number;
  /** -1 : sans limite. */
  activeCampaigns: number;
  scheduledReports: number;
  /** 0 : pas d'API publique. */
  apiRequestsPerMinute: number;
  apiKeys: number;
  mailAccountsPerSeat: number;
}

/** Un niveau : prix par utilisateur et par mois, hors taxes. */
export interface PlanOffer {
  plan: PlanCode;
  label: string;
  seatMonthlyHtCents: number;
  /** Prix par utilisateur et par mois en annuel (95, 151, 199 et 239 MAD). */
  seatAnnualMonthlyHtCents: number;
  limits: PlanLimits;
}

export interface OpenInvoice {
  id: number;
  number: string;
  amountTtcCents: number;
  dueAt: string;
  method: PaymentMethod;
  periodStart: string;
}

export interface TransferDetails {
  holder: string;
  bankName: string | null;
  rib: string;
  swift: string | null;
}

export interface SubscriptionView {
  state: AccessState;
  plan: PlanCode | null;
  period: BillingPeriod | null;
  method: PaymentMethod | null;
  /** Utilisateurs payés. */
  seats: number | null;
  members: number | null;
  trialEndsAt: string;
  paidUntil: string | null;
  coveredUntil: string | null;
  readOnlyFrom: string | null;
  cancelAtPeriodEnd: boolean;
  openInvoice: OpenInvoice | null;
  transfer: TransferDetails | null;
  cardAvailable: boolean;
  transferAvailable: boolean;
  canManage: boolean;
  plans: PlanOffer[];
  annualDiscountPercent: number;
  tvaPercent: number;
  graceDays: number;
  /** Offre fondateur ouverte : choisir maintenant donne −50 % sur les 12 premiers mois. */
  founderOfferOpen?: boolean;
  /** Fin du prix fondateur de l'agence (absent si elle n'y a pas droit). */
  founderUntil?: string | null;
  founderDiscountPercent?: number;
  /** Places du prix fondateur encore libres (20 au total). */
  founderPlacesLeft?: number;
}

export interface BillingStatus {
  state: AccessState;
  coveredUntil: string | null;
  readOnlyFrom: string | null;
  cancelAtPeriodEnd: boolean;
  hasPlan: boolean;
}

export interface InvoiceRow {
  id: number;
  number: string;
  status: InvoiceStatus;
  planLabel: string;
  period: BillingPeriod;
  periodStart: string;
  periodEnd: string;
  amountTtcCents: number;
  method: PaymentMethod;
  issuedAt: string;
  dueAt: string;
  paidAt: string | null;
}

export interface Choice {
  plan: PlanCode;
  period: BillingPeriod;
  /** Utilisateurs payés : au moins les membres actifs de l'agence. */
  seats: number;
  method: PaymentMethod;
}

export interface ChoiceResult {
  view: SubscriptionView;
  /** Carte : page de paiement Stripe à ouvrir. */
  checkoutUrl: string | null;
}

export interface PlatformRow {
  orgId: string;
  agencyName: string;
  state: AccessState;
  status: 'TRIAL' | 'ACTIVE' | 'CANCELLED' | 'COMPLIMENTARY';
  plan: PlanCode | null;
  period: BillingPeriod | null;
  method: PaymentMethod | null;
  coveredUntil: string | null;
  cancelAtPeriodEnd: boolean;
  openInvoice: OpenInvoice | null;
}

/** Messages inclus du mois (compte Atlas) : SF-08, EX-MSG-014. */
export interface MessageQuotaStatus {
  period: string;
  whatsappMode: 'AGENCY' | 'ATLAS' | null;
  smsMode: 'AGENCY' | 'ATLAS' | null;
  counted: boolean;
  plan: PlanCode | null;
  /** Utilisateurs qui comptent pour le quota (50 à 200 messages chacun selon le niveau). */
  seats?: number;
  includedUnits: number;
  packUnits: number;
  usedUnits: number;
  remainingUnits: number;
  smsUnits: number;
  packSize: number;
  packPriceHtCents: number;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Abonnement de l'agence (lot 5) et suivi des abonnements par la plateforme. */
@Injectable({ providedIn: 'root' })
export class BillingApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/billing';

  status(): Observable<BillingStatus> {
    return this.http.get<BillingStatus>(`${this.base}/status`, silent());
  }

  messageQuota(): Observable<MessageQuotaStatus> {
    return this.http.get<MessageQuotaStatus>('/api/v1/message-quota', silent());
  }

  subscription(): Observable<SubscriptionView> {
    return this.http.get<SubscriptionView>(`${this.base}/subscription`);
  }

  choose(choice: Choice): Observable<ChoiceResult> {
    return this.http.post<ChoiceResult>(`${this.base}/subscription`, choice, silent());
  }

  cancel(): Observable<SubscriptionView> {
    return this.http.post<SubscriptionView>(`${this.base}/subscription/cancel`, {}, silent());
  }

  resume(): Observable<SubscriptionView> {
    return this.http.post<SubscriptionView>(`${this.base}/subscription/resume`, {}, silent());
  }

  invoices(): Observable<InvoiceRow[]> {
    return this.http.get<InvoiceRow[]>(`${this.base}/invoices`);
  }

  invoiceHtml(id: number): Observable<string> {
    return this.http.get(`${this.base}/invoices/${id}`, { responseType: 'text', ...silent() });
  }

  platformRows(): Observable<PlatformRow[]> {
    return this.http.get<PlatformRow[]>('/api/v1/admin/billing');
  }

  markPaid(invoiceId: number, reference: string, paidOn: string | null): Observable<PlatformRow> {
    return this.http.post<PlatformRow>(`/api/v1/admin/billing/invoices/${invoiceId}/paid`, { reference, paidOn }, silent());
  }

  setComplimentary(orgId: string, complimentary: boolean): Observable<PlatformRow> {
    return this.http.put<PlatformRow>(`/api/v1/admin/billing/agencies/${encodeURIComponent(orgId)}/complimentary`, { complimentary }, silent());
  }

  platformInvoiceHtml(id: number): Observable<string> {
    return this.http.get(`/api/v1/admin/billing/invoices/${id}`, { responseType: 'text', ...silent() });
  }
}

/** « 1 290 » (dirhams entiers) ou « 1 785,60 » ; espaces insécables. */
export function mad(cents: number): string {
  const whole = cents % 100 === 0;
  return new Intl.NumberFormat('fr-FR', { minimumFractionDigits: whole ? 0 : 2, maximumFractionDigits: 2 })
    .format(cents / 100)
    .replace(/\u202f/g, '\u00a0') + '\u00a0MAD';
}

/**
 * Prix d'une sélection : prix du niveau par utilisateur × utilisateurs (grille du 2026-12-29).
 * HT, TVA, TTC et équivalent mensuel HT ; même calcul que le serveur (`Pricing`).
 */
export function quote(
  offer: PlanOffer,
  period: BillingPeriod,
  seats: number,
  tvaPercent: number,
  founderPercent = 0,
): { ht: number; tva: number; ttc: number; monthlyHt: number; founderDiscount: number } {
  const months = period === 'ANNUAL' ? 12 : 1;
  const unit = (period === 'ANNUAL' ? offer.seatAnnualMonthlyHtCents : offer.seatMonthlyHtCents) * months;
  const subtotal = unit * Math.max(1, seats);
  // Prix fondateur : une remise sur le hors taxes.
  const founderDiscount = Math.round((subtotal * founderPercent) / 100);
  const ht = subtotal - founderDiscount;
  const tva = Math.round((ht * tvaPercent) / 100);
  return { ht, tva, ttc: ht + tva, monthlyHt: Math.round(ht / months), founderDiscount };
}

/** Le prix fondateur s'appliquera à la prochaine période choisie. */
export function founderApplies(v: SubscriptionView, now = new Date()): boolean {
  if (v.founderUntil) return new Date(v.founderUntil) > now;
  return !!v.founderOfferOpen && !v.plan;
}

/** « 17 décembre 2026 » */
export function longDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

/**
 * Jours du calendrier restants avant une date (0 le jour même ou si passée) : le même jour que la
 * date affichée, quelle que soit l'heure de fin.
 */
export function daysUntil(iso: string | null | undefined, now = new Date()): number {
  if (!iso) return 0;
  const end = new Date(iso);
  const endDay = Date.UTC(end.getFullYear(), end.getMonth(), end.getDate());
  const today = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  return Math.max(0, Math.round((endDay - today) / 86_400_000));
}
