import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Document rattaché à une pièce. */
export interface DossierPieceDocument {
  id: number;
  fileName: string;
}

/** Une pièce attendue d'un dossier et son état (SF-03 EX-CRM-059). */
export interface DossierPiece {
  code: string;
  label: string;
  received: boolean;
  /** D'où vient la réception ; absente tant que la pièce est attendue. */
  source: 'DOCUMENT' | 'SIGNED_ON_ATLAS' | 'SEEN_ON_SITE' | null;
  documents: DossierPieceDocument[];
  /** L'agent l'a déclarée vue sur place, même si un document l'a rejointe depuis. */
  seenOnSite: boolean;
  seenBy: string | null;
  seenAt: string | null;
  /** Date de signature du mandat sur Atlas, pour la pièce « Mandat signé ». */
  signedAt: string | null;
}

/** `total` à zéro : ce type de dossier n'a pas de pièce attendue. */
export interface DossierPieces {
  dossierId: number;
  caseType: string;
  total: number;
  received: number;
  pieces: DossierPiece[];
}

/** Une pièce de la liste d'une agence ; `system` : elle vient du modèle d'Atlas. */
export interface PieceRule {
  code: string;
  label: string;
  system: boolean;
}

/** Liste des pièces d'un type ; `custom` : l'agence a réglé la sienne. */
export interface PieceTypeRules {
  caseType: string;
  custom: boolean;
  pieces: PieceRule[];
}

/** Pièce envoyée au réglage : sans code, c'est une pièce nouvelle. */
export interface PieceRuleItem {
  code: string | null;
  label: string;
}

/** Pièces attendues par type de dossier (SF-03 EX-CRM-058 à 063). */
@Injectable({ providedIn: 'root' })
export class DossierPieceApiService {
  private readonly http = inject(HttpClient);
  /** L'écran affiche lui-même le refus, près de ce qui l'a provoqué. */
  private readonly silent = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

  pieces(dossierId: number): Observable<DossierPieces> {
    return this.http.get<DossierPieces>(`/api/v1/dossiers/${dossierId}/pieces`, this.silent);
  }

  markSeen(dossierId: number, code: string): Observable<DossierPieces> {
    return this.http.put<DossierPieces>(`/api/v1/dossiers/${dossierId}/pieces/${encodeURIComponent(code)}/seen`, null, this.silent);
  }

  unmarkSeen(dossierId: number, code: string): Observable<DossierPieces> {
    return this.http.delete<DossierPieces>(`/api/v1/dossiers/${dossierId}/pieces/${encodeURIComponent(code)}/seen`, this.silent);
  }

  rules(): Observable<PieceTypeRules[]> {
    return this.http.get<PieceTypeRules[]>('/api/v1/dossier-piece-rules', this.silent);
  }

  replaceRules(caseType: string, pieces: PieceRuleItem[]): Observable<PieceTypeRules> {
    return this.http.put<PieceTypeRules>(`/api/v1/dossier-piece-rules/${caseType}`, { pieces }, this.silent);
  }

  resetRules(caseType: string): Observable<PieceTypeRules> {
    return this.http.delete<PieceTypeRules>(`/api/v1/dossier-piece-rules/${caseType}`, this.silent);
  }
}
