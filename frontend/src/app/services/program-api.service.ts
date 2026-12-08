import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export type LotType = 'APARTMENT' | 'VILLA' | 'COMMERCIAL' | 'LAND';
export type LotStatus = 'AVAILABLE' | 'RESERVED' | 'SOLD';
export type ReservationStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED';

export interface Program {
  id: number;
  name: string;
  description?: string;
  location?: string;
  city?: string;
  deliveryDate?: string;
  totalLots: number;
  availableLots: number;
  minPrice?: number | null;
  currency?: string;
  /** DRAFT : visible de l'agence seule ; ACTIVE : publié sur le portail, réservation en ligne ouverte. */
  status?: 'DRAFT' | 'ACTIVE' | 'COMPLETED' | 'CANCELLED';
  virtualTourUrl?: string | null;
  viewCount?: number;
}
export interface CreateProgram { name: string; city?: string; location?: string; description?: string; deliveryDate?: string }

export interface ProgramLot {
  id: number;
  programId: number;
  lotNumber: string;
  type: LotType;
  surface?: number | null;
  floorNumber?: number | null;
  bedrooms?: number | null;
  bathrooms?: number | null;
  price: number;
  status: LotStatus;
  virtualTourUrl?: string | null;
}
export interface CreateLot { lotNumber: string; type: LotType; price: number; surface?: number; floorNumber?: number; bedrooms?: number }

export interface LotReservation {
  id: number;
  lotId: number;
  dossierId: number;
  dossierName?: string | null;
  status: ReservationStatus;
  depositAmount?: number | null;
  reservationDate?: string;
  expiryDate?: string | null;
  /** AGENT : réservée par l'agence ; ONLINE : par l'acheteur sur le portail. */
  channel?: 'AGENT' | 'ONLINE';
}

/** Statistiques d'un programme (consultations de la page publique, réservations, ventes). */
export interface ProgramStats {
  views: number;
  onlineReservations: number;
  agencyReservations: number;
  pendingReservations: number;
  confirmedSales: number;
  cancelledReservations: number;
  lotsSold: number;
  lotsAvailable: number;
  lotsTotal: number;
  salesAmount: number;
}
export type ProgramChanges = Partial<Pick<Program, 'name' | 'description' | 'location' | 'city' | 'deliveryDate' | 'virtualTourUrl'>>;

/** L'écran affiche lui-même l'erreur (lot déjà pris, réservation expirée…). */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Programmes neufs : programmes, lots et réservations (module `module.neuf`). */
@Injectable({ providedIn: 'root' })
export class ProgramApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/programs';

  list(): Observable<Program[]> { return this.http.get<Program[]>(this.base); }
  get(id: number): Observable<Program> { return this.http.get<Program>(`${this.base}/${id}`); }
  create(body: CreateProgram): Observable<Program> { return this.http.post<Program>(this.base, body, silent()); }
  update(id: number, changes: ProgramChanges): Observable<Program> {
    return this.http.patch<Program>(`${this.base}/${id}`, changes, silent());
  }
  publish(id: number): Observable<Program> { return this.http.post<Program>(`${this.base}/${id}/publish`, {}, silent()); }
  unpublish(id: number): Observable<Program> { return this.http.post<Program>(`${this.base}/${id}/unpublish`, {}, silent()); }
  stats(id: number): Observable<ProgramStats> { return this.http.get<ProgramStats>(`${this.base}/${id}/stats`); }
  updateLot(programId: number, lotId: number, changes: { price?: number; virtualTourUrl?: string | null }): Observable<ProgramLot> {
    return this.http.patch<ProgramLot>(`${this.base}/${programId}/lots/${lotId}`, changes, silent());
  }
  lots(programId: number): Observable<ProgramLot[]> { return this.http.get<ProgramLot[]>(`${this.base}/${programId}/lots`); }
  addLot(programId: number, body: CreateLot): Observable<ProgramLot> {
    return this.http.post<ProgramLot>(`${this.base}/${programId}/lots`, body, silent());
  }
  reservations(lotId: number): Observable<LotReservation[]> {
    return this.http.get<LotReservation[]>(`/api/v1/lots/${lotId}/reservations`);
  }
  reserve(lotId: number, body: { dossierId: number; depositAmount?: number }): Observable<LotReservation> {
    return this.http.post<LotReservation>(`/api/v1/lots/${lotId}/reservations`, body, silent());
  }
  confirm(lotId: number, reservationId: number): Observable<LotReservation> {
    return this.http.post<LotReservation>(`/api/v1/lots/${lotId}/reservations/${reservationId}/confirm`, {}, silent());
  }
  cancel(lotId: number, reservationId: number): Observable<LotReservation> {
    return this.http.post<LotReservation>(`/api/v1/lots/${lotId}/reservations/${reservationId}/cancel`, {}, silent());
  }
}
