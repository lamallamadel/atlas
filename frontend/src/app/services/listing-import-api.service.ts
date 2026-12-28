import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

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

/** Feuille d'un classeur Excel ; filledRows = 0 : feuille vide (SF-31, EX-QDD-004). */
export interface ImportSheet {
  name: string;
  filledRows: number;
}

/** POST …/import/preview : lecture du fichier, rien n'est écrit. */
export interface ListingImportPreview {
  filename: string;
  totalRows: number;
  columns: ListingImportColumn[];
  fields: ListingImportField[];
  /** Feuille lue (classeur) ; null pour un CSV. */
  sheet?: string | null;
  sheets?: ImportSheet[];
}

export interface ListingImportRowMessage {
  row: number;
  column: string | null;
  message: string;
}

export type ImportOutcome = 'CREATED' | 'COMPLETED' | 'IGNORED' | 'REFUSED';

/**
 * Face à une fiche déjà connue : compléter (défaut), ignorer, remplacer (administrateur) ; pour une
 * ligne, « autre personne » crée une fiche de plus (SF-03, EX-CRM-041).
 */
export type DuplicateMode = 'COMPLETE' | 'IGNORE' | 'REPLACE' | 'CREATE';

/** `dossiers` : leads dont l'agent choisit le type de dossier (SF-03, EX-CRM-040). */
export type ImportKind = 'listings' | 'contacts' | 'leads' | 'dossiers' | 'companies';

/**
 * Simulation ou bilan d'un import (SF-31) : quatre compteurs, puis le sort de chaque ligne et sa
 * raison. `changed` : lignes passées d'une case à l'autre depuis la simulation.
 */
export interface ImportReport {
  kind: string;
  filename: string;
  sheet: string | null;
  simulation: boolean;
  totalRows: number;
  created: number;
  completed: number;
  ignored: number;
  refused: number;
  /** `match` : fiche déjà connue de la ligne ; `cells` : cellules d'une ligne refusée (SF-03). */
  lines: ImportLine[];
  errors: ListingImportRowMessage[];
  warnings: ListingImportRowMessage[];
  changed: { row: number; expected: ImportOutcome; actual: ImportOutcome }[];
  ownersCreated: number | null;
  ownersLinked: number | null;
  /** Annonces : propriétaires déjà connus que la simulation propose ; rattachés seulement si l'agent coche la ligne (EX-QDD-013). */
  ownerProposals?: OwnerProposal[];
  importJobId: number | null;
}

/** Propriétaire déjà connu trouvé pour une ligne du fichier d'annonces. */
export interface OwnerProposal {
  row: number;
  contactId: number;
  name: string;
}

export interface ImportLine {
  row: number;
  outcome: ImportOutcome;
  reason: string;
  match?: string | null;
  cells?: (string | null)[] | null;
}

/** Bilan rendu par la fenêtre d'import à qui l'a ouverte. */
export type ListingImportResult = ImportReport;

/** Réglages communs à la simulation et à l'import. */
export interface ImportOptions {
  sheet?: string | null;
  mapping: Record<string, number>;
  duplicates: DuplicateMode;
  /** Annonces seulement : transaction des lignes sans valeur. */
  defaultType?: 'SALE' | 'RENT' | null;
  /** Choix de l'agent pour une ligne en doublon (EX-CRM-041). */
  rowModes?: Record<number, DuplicateMode>;
  /** Cellules corrigées dans l'aperçu : ligne → colonne → valeur (EX-CRM-044). */
  corrections?: Record<number, Record<number, string>>;
  /** Accord déclaré pour tout le fichier (EX-CRM-042) ; absent : « à recueillir ». */
  consent?: ImportConsent | null;
  /** Import de dossiers : type des dossiers créés. */
  caseType?: string | null;
}

export type ConsentChannel = 'EMAIL' | 'SMS' | 'PHONE' | 'WHATSAPP';

export interface ImportConsent {
  origin: string;
  channels: ConsentChannel[];
  type: 'TRANSACTIONNEL' | 'MARKETING';
}

/** Un import des 14 derniers jours, annulable en un clic (EX-CRM-045). */
export interface RecentImport {
  id: number;
  kind: string;
  filename: string | null;
  importedAt: string;
  importedByName: string | null;
  created: number;
  completed: number;
  ignored: number;
  refused: number;
  cancellableUntil: string;
  cancelledAt: string | null;
}

export interface CancelledImport {
  id: number;
  contacts: number;
  dossiers: number;
  companies: number;
  kept: string[];
}

/** Origine d'une personne importée (EX-QDD-032) : fichier, feuille, date et auteur de l'import. */
export interface ImportOrigin {
  kind: string;
  filename: string | null;
  sheet: string | null;
  importedAt: string | null;
  importedByName: string | null;
}

const URLS: Record<ImportKind, string> = {
  listings: '/api/v1/annonces/import',
  contacts: '/api/v1/contacts/import',
  leads: '/api/v1/leads/import',
  dossiers: '/api/v1/leads/import',
  companies: '/api/v1/companies/import'
};

/**
 * Imports Excel (.xlsx) ou CSV d'annonces et propriétaires, de contacts et de leads, en trois
 * temps (SF-31) : lecture, simulation qui n'écrit rien, import qui relit le fichier.
 */
@Injectable({ providedIn: 'root' })
export class ListingImportApiService {
  private readonly http = inject(HttpClient);

  preview(file: File, kind: ImportKind = 'listings', sheet?: string | null): Observable<ListingImportPreview> {
    const form = new FormData();
    form.append('file', file);
    if (sheet) form.append('sheet', sheet);
    return this.http.post<ListingImportPreview>(`${URLS[kind]}/preview`, form);
  }

  simulate(file: File, kind: ImportKind, options: ImportOptions): Observable<ImportReport> {
    return this.http.post<ImportReport>(`${URLS[kind]}/simulate`, this.form(file, kind, options));
  }

  /** `expected` : sort de chaque ligne annoncé par la simulation, pour que le bilan dise ce qui a changé. */
  /** `linkOwners` : propositions cochées par l'agent ; les autres lignes reçoivent un nouveau propriétaire. */
  run(file: File, kind: ImportKind, options: ImportOptions, expected?: ImportReport | null,
      linkOwners: OwnerProposal[] = []): Observable<ImportReport> {
    const form = this.form(file, kind, options);
    if (expected) {
      const byRow: Record<string, ImportOutcome> = {};
      for (const l of expected.lines) byRow[String(l.row)] = l.outcome;
      form.append('expected', JSON.stringify(byRow));
    }
    if (kind === 'listings' && linkOwners.length) {
      const byRow: Record<string, number> = {};
      for (const o of linkOwners) byRow[String(o.row)] = o.contactId;
      form.append('linkOwners', JSON.stringify(byRow));
    }
    return this.http.post<ImportReport>(URLS[kind], form);
  }

  /** Imports de contacts, sociétés, leads et dossiers des 14 derniers jours. */
  recent(): Observable<RecentImport[]> {
    return this.http.get<RecentImport[]>('/api/v1/imports');
  }

  /** Annule l'import : ce qu'il a créé est archivé ou effacé (EX-CRM-045). */
  cancel(id: number): Observable<CancelledImport> {
    return this.http.post<CancelledImport>(`/api/v1/imports/${id}/cancel`, {});
  }

  /** null si la personne du dossier n'a pas été importée (204). */
  originOfDossier(dossierId: number): Observable<ImportOrigin | null> {
    return this.http.get<ImportOrigin | null>(`/api/v1/dossiers/${dossierId}/import-origin`);
  }

  /** null si le contact n'a pas été importé (204). */
  originOfContact(contactId: number): Observable<ImportOrigin | null> {
    return this.http.get<ImportOrigin | null>(`/api/v1/contacts/${contactId}/import-origin`);
  }

  private form(file: File, kind: ImportKind, options: ImportOptions): FormData {
    const form = new FormData();
    form.append('file', file);
    if (options.sheet) form.append('sheet', options.sheet);
    form.append('mapping', JSON.stringify(options.mapping));
    form.append('duplicates', options.duplicates);
    if (kind === 'listings' && options.defaultType) {
      form.append('defaultType', options.defaultType);
    }
    if (kind === 'listings') return form;
    if (options.rowModes && Object.keys(options.rowModes).length) {
      form.append('rowModes', JSON.stringify(options.rowModes));
    }
    if (options.corrections && Object.keys(options.corrections).length) {
      form.append('corrections', JSON.stringify(options.corrections));
    }
    if (options.consent && kind !== 'companies') {
      form.append('consentOrigin', options.consent.origin);
      form.append('consentChannels', options.consent.channels.join(','));
      form.append('consentType', options.consent.type);
    }
    if (kind === 'dossiers' && options.caseType) {
      form.append('caseType', options.caseType);
    }
    return form;
  }
}

const OUTCOME_LABEL: Record<ImportOutcome, string> = {
  CREATED: 'Créée',
  COMPLETED: 'Complétée',
  IGNORED: 'Ignorée',
  REFUSED: 'Refusée'
};

export function outcomeLabel(outcome: ImportOutcome): string {
  return OUTCOME_LABEL[outcome] ?? outcome;
}

/** Bilan en CSV (point-virgule, BOM pour Excel) : ligne, sort et raison de chaque ligne (EX-QDD-005). */
export function reportCsv(report: ImportReport): string {
  const cell = (v: string | number) => {
    const s = String(v ?? '');
    return /[";\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const rows = [
    ['Ligne', 'Résultat', 'Raison'],
    ...report.lines.map(l => [l.row, outcomeLabel(l.outcome), l.reason])
  ];
  return '\uFEFF' + rows.map(r => r.map(cell).join(';')).join('\r\n') + '\r\n';
}

/**
 * Fichier d'erreurs (EX-CRM-044) : les colonnes du fichier d'origine et la raison, pour les lignes
 * restées refusées, à corriger puis réimporter.
 */
export function errorsCsv(headers: string[], report: ImportReport): string | null {
  const refused = report.lines.filter(l => l.outcome === 'REFUSED');
  if (!refused.length) return null;
  const cell = (v: string | number | null | undefined) => {
    const s = String(v ?? '');
    return /[";\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const rows = [
    [...headers, 'Ligne du fichier', 'Motif'],
    ...refused.map(l => [...headers.map((_, i) => l.cells?.[i] ?? ''), l.row, l.reason])
  ];
  return '\uFEFF' + rows.map(r => r.map(cell).join(';')).join('\r\n') + '\r\n';
}

/** Colonnes du fichier modèle de chaque import (EX-CRM-043). */
const TEMPLATES: Partial<Record<ImportKind, string[]>> = {
  contacts: ['Prénom', 'Nom de famille', 'Téléphone', 'E-mail', 'Adresse', 'Société', 'ICE de la société'],
  leads: ['Nom complet', 'Téléphone', 'E-mail', 'Origine', 'Notes', 'Société', 'ICE de la société'],
  dossiers: ['Nom complet', 'Téléphone', 'E-mail', 'Origine', 'Notes', 'Société', 'ICE de la société'],
  companies: ['Nom de la société', 'ICE', 'Registre de commerce']
};

/** Fichier modèle à remplir (CSV, point-virgule, BOM pour Excel) ; null si l'import n'en a pas. */
export function templateCsv(kind: ImportKind): string | null {
  const headers = TEMPLATES[kind];
  return headers ? '\uFEFF' + headers.join(';') + '\r\n' : null;
}

/** « Importé du fichier « clients.xlsx » le 3 janv. 2027 par Sara Alami. » */
export function importOriginText(o: ImportOrigin | null | undefined): string {
  if (!o) return '';
  const when = o.importedAt
    ? new Date(o.importedAt).toLocaleDateString('fr-FR', { day: 'numeric', month: 'short', year: 'numeric' })
    : '';
  return `Importé${o.filename ? ` du fichier « ${o.filename} »` : ''}${when ? ` le ${when}` : ''}${o.importedByName ? ` par ${o.importedByName}` : ''}.`;
}
