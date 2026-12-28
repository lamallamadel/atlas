import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** L'écran de vérification montre l'erreur lui-même : l'intercepteur ne la répète pas. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Modération des annonces de particuliers (plateforme, rôle SUPER_ADMIN). */
export interface PendingOwnerAnnonce {
  id: number;
  ownerOrgId: string;
  ownerName: string;
  title: string;
  description: string | null;
  city: string | null;
  district: string | null;
  price: number | null;
  fraudScore: number | null;
  duplicateStatut: string | null;
  photoCount: number;
  photoIds: number[];
  requestedAt: string;
  /** Attente en minutes ouvrées de l'équipe Atlas (lun.-ven., 9 h-18 h, Casablanca). */
  waitingBusinessMinutes: number;
  /** Délai cible de 4 heures ouvrées dépassé (spec 13, Q6). */
  overTarget: boolean;
  /** Suspendue par Atlas après un signalement : message envoyé au propriétaire, sinon null. */
  holdMessage?: string | null;
}

@Injectable({ providedIn: 'root' })
export class OwnerModerationApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/admin/moderation/owner-annonces';

  pending(): Observable<PendingOwnerAnnonce[]> {
    return this.http.get<PendingOwnerAnnonce[]>(this.base);
  }

  photoBlobUrl(annonceId: number, mediaId: number): Observable<string> {
    return this.http
      .get(`${this.base}/${annonceId}/photos/${mediaId}`, { responseType: 'blob' })
      .pipe(map(blob => URL.createObjectURL(blob)));
  }

  approve(id: number, note?: string): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/approve`, { note: note ?? null }, silent());
  }

  reject(id: number, note: string): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/reject`, { note }, silent());
  }
}
