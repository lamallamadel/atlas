import { Component, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent,
  DsIconComponent,
  DsRadioGroupComponent,
  DsRadioOption,
  DsSelectComponent,
  DsSelectOption,
  DsProgressBarComponent,
  DsToastService,
  DsDialogHeaderComponent,
  DsDialogContentComponent,
  DsDialogActionsComponent
} from '../design-system';
import {
  ListingImportApiService,
  ListingImportPreview,
  ListingImportResult,
  ListingImportRowMessage
} from '../services/listing-import-api.service';

const MAX_BYTES = 10 * 1024 * 1024;
const ACCEPTED = ['.xlsx', '.csv'];

function errorDetail(err: unknown, fallback: string): string {
  const detail = (err as HttpErrorResponse)?.error?.detail;
  return typeof detail === 'string' && detail.trim() ? detail : fallback;
}

/**
 * Import d'annonces et de propriétaires depuis Excel ou CSV (vague 3, action 11), en trois temps :
 * choix du fichier, correspondance des colonnes (proposée par le serveur, modifiable), résultat.
 * Les annonces arrivent en brouillon ; un propriétaire avec téléphone devient un dossier de
 * mandat. Rien n'est envoyé aux propriétaires.
 */
@Component({
  selector: 'app-listing-import-dialog',
  standalone: true,
  imports: [
    FormsModule,
    DsButtonComponent,
    DsIconComponent,
    DsRadioGroupComponent,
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
  readonly dialogRef = inject<DialogRef<ListingImportResult | null>>(DialogRef);

  /** Même fenêtre pour les contacts seuls ({ contacts: true }) : ni transaction ni brouillon. */
  readonly contacts = inject<{ contacts?: boolean } | null>(DIALOG_DATA, { optional: true })?.contacts === true;

  file: File | null = null;
  preview: ListingImportPreview | null = null;
  result: ListingImportResult | null = null;
  busy = false;
  /** Champ choisi pour chaque colonne (index de colonne → clé de champ, '' = ignorée). */
  columnField: string[] = [];
  defaultType: 'SALE' | 'RENT' = 'SALE';

  readonly typeOptions: DsRadioOption[] = [
    { value: 'SALE', label: 'Vente' },
    { value: 'RENT', label: 'Location' }
  ];

  get step(): 'file' | 'mapping' | 'result' {
    if (this.result) return 'result';
    if (this.preview) return 'mapping';
    return 'file';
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
    this.busy = true;
    this.api.preview(chosen, this.contacts).subscribe({
      next: preview => {
        this.busy = false;
        this.preview = preview;
        this.columnField = preview.columns.map(c => c.suggestedField ?? '');
      },
      error: err => {
        this.busy = false;
        this.file = null;
        this.toast.error(errorDetail(err, 'Fichier illisible.'));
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
    return (this.preview?.fields ?? []).filter(f => f.required && !chosen.has(f.key)).map(f => f.label);
  }

  hasTypeColumn(): boolean {
    return this.columnField.includes('TYPE');
  }

  canImport(): boolean {
    return !!this.file && !this.busy && this.missingRequired().length === 0
      && this.duplicatedFields().length === 0;
  }

  startImport(): void {
    if (!this.file || !this.canImport()) return;
    this.busy = true;
    const sent = this.contacts
      ? this.api.importContacts(this.file, this.mapping())
      : this.api.importListings(this.file, this.mapping(), this.defaultType);
    sent.subscribe({
      next: result => {
        this.busy = false;
        this.result = result;
      },
      error: err => {
        this.busy = false;
        this.toast.error(errorDetail(err, "L'import n'a pas abouti. Rien n'a été enregistré."));
      }
    });
  }

  back(): void {
    this.preview = null;
    this.file = null;
    this.columnField = [];
  }

  messages(): ListingImportRowMessage[] {
    return [...(this.result?.errors ?? []), ...(this.result?.warnings ?? [])]
      .sort((a, b) => a.row - b.row);
  }

  isError(message: ListingImportRowMessage): boolean {
    return (this.result?.errors ?? []).includes(message);
  }

  close(): void {
    this.dialogRef.close(this.result);
  }

  private labelOf(key: string): string {
    return this.preview?.fields.find(f => f.key === key)?.label ?? key;
  }
}
