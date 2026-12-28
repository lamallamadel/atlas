import { Component, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { NgTemplateOutlet } from '@angular/common';
import {
  DsButtonComponent,
  DsIconComponent,
  DsRadioGroupComponent,
  DsRadioOption,
  DsCheckboxComponent,
  DsSelectComponent,
  DsSelectOption,
  DsProgressBarComponent,
  DsToastService,
  DsDialogHeaderComponent,
  DsDialogContentComponent,
  DsDialogActionsComponent
} from '../design-system';
import {
  DuplicateMode,
  ImportKind,
  ImportOptions,
  ImportOutcome,
  ImportReport,
  ListingImportApiService,
  ListingImportPreview,
  outcomeLabel,
  reportCsv
} from '../services/listing-import-api.service';
import { AuthService } from '../services/auth.service';

const MAX_BYTES = 10 * 1024 * 1024;
const ACCEPTED = ['.xlsx', '.csv'];

function errorDetail(err: unknown, fallback: string): string {
  const e = err as HttpErrorResponse;
  if (e?.status === 403) return "Vous n'avez pas le droit de faire cet import ainsi.";
  const detail = e?.error?.detail;
  return typeof detail === 'string' && detail.trim() ? detail : fallback;
}

const TEXTS: Record<ImportKind, { title: string; intro: string; item: string; run: string }> = {
  listings: {
    title: 'Importer des annonces',
    intro: 'Reprenez vos annonces depuis Excel (.xlsx) ou un fichier CSV, avec ou sans les propriétaires.',
    item: 'annonce',
    run: 'Importer les annonces'
  },
  contacts: {
    title: 'Importer des contacts',
    intro: 'Reprenez vos contacts depuis Excel (.xlsx) ou un fichier CSV, sans créer de dossier.',
    item: 'contact',
    run: 'Importer les contacts'
  },
  leads: {
    title: 'Importer des leads',
    intro: 'Reprenez vos clients depuis Excel (.xlsx) ou un fichier CSV : chaque ligne devient un dossier.',
    item: 'lead',
    run: 'Importer les leads'
  }
};

/**
 * Import Excel ou CSV d'annonces et propriétaires, de contacts ou de leads (SF-31), en quatre
 * temps : fichier, feuille et correspondance des colonnes, simulation qui n'écrit rien, bilan. La
 * simulation et le bilan donnent les mêmes quatre compteurs et la raison de chaque ligne, et se
 * téléchargent en CSV. Un doublon est complété par défaut ; seul l'administrateur peut remplacer.
 * Aucun consentement n'est déduit du fichier, aucun message n'est envoyé.
 */
@Component({
  selector: 'app-listing-import-dialog',
  standalone: true,
  imports: [
    FormsModule,
    NgTemplateOutlet,
    DsButtonComponent,
    DsIconComponent,
    DsRadioGroupComponent,
    DsCheckboxComponent,
    DsSelectComponent,
    DsProgressBarComponent,
    DsDialogHeaderComponent,
    DsDialogContentComponent,
    DsDialogActionsComponent
  ],
  templateUrl: './listing-import-dialog.component.html',
  styleUrls: ['./listing-import-dialog.component.css']
})
export class ListingImportDialogComponent {
  private readonly api = inject(ListingImportApiService);
  private readonly toast = inject(DsToastService);
  private readonly auth = inject(AuthService, { optional: true });
  readonly dialogRef = inject<DialogRef<ImportReport | null>>(DialogRef);

  private readonly data = inject<{ kind?: ImportKind; contacts?: boolean } | null>(DIALOG_DATA, { optional: true });
  /** Annonces par défaut ; { kind: 'contacts' } ou { kind: 'leads' } pour les autres imports. */
  readonly kind: ImportKind = this.data?.kind ?? (this.data?.contacts ? 'contacts' : 'listings');
  readonly texts = TEXTS[this.kind];
  readonly contacts = this.kind === 'contacts';
  readonly leads = this.kind === 'leads';

  file: File | null = null;
  preview: ListingImportPreview | null = null;
  simulation: ImportReport | null = null;
  /** Lignes dont l'agent a coché le propriétaire déjà connu ; rien n'est coché d'office (EX-CRM-003). */
  linkedRows = new Set<number>();
  result: ImportReport | null = null;
  busy = false;
  /** Champ choisi pour chaque colonne (index de colonne → clé de champ, '' = ignorée). */
  columnField: string[] = [];
  defaultType: 'SALE' | 'RENT' = 'SALE';
  duplicates: DuplicateMode = 'COMPLETE';
  sheet: string | null = null;

  readonly typeOptions: DsRadioOption[] = [
    { value: 'SALE', label: 'Vente' },
    { value: 'RENT', label: 'Location' }
  ];

  readonly outcomeLabel = outcomeLabel;

  get canReplace(): boolean {
    return !!this.auth?.hasRole('ADMIN');
  }

  get duplicateOptions(): DsRadioOption[] {
    const options: DsRadioOption[] = [
      { value: 'COMPLETE', label: 'Compléter', description: 'Seuls les champs vides de la fiche existante sont remplis.' },
      { value: 'IGNORE', label: 'Ignorer', description: 'La fiche existante ne change pas.' }
    ];
    if (this.canReplace) {
      options.push({ value: 'REPLACE', label: 'Remplacer', description: 'Les valeurs du fichier remplacent celles de la fiche ; une cellule vide n’efface rien.' });
    }
    return options;
  }

  get step(): 'file' | 'mapping' | 'simulation' | 'result' {
    if (this.result) return 'result';
    if (this.simulation) return 'simulation';
    if (this.preview) return 'mapping';
    return 'file';
  }

  /** Feuilles du classeur, une feuille vide signalée (EX-QDD-004). */
  sheetOptions(): DsSelectOption[] {
    return (this.preview?.sheets ?? []).map(s => ({
      value: s.name,
      label: s.filledRows ? s.name : `${s.name} (vide)`,
      disabled: !s.filledRows
    }));
  }

  hasSeveralSheets(): boolean {
    return (this.preview?.sheets?.length ?? 0) > 1;
  }

  fieldOptions(): DsSelectOption[] {
    const fields = this.preview?.fields ?? [];
    return [
      { value: '', label: 'Ne pas importer' },
      ...fields.map(f => ({ value: f.key, label: f.required ? `${f.label} (obligatoire)` : f.label }))
    ];
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const chosen = input.files?.[0];
    input.value = '';
    if (chosen) this.choose(chosen);
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    const chosen = event.dataTransfer?.files?.[0];
    if (chosen) this.choose(chosen);
  }

  choose(chosen: File): void {
    const name = chosen.name.toLowerCase();
    if (name.endsWith('.xls')) {
      this.toast.error('Ancien format Excel : enregistrez le fichier en .xlsx ou en CSV.');
      return;
    }
    if (!ACCEPTED.some(ext => name.endsWith(ext))) {
      this.toast.error('Choisissez un fichier Excel (.xlsx) ou CSV.');
      return;
    }
    if (chosen.size > MAX_BYTES) {
      this.toast.error('Le fichier ne doit pas dépasser 10 Mo.');
      return;
    }
    this.file = chosen;
    this.read(null);
  }

  /** Autre feuille du classeur : relue, correspondance proposée de nouveau. */
  changeSheet(name: string): void {
    if (!name || name === this.preview?.sheet) return;
    this.read(name);
  }

  private read(sheet: string | null): void {
    if (!this.file) return;
    this.busy = true;
    this.api.preview(this.file, this.kind, sheet).subscribe({
      next: preview => {
        this.busy = false;
        this.preview = preview;
        this.sheet = preview.sheet ?? null;
        this.columnField = preview.columns.map(c => c.suggestedField ?? '');
      },
      error: err => {
        this.busy = false;
        if (!this.preview) this.file = null;
        this.toast.error(errorDetail(err, 'Ce fichier ne peut pas être lu. Enregistrez-le en .xlsx ou en .csv.'));
      }
    });
  }

  /** Correspondance envoyée au serveur : { CHAMP: index de colonne }. */
  mapping(): Record<string, number> {
    const mapping: Record<string, number> = {};
    this.columnField.forEach((field, index) => {
      if (field) mapping[field] = index;
    });
    return mapping;
  }

  /** Champs choisis pour plusieurs colonnes. */
  duplicatedFields(): string[] {
    const counts = new Map<string, number>();
    for (const field of this.columnField) {
      if (field) counts.set(field, (counts.get(field) ?? 0) + 1);
    }
    return [...counts].filter(([, n]) => n > 1).map(([field]) => this.labelOf(field));
  }

  missingRequired(): string[] {
    const chosen = new Set(this.columnField.filter(Boolean));
    if (this.contacts) {
      return [
        ...(chosen.has('NAME') || chosen.has('LAST_NAME') ? [] : ['Nom']),
        ...(chosen.has('PHONE') || chosen.has('EMAIL') ? [] : ['Téléphone ou e-mail'])
      ];
    }
    if (this.leads) {
      return [
        ...(chosen.has('NAME') || chosen.has('LAST_NAME') || chosen.has('FIRST_NAME') ? [] : ['Nom']),
        ...(chosen.has('PHONE') ? [] : ['Téléphone'])
      ];
    }
    return (this.preview?.fields ?? []).filter(f => f.required && !chosen.has(f.key)).map(f => f.label);
  }

  hasTypeColumn(): boolean {
    return this.columnField.includes('TYPE');
  }

  canSimulate(): boolean {
    return !!this.file && !this.busy && this.missingRequired().length === 0
      && this.duplicatedFields().length === 0;
  }

  private options(): ImportOptions {
    return {
      sheet: this.sheet,
      mapping: this.mapping(),
      duplicates: this.duplicates,
      defaultType: this.kind === 'listings' ? this.defaultType : null
    };
  }

  /** Simulation : mêmes contrôles que l'import, rien n'est écrit (EX-QDD-001). */
  simulate(): void {
    if (!this.file || !this.canSimulate()) return;
    this.busy = true;
    this.api.simulate(this.file, this.kind, this.options()).subscribe({
      next: report => {
        this.busy = false;
        this.simulation = report;
        this.linkedRows = new Set<number>();
      },
      error: err => {
        this.busy = false;
        this.toast.error(errorDetail(err, "La simulation n'a pas abouti. Rien n'a été enregistré."));
      }
    });
  }

  canImport(): boolean {
    return !!this.simulation && !this.busy && (this.simulation.created + this.simulation.completed) > 0;
  }

  /** L'import relit le fichier et refait les contrôles ; le bilan dit ce qui a changé depuis la simulation. */
  startImport(): void {
    if (!this.file || !this.canImport()) return;
    this.busy = true;
    const linked = (this.simulation?.ownerProposals ?? []).filter(o => this.linkedRows.has(o.row));
    this.api.run(this.file, this.kind, this.options(), this.simulation, linked).subscribe({
      next: report => {
        this.busy = false;
        this.result = report;
      },
      error: err => {
        this.busy = false;
        this.toast.error(errorDetail(err, "L'import n'a pas abouti. Rien n'a été enregistré."));
      }
    });
  }

  toggleOwner(row: number, checked: boolean): void {
    if (checked) this.linkedRows.add(row);
    else this.linkedRows.delete(row);
  }

  /** Retour à la correspondance, pour corriger avant de simuler de nouveau. */
  backToMapping(): void {
    this.simulation = null;
  }

  back(): void {
    this.preview = null;
    this.simulation = null;
    this.file = null;
    this.sheet = null;
    this.columnField = [];
  }

  /** Lignes à montrer : celles qui ne sont pas simplement créées, et toutes au besoin. */
  linesToShow(report: ImportReport): ImportReport['lines'] {
    return report.lines.filter(l => l.outcome !== 'CREATED' || !!l.reason && !/^Nouve(au|lle)/.test(l.reason));
  }

  outcomeClass(outcome: ImportOutcome): string {
    return outcome === 'REFUSED' ? 'lid-error' : outcome === 'IGNORED' ? 'lid-faint' : '';
  }

  /** Bilan ou simulation en CSV, avec la raison de chaque ligne (EX-QDD-005). */
  download(report: ImportReport): void {
    const blob = new Blob([reportCsv(report)], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    const base = (report.filename || 'import').replace(/\.[^.]+$/, '');
    a.href = url;
    a.download = `${base}-${report.simulation ? 'simulation' : 'bilan'}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  }

  close(): void {
    this.dialogRef.close(this.result);
  }

  private labelOf(key: string): string {
    return this.preview?.fields.find(f => f.key === key)?.label ?? key;
  }
}
