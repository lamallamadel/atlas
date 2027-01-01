import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import type { AgencyReview, CommissionKind, CommissionPayer, MandateDocumentView, MandateOffer, MandateSignatureView, MandateType, MandateView, MarketplaceThread } from './mandate-api.service';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** L'écran de vérification montre l'erreur lui-même : l'intercepteur ne la répète pas. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Demande vue par une agence : anonymisée (ni adresse, ni téléphone). */
export interface AgencyRequest {
  id: number;
  direct: boolean;
  objective: 'SALE' | 'RENT';
  propertyType: string | null;
  city: string;
  district: string | null;
  surface: number | null;
  rooms: number | null;
  expectedPrice: number | null;
  deadline: string | null;
  mandateTypes: MandateType[];
  services: string[];
  commissionNote: string | null;
  availability: string | null;
  languages: string | null;
  message: string | null;
  ownerName: string;
  status: string;
  openedAt: string | null;
  expiresAt: string | null;
  canPropose: boolean;
  cannotProposeReason: string | null;
  myProposal: AgencyProposal | null;
  /** Pertinence 0–100 pour l'agence qui consulte (§ 5.1). */
  relevance: number;
  /** Acquéreurs compatibles dans le portefeuille de l'agence qui consulte (§ 5.2). */
  compatibleBuyers: number;
  invited: boolean;
  ownerVerified: boolean;
  propertyVerified: boolean;
  /** Délai de réponse d'une demande directe, sinon expiration ; null si elle n'attend plus de réponse. */
  answerBefore: string | null;
  /** L'agence choisie a répondu « Je ne peux pas ». */
  declined: boolean;
}

export interface AgencyProposal {
  id: number;
  requestId: number;
  city: string;
  district: string | null;
  objective: 'SALE' | 'RENT';
  agentName: string | null;
  mandateType: MandateType;
  durationMonths: number;
  commissionKind: CommissionKind;
  commissionValue: number;
  commissionPayer: CommissionPayer;
  services: string[];
  estimateMin: number | null;
  estimateMax: number | null;
  message: string | null;
  status: string;
  unread: number;
  mandateId: number | null;
  createdAt: string;
  propertyType: string | null;
  surface: number | null;
  rooms: number | null;
  expectedPrice: number | null;
  /** Date du statut actuel (présélection, refus…). */
  statusAt: string | null;
  /** Les deux montants sont ceux d'une estimation calculée par Atlas sur des prix affichés. */
  estimateFromCalculation?: boolean;
}

export interface ProposalCreate {
  mandateType: MandateType;
  durationMonths: number;
  commissionKind: CommissionKind;
  commissionValue: number;
  commissionPayer: CommissionPayer;
  services: string[];
  estimateMin?: number | null;
  estimateMax?: number | null;
  message?: string | null;
  /** L'estimation calculée dont la fourchette a été reprise ; absente quand l'agent a saisi les montants. */
  valuationId?: number | null;
}

export interface AgencyZone {
  city: string;
  district: string | null;
}

export interface AgencySettings {
  orgId: string;
  verified: boolean;
  displayName: string | null;
  description: string | null;
  languages: string[];
  propertyTypes: string[];
  transactions: string[];
  zones: AgencyZone[];
  /** Lot C : note moyenne et avis vérifiés reçus (les 20 derniers). */
  rating: number | null;
  reviews: number;
  recentReviews: AgencyReview[];
}

export interface OfferCreate {
  amount: number;
  buyerSummary?: string | null;
  conditions?: string | null;
  validUntil?: string | null;
}

export interface AgencyProfileRequest {
  displayName: string;
  description?: string | null;
  languages: string[];
  propertyTypes: string[];
  transactions: string[];
}

export interface PendingPropertyVerification {
  id: number;
  title: string | null;
  city: string | null;
  district: string | null;
  landTitleNumber: string;
  ownerOrgId: string;
  ownerName: string | null;
  ownerPhone: string | null;
  ownerVerified: boolean;
  requestedAt: string;
}

/** Vérification de l'agence (accès à la bourse) : statut, pièces déposées, ce qui manque. */
export interface AgencyVerification {
  status: 'VERIFIED' | 'PENDING' | 'REJECTED' | 'NONE';
  rc: string | null;
  ice: string | null;
  contact: string | null;
  requestedAt: string | null;
  /** Motif d'un refus, écrit par l'équipe Atlas. */
  note: string | null;
  missing: ('PROFILE' | 'ZONES')[];
  openRequestsInZones: number;
}

export interface PendingAgencyVerification {
  orgId: string;
  name: string;
  rc: string | null;
  ice: string | null;
  contact: string | null;
  requestedAt: string | null;
  cities: string[];
}

export type PerformanceMetric =
  | 'LEAD_RESPONSE_MINUTES' | 'PROPOSAL_HOURS' | 'FIRST_OFFER_DAYS' | 'PRICE_GAP_PERCENT' | 'COMPLETION_RATE';

export interface PerformanceIndicator {
  metric: PerformanceMetric;
  value: number | null;
  sample: number;
  /** Médiane des autres agences vérifiées des mêmes villes (au moins deux mesurées). */
  peerMedian: number | null;
  /** Au moins `minSample` mesures : seul ce qui est fiable est montré aux propriétaires. */
  reliable: boolean;
}

export interface AgencyPerformance {
  agencyOrgId: string;
  published: boolean;
  windowDays: number;
  minSample: number;
  rating: number | null;
  reviews: number;
  indicators: PerformanceIndicator[];
}

export const PERFORMANCE_META: Record<PerformanceMetric, { label: string; hint: string; lowerIsBetter: boolean }> = {
  LEAD_RESPONSE_MINUTES: { label: 'Première réponse aux leads', hint: 'Délai médian entre l’arrivée d’un contact web et le premier appel, message ou note de l’agent.', lowerIsBetter: true },
  PROPOSAL_HOURS: { label: 'Proposition sur la bourse', hint: 'Délai médian entre l’ouverture d’une demande de mandat et votre proposition.', lowerIsBetter: true },
  FIRST_OFFER_DAYS: { label: 'Première offre transmise', hint: 'Délai médian entre la signature du mandat et la première offre d’achat transmise au propriétaire.', lowerIsBetter: true },
  PRICE_GAP_PERCENT: { label: 'Écart offre acceptée / prix affiché', hint: 'Écart médian entre l’offre acceptée et le prix de l’annonce. Proche de 0 : le bien part au prix affiché.', lowerIsBetter: false },
  COMPLETION_RATE: { label: 'Mandats menés à terme', hint: 'Part des mandats clos qui ont abouti à une vente ou une location ; résiliés et expirés comptent contre.', lowerIsBetter: false },
};

/** Valeur lisible d'un indicateur : « 14 min », « 5 h », « 12 j », « −2,5 % », « 80 % ». */
export function formatIndicator(metric: PerformanceMetric, value: number | null): string {
  if (value === null || value === undefined) return '—';
  const n = (v: number) => String(v).replace('.', ',').replace('-', '−');
  switch (metric) {
    case 'LEAD_RESPONSE_MINUTES': return value < 120 ? `${n(Math.round(value))} min` : `${n(Math.round(value / 6) / 10)} h`;
    case 'PROPOSAL_HOURS': return value < 48 ? `${n(Math.round(value * 10) / 10)} h` : `${n(Math.round(value / 2.4) / 10)} j`;
    case 'FIRST_OFFER_DAYS': return `${n(Math.round(value * 10) / 10)} j`;
    case 'PRICE_GAP_PERCENT': return `${value > 0 ? '+' : ''}${n(Math.round(value * 10) / 10)} %`;
    case 'COMPLETION_RATE': return `${n(Math.round(value))} %`;
  }
}

/**
 * Comparaison à la médiane des agences des mêmes villes : 'better', 'worse' ou 'even' (à 10 %
 * près), null sans médiane. L'écart de prix se juge à sa distance de zéro.
 */
export function compareToPeers(i: PerformanceIndicator): 'better' | 'worse' | 'even' | null {
  if (i.value === null || i.peerMedian === null) return null;
  const v = i.metric === 'PRICE_GAP_PERCENT' ? -Math.abs(i.value) : i.value;
  const p = i.metric === 'PRICE_GAP_PERCENT' ? -Math.abs(i.peerMedian) : i.peerMedian;
  const tolerance = Math.max(Math.abs(p) * 0.1, i.metric === 'PRICE_GAP_PERCENT' ? 0.5 : 0);
  if (Math.abs(v - p) <= tolerance) return 'even';
  const better = PERFORMANCE_META[i.metric].lowerIsBetter ? v < p : v > p;
  return better ? 'better' : 'worse';
}

/** Formulation courte, côté propriétaire, d'un indicateur publié. */
const OWNER_PHRASES: Record<PerformanceMetric, (v: string) => string> = {
  LEAD_RESPONSE_MINUTES: v => `répond aux contacts en ${v}`,
  PROPOSAL_HOURS: v => `répond aux demandes de mandat en ${v}`,
  FIRST_OFFER_DAYS: v => `1re offre en ${v}`,
  PRICE_GAP_PERCENT: v => `offres acceptées à ${v} du prix affiché`,
  COMPLETION_RATE: v => `${v} de mandats menés à terme`,
};

/** « Mesuré par Atlas : répond aux contacts en 14 min · 80 % de mandats menés à terme ». */
export function performanceSummary(p: AgencyPerformance | null | undefined): string | null {
  const parts = (p?.indicators ?? [])
    .filter(i => i.reliable && i.value !== null)
    .map(i => OWNER_PHRASES[i.metric](formatIndicator(i.metric, i.value)));
  if (!parts.length) return null;
  const text = parts.join(' · ');
  return 'Mesuré par Atlas : ' + text;
}

export interface ZoneLiquidity {
  city: string;
  /** OPEN : critère d'ouverture atteint ; BUILDING : zone en préparation. */
  status: 'OPEN' | 'BUILDING';
  verifiedAgencies: number;
  pendingAgencies: number;
  requests: number;
  openRequests: number;
  staleRequests: number;
  medianHoursToFirstProposal: number | null;
  awardRate: number | null;
}

export interface MarketplaceLiquidity {
  minVerifiedAgencies: number;
  staleHours: number;
  windowDays: number;
  zones: ZoneLiquidity[];
}

/** « 5 h », « 2,5 j » : délai lisible à partir d'heures. */
export function formatDelay(hours: number | null): string {
  if (hours == null) return '—';
  if (hours < 48) return `${String(Math.round(hours * 10) / 10).replace('.', ',')} h`;
  return `${String(Math.round((hours / 24) * 10) / 10).replace('.', ',')} j`;
}

/** Côté agence : `/api/v1/marketplace/...` et le profil `/api/v1/agency/marketplace-profile`. */
@Injectable({ providedIn: 'root' })
export class MarketplaceApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/marketplace';
  private readonly profileBase = '/api/v1/agency/marketplace-profile';

  market(): Observable<AgencyRequest[]> {
    return this.http.get<AgencyRequest[]>(`${this.base}/requests`);
  }

  direct(): Observable<AgencyRequest[]> {
    return this.http.get<AgencyRequest[]>(`${this.base}/direct-requests`);
  }

  request(id: number): Observable<AgencyRequest> {
    return this.http.get<AgencyRequest>(`${this.base}/requests/${id}`);
  }

  propose(requestId: number, body: ProposalCreate): Observable<AgencyRequest> {
    return this.http.post<AgencyRequest>(`${this.base}/requests/${requestId}/proposals`, body);
  }

  declineDirect(requestId: number): Observable<AgencyRequest> {
    return this.http.post<AgencyRequest>(`${this.base}/requests/${requestId}/decline`, {});
  }

  proposals(): Observable<AgencyProposal[]> {
    return this.http.get<AgencyProposal[]>(`${this.base}/proposals`);
  }

  proposal(id: number): Observable<AgencyProposal> {
    return this.http.get<AgencyProposal>(`${this.base}/proposals/${id}`);
  }

  withdraw(id: number): Observable<AgencyProposal> {
    return this.http.post<AgencyProposal>(`${this.base}/proposals/${id}/withdraw`, {});
  }

  thread(proposalId: number): Observable<MarketplaceThread> {
    return this.http.get<MarketplaceThread>(`${this.base}/proposals/${proposalId}/messages`);
  }

  send(proposalId: number, body: string): Observable<MarketplaceThread> {
    return this.http.post<MarketplaceThread>(`${this.base}/proposals/${proposalId}/messages`, { body });
  }

  mandates(): Observable<MandateView[]> {
    return this.http.get<MandateView[]>(`${this.base}/mandates`);
  }

  markSigned(id: number): Observable<MandateView> {
    return this.http.post<MandateView>(`${this.base}/mandates/${id}/signed`, {});
  }

  mandateDocument(id: number): Observable<MandateDocumentView> {
    return this.http.get<MandateDocumentView>(`${this.base}/mandates/${id}/document`);
  }

  mandateSignature(id: number): Observable<MandateSignatureView> {
    return this.http.get<MandateSignatureView>(`${this.base}/mandates/${id}/signature`);
  }

  /** Signature en ligne de l'agence depuis son compte, consentement coché. */
  signMandate(id: number, documentSha256: string): Observable<MandateSignatureView> {
    return this.http.post<MandateSignatureView>(`${this.base}/mandates/${id}/signature`, { consent: true, documentSha256 });
  }

  endMandate(id: number, reason: string): Observable<MandateView> {
    return this.http.post<MandateView>(`${this.base}/mandates/${id}/end`, { reason });
  }

  offers(id: number): Observable<MandateOffer[]> {
    return this.http.get<MandateOffer[]>(`${this.base}/mandates/${id}/offers`);
  }

  submitOffer(id: number, body: OfferCreate): Observable<MandateOffer[]> {
    return this.http.post<MandateOffer[]>(`${this.base}/mandates/${id}/offers`, body);
  }

  withdrawOffer(id: number, offerId: number): Observable<MandateOffer[]> {
    return this.http.post<MandateOffer[]>(`${this.base}/mandates/${id}/offers/${offerId}/withdraw`, {});
  }

  createAnnonce(id: number): Observable<{ annonceId: number }> {
    return this.http.post<{ annonceId: number }>(`${this.base}/mandates/${id}/annonce`, {});
  }

  settings(): Observable<AgencySettings> {
    return this.http.get<AgencySettings>(this.profileBase);
  }

  saveProfile(body: AgencyProfileRequest): Observable<AgencySettings> {
    return this.http.put<AgencySettings>(this.profileBase, body);
  }

  saveZones(zones: AgencyZone[]): Observable<AgencySettings> {
    return this.http.put<AgencySettings>(`${this.profileBase}/zones`, zones);
  }

  performance(): Observable<AgencyPerformance> {
    return this.http.get<AgencyPerformance>(`${this.profileBase}/performance`);
  }

  publishPerformance(published: boolean): Observable<AgencyPerformance> {
    return this.http.put<AgencyPerformance>(`${this.profileBase}/performance/publication`, { published });
  }

  verification(): Observable<AgencyVerification> {
    return this.http.get<AgencyVerification>(`${this.profileBase}/verification`);
  }

  requestVerification(body: { rc: string; ice: string; contact?: string | null }): Observable<AgencyVerification> {
    return this.http.post<AgencyVerification>(`${this.profileBase}/verification`, body);
  }

  /** Super-admin : vérification d'une agence ; un refus porte un motif montré à l'agence. */
  setVerified(orgId: string, verified: boolean, note?: string | null): Observable<{ orgId: string; verified: boolean }> {
    return this.http.put<{ orgId: string; verified: boolean }>(`/api/v1/admin/agencies/${encodeURIComponent(orgId)}/verification`, { verified, note: note ?? null }, silent());
  }

  /** Super-admin : liquidité de la bourse ville par ville. */
  liquidity(): Observable<MarketplaceLiquidity> {
    return this.http.get<MarketplaceLiquidity>('/api/v1/admin/marketplace/liquidity');
  }

  /** Super-admin : demandes de vérification d'agences en attente. */
  pendingAgencies(): Observable<PendingAgencyVerification[]> {
    return this.http.get<PendingAgencyVerification[]>('/api/v1/admin/verifications/agencies');
  }

  /** Super-admin : badge « Propriétaire vérifié » (pièce d'identité contrôlée, non conservée). */
  setOwnerVerified(orgId: string, verified: boolean): Observable<{ orgId: string; verified: boolean }> {
    return this.http.put<{ orgId: string; verified: boolean }>(`/api/v1/admin/owners/${encodeURIComponent(orgId)}/verification`, { verified }, silent());
  }

  /** Super-admin : titres fonciers en attente de contrôle. */
  pendingProperties(): Observable<PendingPropertyVerification[]> {
    return this.http.get<PendingPropertyVerification[]>('/api/v1/admin/verifications/properties');
  }

  decideProperty(id: number, verified: boolean): Observable<{ propertyId: number; verified: boolean }> {
    return this.http.put<{ propertyId: number; verified: boolean }>(`/api/v1/admin/properties/${id}/verification`, { verified }, silent());
  }
}
