import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { Observable, map } from 'rxjs';

/** Coordonnées de l'agence (`/api/v1/agency/identity`). */
export interface AgencyIdentity {
  orgId: string;
  name: string | null;
  addressLine: string | null;
  city: string | null;
  phone: string | null;
  email: string | null;
  website: string | null;
  hasLogo: boolean;
  verified: boolean;
  /** Administrateur ou manager : le serveur refuse les autres. */
  canEdit: boolean;
  /** Lot 4 : adresse de la page publique de l'agence sur le portail. */
  publicPath: string | null;
  /** Marque blanche (SF-13) : couleurs #rrggbb de l'agence ; null : celles d'Atlas. */
  brandColor?: string | null;
  accentColor?: string | null;
}

export type AgencyIdentityUpdate = Pick<
  AgencyIdentity,
  'name' | 'addressLine' | 'city' | 'phone' | 'email' | 'website' | 'brandColor' | 'accentColor'
>;

/** Ce que la page Équipe ajoute à l'annuaire. */
export interface MemberSummary {
  userId: string;
  openDossiers: number;
  hasPhoto: boolean;
}

/** L'écran affiche lui-même l'erreur : pas de seconde notification globale. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class AgencyIdentityApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/agency';

  identity(): Observable<AgencyIdentity> {
    return this.http.get<AgencyIdentity>(`${this.base}/identity`);
  }

  update(body: AgencyIdentityUpdate): Observable<AgencyIdentity> {
    return this.http.put<AgencyIdentity>(`${this.base}/identity`, body, silent());
  }

  uploadLogo(file: File): Observable<AgencyIdentity> {
    const form = new FormData();
    form.append('file', file);
    return this.http.put<AgencyIdentity>(`${this.base}/identity/logo`, form, silent());
  }

  deleteLogo(): Observable<AgencyIdentity> {
    return this.http.delete<AgencyIdentity>(`${this.base}/identity/logo`, silent());
  }

  /** Logo en URL locale (`blob:`), à libérer avec `URL.revokeObjectURL`. */
  logoUrl(): Observable<string> {
    return this.http.get(`${this.base}/identity/logo`, { responseType: 'blob' }).pipe(map((b) => URL.createObjectURL(b)));
  }

  members(): Observable<MemberSummary[]> {
    return this.http.get<MemberSummary[]>(`${this.base}/members/summary`);
  }

  memberPhotoUrl(userId: string): Observable<string> {
    return this.http
      .get(`${this.base}/members/${encodeURIComponent(userId)}/photo`, { responseType: 'blob' })
      .pipe(map((b) => URL.createObjectURL(b)));
  }
}

/** Formats et poids acceptés pour une photo ou un logo (le serveur vérifie aussi le contenu). */
export const IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
export const IMAGE_MAX_BYTES = 5 * 1024 * 1024;

export function imageError(file: File): string | null {
  if (!IMAGE_TYPES.includes(file.type)) return 'Formats acceptés : JPEG, PNG ou WebP.';
  if (file.size > IMAGE_MAX_BYTES) return 'Image trop lourde : 5 Mo au plus.';
  return null;
}
