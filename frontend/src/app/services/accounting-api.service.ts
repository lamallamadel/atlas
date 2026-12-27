import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { ConnectionStatus } from './integration-connections-api.service';

/**
 * Facturation des honoraires et logiciel comptable de l'agence (SF-25). Atlas ne numérote jamais :
 * le numéro légal vient du logiciel (`legalNumber`). Montants en centimes. La clé d'API ne quitte
 * jamais le serveur.
 */
export type FeeRequestStatus =
  | 'DRAFT' | 'READY' | 'ISSUING' | 'ISSUED' | 'PARTIALLY_PAID' | 'PAID' | 'CREDITED' | 'REVIEW' | 'CANCELLED';
export type FeeDocumentKind = 'INVOICE' | 'CREDIT_NOTE';
export type FeeKind = 'SALE_COMMISSION' | 'RENTAL_COMMISSION' | 'FLAT_FEE' | 'MANAGEMENT_FEE';
export type PaymentMethod = 'TRANSFER' | 'CARD_TERMINAL' | 'CHECK' | 'CASH';
export type PaymentStatus = 'RECORDED' | 'REVIEW' | 'CANCELLED';
export type BillingPartyKind = 'PERSON' | 'COMPANY';
export type OutboxOperation = 'PARTNER' | 'INVOICE' | 'CREDIT_NOTE' | 'PAYMENT' | 'PAYMENT_CANCEL';
export type OutboxStatus = 'PENDING' | 'IN_PROGRESS' | 'SYNCED' | 'FAILED' | 'MANUAL_REVIEW' | 'CANCELLED';
export type ReviewAction = 'RETRY' | 'LINK' | 'HANDLED' | 'CANCEL';
export type FindingKind = 'MISSING' | 'NOT_POSTED' | 'AMOUNT_CHANGED' | 'RESIDUAL_MISMATCH';
export type JournalUsage = 'SALES' | 'TRANSFER' | 'CARD_TERMINAL' | 'CHECK' | 'CASH';

export interface FeeLine {
  id: number;
  position: number;
  label: string;
  feeKind: FeeKind;
  quantity: number;
  unitHtCents: number;
  tvaRate: number;
  totalHtCents: number;
  totalTvaCents: number;
  totalTtcCents: number;
  creditedLineId: number | null;
}

export interface FeePayment {
  id: number;
  requestId: number;
  method: PaymentMethod;
  amountCents: number;
  paidOn: string;
  reference: string | null;
  bank: string | null;
  status: PaymentStatus;
  cancelReason: string | null;
}

export interface BillingParty {
  id: number;
  kind: BillingPartyKind;
  legalName: string;
  addressLine: string | null;
  city: string | null;
  country: string | null;
  ice: string | null;
  taxId: string | null;
  rcNumber: string | null;
  rcCourt: string | null;
  email: string | null;
  phone: string | null;
  invoiceable: boolean;
}

export type BillingPartyInput = Omit<BillingParty, 'id' | 'invoiceable'>;

export interface FeeRequest {
  id: number;
  atlasRef: string;
  /** « Demande n° … » tant que le logiciel n'a pas donné de numéro légal. */
  title: string;
  /** « Demande de facture, ne vaut pas facture » avant émission. */
  notice: string | null;
  /** Vide pour des honoraires de gestion, facturés sur un compte. */
  dossierId: number | null;
  accountId?: number | null;
  /** Mois de gestion facturé, AAAA-MM. */
  period?: string | null;
  mandateId: number | null;
  kind: FeeDocumentKind;
  creditedRequestId: number | null;
  status: FeeRequestStatus;
  payer: string | null;
  sharePercent: number | null;
  salePriceCents: number | null;
  billingParty: BillingParty | null;
  lines: FeeLine[];
  totalHtCents: number;
  totalTvaCents: number;
  totalTtcCents: number;
  paidCents: number;
  creditedCents: number;
  remainingCents: number;
  reason: string | null;
  legalNumber: string | null;
  issuedAt: string | null;
  validatedAt: string | null;
  cancelReason: string | null;
  /** Ancien logiciel comptable qui tient ce document : lecture seule dans Atlas. */
  replacedSoftware?: string | null;
  payments: FeePayment[];
}

export interface LineInput {
  label: string;
  feeKind: FeeKind;
  quantity: number;
  unitHtCents: number;
  tvaRate: number;
}

export interface PrepareInput {
  salePriceCents?: number | null;
  billingPartyId?: number | null;
  tvaRate?: number | null;
  shares?: { payer: string; percent: number; billingPartyId?: number | null }[];
}

export interface PaymentInput {
  method: PaymentMethod;
  amountCents: number;
  paidOn: string;
  reference?: string | null;
  bank?: string | null;
}

export interface ReviewOperation {
  id: number;
  operation: OutboxOperation;
  status: OutboxStatus;
  subject: string;
  requestId: number | null;
  dossierId: number | null;
  errorCode: string | null;
  message: string | null;
  attempts: number;
  since: string | null;
  actions: ReviewAction[];
}

export interface ReviewFinding {
  id: number;
  kind: FindingKind;
  requestId: number;
  dossierId: number | null;
  subject: string;
  atlasValue: string | null;
  remoteValue: string | null;
  message: string;
  detectedAt: string;
}

export interface ReviewPayment {
  id: number;
  requestId: number;
  dossierId: number | null;
  subject: string;
  method: PaymentMethod;
  amountCents: number;
  paidOn: string;
}

export interface AccountingReview {
  operations: ReviewOperation[];
  findings: ReviewFinding[];
  payments: ReviewPayment[];
  total: number;
}

export interface AccountingConnection {
  status: ConnectionStatus;
  provider: string | null;
  baseUrl: string | null;
  database: string | null;
  login: string | null;
  transport: string | null;
  serverVersion: string | null;
  companyName: string | null;
  companyVat: string | null;
  keyExpiresOn: string | null;
  lockDate: string | null;
  taxLockDate: string | null;
  setupReadAt: string | null;
  /** Relié et correspondances complètes : les demandes peuvent être validées. */
  ready: boolean;
  warnings: string[];
}

export interface ConnectInput {
  provider: 'ODOO';
  baseUrl: string;
  database: string;
  login?: string | null;
  apiKey: string;
  keyExpiresOn?: string | null;
}

export interface SetupTax { id: number; name: string; rate: number; priceIncluded: boolean }
export interface SetupJournal { id: number; name: string; code: string; type: string }
export interface SetupProduct { id: number; name: string; reference: string | null }

export interface MappingRow {
  key: string;
  label: string;
  validFrom: string | null;
  remoteId: number | null;
  remoteLabel: string | null;
  cgncAccount: string | null;
  /** Proposé par Atlas d'après ce qu'il a lu, à confirmer. */
  proposedRemoteId: number | null;
  cgncHint: string | null;
}

export interface AccountingMappings {
  setup: { taxes: SetupTax[]; journals: SetupJournal[]; products: SetupProduct[] } | null;
  taxes: MappingRow[];
  journals: MappingRow[];
  fees: MappingRow[];
  missing: string[];
}

export interface MappingsInput {
  taxes: { tvaRate: number; validFrom?: string | null; remoteId: number; cgncAccount?: string | null }[];
  journals: { usage: string; remoteId: number; cgncAccount?: string | null }[];
  fees: { feeKind: string; remoteId: number; cgncAccount?: string | null }[];
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

export interface ManagementContractInput {
  feeMode: 'PERCENT' | 'FLAT';
  monthlyRentCents: number | null;
  feePercent: number | null;
  flatFeeCents: number | null;
  tvaRate: number;
  startsOn: string;
  endsOn: string | null;
}

/** Contrat de gestion d'un compte : les honoraires qu'Atlas prépare chaque mois. */
export interface ManagementContract extends ManagementContractInput {
  id: number;
  accountId: number;
  monthlyFeeCents: number;
  ended: boolean;
  /** Prochain mois préparé (AAAA-MM), vide si le contrat est terminé. */
  nextPeriod: string | null;
}

@Injectable({ providedIn: 'root' })
export class AccountingApiService {
  private readonly http = inject(HttpClient);

  // ---- Demandes de facture ----

  forDossier(dossierId: number): Observable<FeeRequest[]> {
    return this.http.get<FeeRequest[]>(`/api/v1/dossiers/${dossierId}/fee-requests`, silent());
  }

  forAccount(accountId: number): Observable<FeeRequest[]> {
    return this.http.get<FeeRequest[]>(`/api/v1/accounts/${accountId}/fee-requests`, silent());
  }

  managementContracts(accountId: number): Observable<ManagementContract[]> {
    return this.http.get<ManagementContract[]>(`/api/v1/accounts/${accountId}/management-contracts`, silent());
  }

  createManagementContract(accountId: number, input: ManagementContractInput): Observable<ManagementContract> {
    return this.http.post<ManagementContract>(`/api/v1/accounts/${accountId}/management-contracts`, input, silent());
  }

  updateManagementContract(id: number, input: ManagementContractInput): Observable<ManagementContract> {
    return this.http.put<ManagementContract>(`/api/v1/management-contracts/${id}`, input, silent());
  }

  prepareForAccount(accountId: number, input: { period: string; amountHtCents: number; tvaRate: number }): Observable<FeeRequest> {
    return this.http.post<FeeRequest>(`/api/v1/accounts/${accountId}/fee-requests`, input, silent());
  }

  list(statuses: FeeRequestStatus[]): Observable<FeeRequest[]> {
    let params = new HttpParams();
    statuses.forEach((s) => (params = params.append('status', s)));
    return this.http.get<FeeRequest[]>('/api/v1/fee-requests', { ...silent(), params });
  }

  get(id: number): Observable<FeeRequest> {
    return this.http.get<FeeRequest>(`/api/v1/fee-requests/${id}`, silent());
  }

  prepare(dossierId: number, input: PrepareInput): Observable<FeeRequest[]> {
    return this.http.post<FeeRequest[]>(`/api/v1/dossiers/${dossierId}/fee-requests`, input, silent());
  }

  /** `lines` à `null` : lignes inchangées ; une liste les remplace toutes. */
  update(id: number, billingPartyId: number | null, lines: LineInput[] | null): Observable<FeeRequest> {
    return this.http.put<FeeRequest>(`/api/v1/fee-requests/${id}`, { billingPartyId, lines }, silent());
  }

  validate(id: number): Observable<FeeRequest> {
    return this.http.post<FeeRequest>(`/api/v1/fee-requests/${id}/validate`, {}, silent());
  }

  cancel(id: number, reason: string): Observable<FeeRequest> {
    return this.http.post<FeeRequest>(`/api/v1/fee-requests/${id}/cancel`, { reason }, silent());
  }

  creditNote(id: number, reason: string, lines: { lineId: number; unitHtCents: number }[]): Observable<FeeRequest> {
    return this.http.post<FeeRequest>(`/api/v1/fee-requests/${id}/credit-notes`, { reason, lines }, silent());
  }

  recordPayment(id: number, input: PaymentInput): Observable<FeeRequest> {
    return this.http.post<FeeRequest>(`/api/v1/fee-requests/${id}/payments`, input, silent());
  }

  cancelPayment(paymentId: number, reason: string): Observable<FeeRequest> {
    return this.http.post<FeeRequest>(`/api/v1/fee-payments/${paymentId}/cancel`, { reason }, silent());
  }

  // ---- Clients facturés ----

  searchParties(q: string): Observable<BillingParty[]> {
    return this.http.get<BillingParty[]>('/api/v1/accounting/billing-parties', { ...silent(), params: { q } });
  }

  createParty(input: BillingPartyInput): Observable<BillingParty> {
    return this.http.post<BillingParty>('/api/v1/accounting/billing-parties', input, silent());
  }

  // ---- Revue ----

  review(): Observable<AccountingReview> {
    return this.http.get<AccountingReview>('/api/v1/accounting/review', silent());
  }

  retry(id: number): Observable<ReviewOperation> {
    return this.http.post<ReviewOperation>(`/api/v1/accounting/review/${id}/retry`, {}, silent());
  }

  link(id: number, remoteId: number): Observable<ReviewOperation> {
    return this.http.post<ReviewOperation>(`/api/v1/accounting/review/${id}/link`, { remoteId }, silent());
  }

  handled(id: number, legalNumber: string | null, note: string | null): Observable<ReviewOperation> {
    return this.http.post<ReviewOperation>(`/api/v1/accounting/review/${id}/handled`, { legalNumber, note }, silent());
  }

  cancelOperation(id: number, reason: string): Observable<ReviewOperation> {
    return this.http.post<ReviewOperation>(`/api/v1/accounting/review/${id}/cancel`, { reason }, silent());
  }

  resolveFinding(id: number, reason: string): Observable<void> {
    return this.http.post<void>(`/api/v1/accounting/findings/${id}/resolve`, { reason }, silent());
  }

  // ---- Logiciel comptable (administrateur ; le manager lit) ----

  connection(): Observable<AccountingConnection> {
    return this.http.get<AccountingConnection>('/api/v1/integrations/accounting/connection', silent());
  }

  connect(input: ConnectInput): Observable<AccountingConnection> {
    return this.http.post<AccountingConnection>('/api/v1/integrations/accounting/connection', input, silent());
  }

  disconnect(): Observable<AccountingConnection> {
    return this.http.delete<AccountingConnection>('/api/v1/integrations/accounting/connection', silent());
  }

  refreshSetup(): Observable<AccountingConnection> {
    return this.http.post<AccountingConnection>('/api/v1/integrations/accounting/connection/refresh-setup', {}, silent());
  }

  mappings(): Observable<AccountingMappings> {
    return this.http.get<AccountingMappings>('/api/v1/integrations/accounting/mappings', silent());
  }

  saveMappings(input: MappingsInput): Observable<AccountingMappings> {
    return this.http.put<AccountingMappings>('/api/v1/integrations/accounting/mappings', input, silent());
  }
}
