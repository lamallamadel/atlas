import type { FeeRequest } from '../../services/accounting-api.service';

/** Exemple partagé par les tests. Pas dans un .spec.ts : l'importer rejouerait ses tests. */
export function feeRequest(extra: Partial<FeeRequest> = {}): FeeRequest {
  return {
    id: 7, atlasRef: 'AT-ORG-7', title: 'Demande n° AT-ORG-7', notice: 'Demande de facture, ne vaut pas facture',
    dossierId: 3, mandateId: null, kind: 'INVOICE', creditedRequestId: null, status: 'DRAFT', payer: null, sharePercent: null,
    salePriceCents: null,
    billingParty: { id: 1, kind: 'COMPANY', legalName: 'Société Revue SARL', addressLine: null, city: null, country: 'MA', ice: '001234567000089',
      taxId: null, rcNumber: null, rcCourt: null, email: null, phone: null, invoiceable: true },
    lines: [{ id: 70, position: 1, label: 'Honoraires de vente', feeKind: 'SALE_COMMISSION', quantity: 1, unitHtCents: 1_000_000, tvaRate: 20,
      totalHtCents: 1_000_000, totalTvaCents: 200_000, totalTtcCents: 1_200_000, creditedLineId: null }],
    totalHtCents: 1_000_000, totalTvaCents: 200_000, totalTtcCents: 1_200_000, paidCents: 0, creditedCents: 0, remainingCents: 1_200_000,
    reason: null, legalNumber: null, issuedAt: null, validatedAt: null, cancelReason: null, payments: [],
    ...extra,
  };
}
