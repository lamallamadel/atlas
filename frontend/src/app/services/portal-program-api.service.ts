import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { PublicAgency } from './portail.service';

export interface PublicLot {
  id: number;
  lotNumber: string;
  type: 'APARTMENT' | 'VILLA' | 'COMMERCIAL' | 'LAND' | null;
  surface: number | null;
  floorNumber: number | null;
  bedrooms: number | null;
  price: number | null;
  status: 'AVAILABLE' | 'RESERVED' | 'SOLD';
  virtualTourUrl: string | null;
  planImageUrl: string | null;
}

export interface PublicProgram {
  id: number;
  name: string;
  description: string | null;
  location: string | null;
  city: string | null;
  deliveryDate: string | null;
  minPrice: number | null;
  currency: string | null;
  availableLots: number;
  totalLots: number;
  virtualTourUrl: string | null;
  agency: PublicAgency | null;
  lots: PublicLot[];
}

export interface OnlineReservation { reservationId: number; programName: string; lotNumber: string; expiryDate: string | null }
/** language : langue dans laquelle la case de consentement a été lue (SF-31, EX-QDD-030). */
export interface ReservationVisitor { name: string; phone?: string; email?: string; message?: string; consent: boolean; language?: 'fr' | 'ar' }

/** Programmes neufs publiés, sans compte (portail). */
@Injectable({ providedIn: 'root' })
export class PortalProgramApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/portal/programmes';

  list(): Observable<PublicProgram[]> { return this.http.get<PublicProgram[]>(this.base); }
  get(id: number): Observable<PublicProgram> {
    return this.http.get<PublicProgram>(`${this.base}/${id}`, { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }
  reserve(programId: number, lotId: number, visitor: ReservationVisitor): Observable<OnlineReservation> {
    return this.http.post<OnlineReservation>(`${this.base}/${programId}/lots/${lotId}/reservations`, visitor,
      { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }
}

export { embeddableTour } from '../utils/embeds';

/**
 * Mensualité d'un prêt amortissable à taux fixe (hors assurance et frais).
 * `annualRatePct` en %, `years` en années. Taux nul : capital / nombre de mois.
 */
export function monthlyPayment(principal: number, annualRatePct: number, years: number): number {
  const n = Math.round(years * 12);
  if (!(principal > 0) || !(n > 0)) return 0;
  const r = annualRatePct / 100 / 12;
  if (!(r > 0)) return principal / n;
  return (principal * r) / (1 - Math.pow(1 + r, -n));
}
