import { HttpClient, HttpContext, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { StatusChangeRequestView } from './status-approval-api.service';

export interface SaleListing { id: number; title: string | null; city: string | null; price: number | null; currency: string | null; online: boolean }

export interface SaleForm {
  /** Location : le prix est un loyer mensuel. */
  rental: boolean;
  suggestedAnnonceId: number | null;
  listings: SaleListing[];
  upcoming: { id: number; startTime: string; location: string | null }[];
  /** Mandat : dernière offre acceptée par le propriétaire. */
  suggestedPrice?: number | null;
  /** Mandat : bien confié sans annonce en cours. */
  property?: { title: string | null; city: string | null } | null;
}

export interface SaleRequest {
  /** Vide : pas d'annonce de l'agence pour ce bien. */
  annonceId: number | null;
  finalPrice: number;
  closedOn: string;
  wonReason: string | null;
  withdrawListing: boolean;
  cancelAppointments: boolean;
}

/** Conclusion d'une vente ou d'une location (acheteur, locataire, mandat). */
@Injectable({ providedIn: 'root' })
export class DossierSaleApiService {
  private readonly http = inject(HttpClient);
  private readonly context = new HttpContext().set(SILENT_HTTP_ERRORS, true);

  form(dossierId: number): Observable<SaleForm> {
    return this.http.get<SaleForm>(`/api/v1/dossiers/${dossierId}/sale`, { context: this.context });
  }

  /** 204 : conclu ; 202 : la demande attend un manager. */
  conclude(dossierId: number, sale: SaleRequest): Observable<HttpResponse<StatusChangeRequestView>> {
    return this.http.post<StatusChangeRequestView>(`/api/v1/dossiers/${dossierId}/sale`, sale, { observe: 'response', context: this.context });
  }
}
