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
export interface ReservationVisitor { name: string; phone?: string; email?: string; message?: string; consent: boolean }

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

/** Hôtes de visite 3D acceptés (même liste que le serveur, `VirtualTours`). */
const TOUR_HOSTS = ['matterport.com', 'kuula.co', 'momento360.com', 'cloudpano.com', 'youtube.com', 'youtube-nocookie.com', 'vimeo.com'];

/**
 * Adresse intégrable d'une visite 3D, ou null si elle n'est pas en https sur un hôte accepté.
 * Un lien YouTube « watch?v= » devient son adresse d'intégration.
 */
export function embeddableTour(url: string | null | undefined): string | null {
  if (!url) return null;
  let u: URL;
  try { u = new URL(url); } catch { return null; }
  if (u.protocol !== 'https:') return null;
  const host = u.hostname.toLowerCase();
  if (!TOUR_HOSTS.some((h) => host === h || host.endsWith('.' + h))) return null;
  if (/(^|\.)youtube\.com$/.test(host) && u.pathname === '/watch' && u.searchParams.get('v')) {
    return `https://www.youtube-nocookie.com/embed/${encodeURIComponent(u.searchParams.get('v')!)}`;
  }
  if (host === 'vimeo.com' && /^\/\d+$/.test(u.pathname)) return `https://player.vimeo.com/video${u.pathname}`;
  return u.toString();
}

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
