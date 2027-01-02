import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Ce que la carte dit de l'étape « Dossier complet » au regard des pièces du candidat. */
export type RetainedCandidateHint = 'NONE' | 'READY_FOR_COMPLETE' | 'PIECES_MISSING' | 'NO_CANDIDATE';

/** Le dossier du candidat retenu et l'état de ses pièces. */
export interface RetainedCandidate {
  dossierId: number | null;
  name: string | null;
  /** L'utilisateur a le droit de lire ce dossier ; sinon ni nom, ni numéro, ni pièces ne sont donnés. */
  visible: boolean;
  received: number;
  total: number;
  /** Libellés des pièces encore attendues. */
  missing: string[];
  complete: boolean;
}

export interface DossierRetainedCandidate {
  dossierId: number;
  /** Absent tant qu'aucun candidat n'est retenu. */
  candidate: RetainedCandidate | null;
  retainedBy: string | null;
  retainedAt: string | null;
  /** Le mandat est à « Dossier complet » ou plus loin. */
  completeStageReached: boolean;
  hint: RetainedCandidateHint;
}

/** Dossier de locataire proposé au choix. */
export interface RetainedCandidateOption {
  dossierId: number;
  name: string | null;
  statusCode: string | null;
  /** Il porte sur une annonce du bien du mandat. */
  onListing: boolean;
  /** C'est le candidat déjà retenu. */
  retained: boolean;
}

/**
 * Candidat retenu d'un mandat de location (SF-03 EX-CRM-087 à 089) : le lien entre le mandat et le
 * dossier du locataire que le bailleur retient. Il renseigne l'étape « Dossier complet », sans la
 * déclencher ni la bloquer (R-CRM-14).
 */
@Injectable({ providedIn: 'root' })
export class DossierRetainedCandidateApiService {
  private readonly http = inject(HttpClient);
  private readonly silent = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };
  private readonly url = (dossierId: number) => `/api/v1/dossiers/${dossierId}/retained-candidate`;

  read(dossierId: number): Observable<DossierRetainedCandidate> {
    return this.http.get<DossierRetainedCandidate>(this.url(dossierId), this.silent);
  }

  /** Dossiers de locataire en cours de l'agence, ceux du bien d'abord ; `q` cherche dans le nom. */
  options(dossierId: number, q = ''): Observable<RetainedCandidateOption[]> {
    const params = q.trim() ? new HttpParams().set('q', q.trim()) : new HttpParams();
    return this.http.get<RetainedCandidateOption[]>(`${this.url(dossierId)}/options`, { ...this.silent, params });
  }

  retain(dossierId: number, candidateDossierId: number): Observable<DossierRetainedCandidate> {
    return this.http.put<DossierRetainedCandidate>(this.url(dossierId), { candidateDossierId }, this.silent);
  }

  release(dossierId: number): Observable<DossierRetainedCandidate> {
    return this.http.delete<DossierRetainedCandidate>(this.url(dossierId), this.silent);
  }
}
