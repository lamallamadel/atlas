import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, InjectionToken, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

/**
 * Parrainage et affiliation (SF-14). Trois familles d'appels :
 * - l'agence connectée : /api/v1/referral (code, filleuls, bandeau Abonnement) ;
 * - la vitrine, sans connexion : /api/v1/portal/referral (code tapé, candidature partenaire) ;
 * - l'équipe Atlas (SUPER_ADMIN) : /api/v1/admin/referral.
 * Le serveur répond 404 tant que le module est éteint (ATLAS_REFERRAL_ENABLED=false).
 */

/**
 * Écrans du parrainage allumés ou non (`environment.referral`). Éteint, aucun écran ne s'affiche et
 * rien n'est appelé ; le serveur, lui, répond 404 tant que ATLAS_REFERRAL_ENABLED vaut false.
 */
export const REFERRAL_ENABLED = new InjectionToken<boolean>('REFERRAL_ENABLED', {
  providedIn: 'root',
  factory: () => environment.referral === true,
});

export type RefereeState =
  | 'DEMANDE_RECUE' | 'EN_ESSAI' | 'CLIENTE_EN_VERIFICATION' | 'MOIS_GAGNE' | 'MOIS_APPLIQUE' | 'NON_RETENUE';
export type PartnerType = 'CLIENT' | 'PARTENAIRE';
export type LegalStatus = 'SOCIETE' | 'AUTO_ENTREPRENEUR' | 'PARTICULIER';
export type PartnerStatus = 'CANDIDAT' | 'ACTIF' | 'SUSPENDU' | 'REFUSE' | 'CLOS';
export type AttributionSource = 'LIEN' | 'CODE' | 'DECLARATION' | 'RECLAMATION';
export type AttributionStatus = 'EN_ATTENTE' | 'QUALIFIEE' | 'REJETEE' | 'ANNULEE';
export type RewardType = 'AVOIR' | 'PRIME';
export type RewardStatus = 'EN_ATTENTE' | 'ACQUISE' | 'VERSEE' | 'REPRISE';
export type PayoutStatus = 'PREPARE' | 'VERSE';

export interface Referee {
  agencyName: string | null;
  requestedAt: string;
  state: RefereeState;
  appliedAt: string | null;
}

export interface ReferralMe {
  code: string;
  link: string;
  canManage: boolean;
  showName: boolean;
  counters: { recommended: number; clients: number; monthsEarned: number; monthsLeftToApply: number };
  capReached: boolean;
  creditCap: number;
  subscriptionInactive: boolean;
  refereeTrialDays: number;
  referees: Referee[];
}

export interface ReferralSubscriptionInfo {
  pendingCredits: number;
  capReached: boolean;
  referralTrial: boolean;
  referredBy: string | null;
  trialEndsAt: string | null;
}

export interface PartnerApplication {
  companyName: string;
  legalStatus: LegalStatus | '';
  ice: string;
  contactName: string;
  email: string;
  phone: string;
  city: string;
  pitch: string;
  consent: boolean;
}

export interface AttributionRow {
  id: number;
  partnerId: number;
  partnerName: string;
  partnerType: PartnerType;
  source: AttributionSource;
  status: AttributionStatus;
  reason: string | null;
  signals: string[];
  dossierId: number | null;
  leadName: string | null;
  leadEmail: string | null;
  leadPhone: string | null;
  referredOrgId: string | null;
  referredOrgName: string | null;
  firstClickAt: string | null;
  paidMonths: number;
  annualPaidAt: string | null;
  qualifiedAt: string | null;
  validatedBy: string | null;
  validatedAt: string | null;
  proof: string | null;
  createdAt: string;
  rewardId: number | null;
  rewardStatus: RewardStatus | null;
}

export interface PartnerRow {
  id: number;
  type: PartnerType;
  orgId: string | null;
  companyName: string;
  legalStatus: LegalStatus | null;
  ice: string | null;
  rc: string | null;
  contactName: string | null;
  contactEmail: string | null;
  contactPhone: string | null;
  city: string | null;
  pitch: string | null;
  status: PartnerStatus;
  statusReason: string | null;
  contractDate: string | null;
  consentAt: string | null;
  code: string | null;
  link: string | null;
  attributions: number;
  createdAt: string;
}

export interface RewardRow {
  id: number;
  attributionId: number;
  partnerId: number;
  partnerName: string;
  type: RewardType;
  amountHtCents: number;
  plan: string | null;
  status: RewardStatus;
  invoiceId: number | null;
  payoutId: number | null;
  deductedPayoutId: number | null;
  acquiredAt: string | null;
  appliedAt: string | null;
  reason: string | null;
}

export interface PayoutRow {
  id: number;
  partnerId: number;
  partnerName: string;
  legalStatus: LegalStatus | null;
  quarter: string;
  totalHtCents: number;
  tvaCents: number;
  totalTtcCents: number;
  status: PayoutStatus;
  invoiceReference: string | null;
  paidAt: string | null;
}

export interface PayoutRun { quarter: string; payouts: PayoutRow[]; message: string | null }
export interface ReferralRule { key: string; label: string; value: string }

export interface Declaration {
  partnerId: number;
  source: 'DECLARATION' | 'RECLAMATION';
  dossierId: number | null;
  orgId: string | null;
  proof: string;
}

export interface PartnerCreate {
  companyName: string;
  legalStatus: LegalStatus;
  ice: string;
  rc: string;
  contactName: string;
  email: string;
  phone: string;
  city: string;
  pitch: string;
}

export interface PartnerUpdate { status: PartnerStatus; reason?: string | null; contractDate?: string | null }

@Injectable({ providedIn: 'root' })
export class ReferralApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/referral';
  private readonly portal = '/api/v1/portal/referral';
  private readonly admin = '/api/v1/admin/referral';

  // Agence connectée
  me(): Observable<ReferralMe> { return this.http.get<ReferralMe>(`${this.base}/me`); }
  newCode(): Observable<ReferralMe> { return this.http.post<ReferralMe>(`${this.base}/me/code`, {}); }
  setShowName(showName: boolean): Observable<ReferralMe> {
    return this.http.put<ReferralMe>(`${this.base}/me/visibility`, { showName });
  }
  subscriptionInfo(): Observable<ReferralSubscriptionInfo> {
    return this.http.get<ReferralSubscriptionInfo>(`${this.base}/subscription-info`);
  }

  // Vitrine
  checkCode(code: string): Observable<{ valide: boolean; type: PartnerType | null }> {
    return this.http.get<{ valide: boolean; type: PartnerType | null }>(`${this.portal}/codes/${encodeURIComponent(code)}`);
  }
  apply(application: PartnerApplication): Observable<{ status: PartnerStatus }> {
    return this.http.post<{ status: PartnerStatus }>(`${this.portal}/partner-applications`, application);
  }

  // Équipe Atlas
  attributions(statut?: AttributionStatus | ''): Observable<AttributionRow[]> {
    const params = statut ? new HttpParams().set('statut', statut) : undefined;
    return this.http.get<AttributionRow[]>(`${this.admin}/attributions`, { params });
  }
  declare(d: Declaration): Observable<AttributionRow> {
    return this.http.post<AttributionRow>(`${this.admin}/attributions`, d);
  }
  linkAgency(id: number, orgId: string): Observable<AttributionRow> {
    return this.http.post<AttributionRow>(`${this.admin}/attributions/${id}/agency`, { orgId });
  }
  validate(id: number): Observable<AttributionRow> {
    return this.http.post<AttributionRow>(`${this.admin}/attributions/${id}/validate`, {});
  }
  reject(id: number, motif: string): Observable<AttributionRow> {
    return this.http.post<AttributionRow>(`${this.admin}/attributions/${id}/reject`, { motif });
  }
  partners(): Observable<PartnerRow[]> { return this.http.get<PartnerRow[]>(`${this.admin}/partners`); }
  createPartner(p: PartnerCreate): Observable<PartnerRow> {
    return this.http.post<PartnerRow>(`${this.admin}/partners`, p);
  }
  updatePartner(id: number, u: PartnerUpdate): Observable<PartnerRow> {
    return this.http.patch<PartnerRow>(`${this.admin}/partners/${id}`, u);
  }
  rewards(): Observable<RewardRow[]> { return this.http.get<RewardRow[]>(`${this.admin}/rewards`); }
  reclaim(id: number, motif: string): Observable<RewardRow> {
    return this.http.post<RewardRow>(`${this.admin}/rewards/${id}/reclaim`, { motif });
  }
  payouts(): Observable<PayoutRow[]> { return this.http.get<PayoutRow[]>(`${this.admin}/payouts`); }
  preparePayouts(trimestre: string): Observable<PayoutRun> {
    return this.http.post<PayoutRun>(`${this.admin}/payouts`, { trimestre });
  }
  markPaid(id: number, reference: string, paidOn: string): Observable<PayoutRow> {
    return this.http.post<PayoutRow>(`${this.admin}/payouts/${id}/paid`, { reference, paidOn });
  }
  exportPayouts(trimestre: string): Observable<Blob> {
    return this.http.get(`${this.admin}/payouts/export`, { params: new HttpParams().set('trimestre', trimestre), responseType: 'blob' });
  }
  rules(): Observable<ReferralRule[]> { return this.http.get<ReferralRule[]>(`${this.admin}/rules`); }
}
