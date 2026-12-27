import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';

/** Champ d'annonce auquel une colonne du fichier peut correspondre. */
export interface ListingImportField {
  key: string;
  label: string;
  required: boolean;
}

export interface ListingImportColumn {
  index: number;
  header: string;
  samples: string[];
  suggestedField: string | null;
}

/** POST /api/v1/annonces/import/preview : lecture du fichier, rien n'est écrit. */
export interface ListingImportPreview {
  filename: string;
  totalRows: number;
  columns: ListingImportColumn[];
  fields: ListingImportField[];
}

export interface ListingImportRowMessage {
  row: number;
  column: string | null;
  message: string;
}

/** POST /api/v1/annonces/import */
export interface ListingImportResult {
  totalRows: number;
  listingsCreated: number;
  ownersCreated: number;
  skippedDuplicates: number;
  errors: ListingImportRowMessage[];
  warnings: ListingImportRowMessage[];
}

/** POST /api/v1/contacts/import */
interface ContactImportResult {
  totalRows: number;
  created: number;
  alreadyKnown: number;
  errors: ListingImportRowMessage[];
  warnings: ListingImportRowMessage[];
}

/** Import d'annonces et de propriétaires depuis Excel (.xlsx) ou CSV (vague 3, action 11). */
@Injectable({ providedIn: 'root' })
export class ListingImportApiService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = '/api/v1/annonces/import';
  private readonly contactsUrl = '/api/v1/contacts/import';

  preview(file: File, contacts = false): Observable<ListingImportPreview> {
    const form = new FormData();
    form.append('file', file);
    return this.http.post<ListingImportPreview>(`${contacts ? this.contactsUrl : this.apiUrl}/preview`, form);
  }

  /** Contacts seuls, sans dossier ; le bilan prend la forme de celui des annonces. */
  importContacts(file: File, mapping: Record<string, number>): Observable<ListingImportResult> {
    const form = new FormData();
    form.append('file', file);
    form.append('mapping', JSON.stringify(mapping));
    return this.http.post<ContactImportResult>(this.contactsUrl, form).pipe(
      map(r => ({
        totalRows: r.totalRows,
        listingsCreated: r.created,
        ownersCreated: 0,
        skippedDuplicates: r.alreadyKnown,
        errors: r.errors,
        warnings: r.warnings
      }))
    );
  }

  importListings(
    file: File,
    mapping: Record<string, number>,
    defaultType: 'SALE' | 'RENT' | null
  ): Observable<ListingImportResult> {
    const form = new FormData();
    form.append('file', file);
    form.append('mapping', JSON.stringify(mapping));
    if (defaultType) {
      form.append('defaultType', defaultType);
    }
    return this.http.post<ListingImportResult>(this.apiUrl, form);
  }
}
