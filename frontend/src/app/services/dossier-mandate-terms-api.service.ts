import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Prix et positionnement pour une vente, conditions de location pour une location. */
export type MandateTermsKind = 'SALE' | 'RENT';
export type PricePosition = 'BELOW' | 'WITHIN' | 'ABOVE';

/** Place du prix dans l'estimation de l'agence ; les ratios sont calculés par le serveur. */
export interface MandatePricing {
  estimateLow: number | null;
  estimateHigh: number | null;
  /** `DOSSIER` : saisie dans le dossier. `PROPOSAL` : celle de la proposition acceptée. */
  estimateSource: 'DOSSIER' | 'PROPOSAL' | null;
  /** Prix rapporté à l'estimation haute, en pourcentage à une décimale. */
  priceOnHighPercent: number | null;
  position: PricePosition | null;
  /** De combien le prix sort de la fourchette, en pourcentage ; absent quand il y est. */
  gapPercent: number | null;
  /** Écart au prix au m² des annonces comparables (0,2 = 20 % au-dessus) ; absent sans repère fiable. */
  marketGap: number | null;
  /** Au-delà du seuil de la suggestion « Revoir le prix avec le vendeur ». */
  marketWellAbove: boolean;
  updatedAt: string | null;
  updatedBy: string | null;
}

/** Conditions de location, lues sur l'annonce du bien. */
export interface MandateConditions {
  /** Une annonce de location existe et n'est pas archivée. */
  editable: boolean;
  monthlyCharges: number | null;
  chargesIncluded: boolean | null;
  depositMonths: number | null;
  /** Le dépôt de garantie en dirhams, au loyer de l'annonce. */
  depositAmount: number | null;
  minLeaseMonths: number | null;
  /** AAAA-MM-JJ. */
  availableFrom: string | null;
}

/**
 * Honoraires d'un mandat de vente (SF-03 EX-CRM-086). Ceux du mandat signé sur Atlas, sinon ceux
 * que l'agence a saisis dans le dossier pour un mandat conclu sur papier ou verbalement.
 */
export interface MandateFees {
  commissionKind: 'PERCENT' | 'FLAT' | null;
  commissionValue: number | null;
  commissionPayer: 'SELLER' | 'BUYER' | 'SHARED' | null;
  /** `MANDATE` : mandat signé sur Atlas. `DOSSIER` : saisis dans le dossier. Absente : inconnus. */
  source: 'MANDATE' | 'DOSSIER' | null;
  /** Aucun mandat signé sur Atlas ne les porte : ils se saisissent dans le dossier. */
  editable: boolean;
  updatedAt: string | null;
  updatedBy: string | null;
}

export interface DossierMandateTermsView {
  dossierId: number;
  kind: MandateTermsKind;
  price: number | null;
  /** `LISTING` : prix de l'annonce. `PROPERTY` : prix attendu par le propriétaire. */
  priceSource: 'LISTING' | 'PROPERTY' | null;
  currency: string;
  /** Annonce sur laquelle se lisent le prix et les conditions. */
  listingId: number | null;
  pricing: MandatePricing | null;
  conditions: MandateConditions | null;
  /** Vente seulement. */
  fees?: MandateFees | null;
}

/**
 * Un champ absent est vidé. Vente : la fourchette et, pour un mandat conclu hors d'Atlas, les trois
 * champs des honoraires (tous ou aucun). Location : les cinq conditions.
 */
export interface DossierMandateTermsRequest {
  estimateLow?: number | null;
  estimateHigh?: number | null;
  monthlyCharges?: number | null;
  chargesIncluded?: boolean | null;
  depositMonths?: number | null;
  minLeaseMonths?: number | null;
  availableFrom?: string | null;
  commissionKind?: 'PERCENT' | 'FLAT' | null;
  commissionValue?: number | null;
  commissionPayer?: 'SELLER' | 'BUYER' | 'SHARED' | null;
}

/**
 * Prix et conditions d'un mandat (SF-03 EX-CRM-070 à 075, 086). L'estimation de l'agence et les
 * honoraires d'un mandat conclu hors d'Atlas restent dans le dossier ; les conditions de location sont celles de l'annonce, lues et écrites sur elle.
 */
@Injectable({ providedIn: 'root' })
export class DossierMandateTermsApiService {
  private readonly http = inject(HttpClient);
  private readonly silent = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

  read(dossierId: number): Observable<DossierMandateTermsView> {
    return this.http.get<DossierMandateTermsView>(`/api/v1/dossiers/${dossierId}/mandate-terms`, this.silent);
  }

  save(dossierId: number, request: DossierMandateTermsRequest): Observable<DossierMandateTermsView> {
    return this.http.put<DossierMandateTermsView>(`/api/v1/dossiers/${dossierId}/mandate-terms`, request, this.silent);
  }
}
