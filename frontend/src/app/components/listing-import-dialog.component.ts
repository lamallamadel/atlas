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
  ConsentChannel,
  DuplicateMode,
  errorsCsv,
  ImportKind,
  ImportLine,
  ImportOptions,
  ImportOutcome,
  ImportReport,
  ListingImportApiService,
  ListingImportPreview,
  outcomeLabel,
  reportCsv,
  templateCsv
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
  },
  dossiers: {
    title: 'Importer des dossiers',
    intro: 'Reprenez vos dossiers depuis Excel (.xlsx) ou un fichier CSV : chaque ligne devient un dossier du type choisi.',
    item: 'dossier',
    run: 'Importer les dossiers'
  },
  companies: {
    title: 'Importer des sociétés',
    intro: 'Reprenez les sociétés de vos clients depuis Excel (.xlsx) ou un fichier CSV.',
    item: 'société',
    run: 'Importer les sociétés'
  }
};

/** Types qu'un import de dossiers peut créer (SF-03, EX-CRM-040). */
const CASE_TYPES: DsSelectOption[] = [
  { value: 'CRM_LEAD_BUY', label: 'Acquéreur' },
  { value: 'CRM_LEAD_RENT', label: 'Locataire' },
  { value: 'CRM_MANDATE_SALE', label: 'Mandat de vente' },
  { value: 'CRM_MANDATE_RENT', label: 'Mandat de location' }
];

const CHANNELS: { value: ConsentChannel; label: string }[] = [
  { value: 'WHATSAPP', label: 'WhatsApp' },
  { value: 'EMAIL', label: 'E-mail' },
  { value: 'SMS', label: 'SMS' },
  { value: 'PHONE', label: 'Téléphone' }
];

/** Champs de société d'un import de personnes, montrés seulement si l'on importe les sociétés. */
const COMPANY_FIELDS = ['COMPANY', 'COMPANY_ICE'];

/**
 * Import Excel ou CSV d'annonces et propriétaires, de contacts, de leads, de dossiers ou de
 * sociétés (SF-31, SF-03), en quatre temps : fichier, feuille et correspondance des colonnes,
 * simulation qui n'écrit rien, bilan. La simulation et le bilan donnent les mêmes quatre compteurs
 * et la raison de chaque ligne, et se téléchargent en CSV. Un doublon est complété par défaut, et
 * l'agent peut décider pour chaque ligne ; seul l'administrateur peut remplacer. Import guidé
 * (SF-03) : fichier modèle, contacts avec ou sans société et avec ou sans dossier, lignes refusées
 * corrigées dans la simulation ou renvoyées dans un fichier d'erreurs, accord « à recueillir » ou
 * déclaré pour tout le fichier. Aucun message n'est envoyé.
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
  /** Ce qu'ouvre le bouton : annonces par défaut, contacts, leads, dossiers ou sociétés. */
  readonly opened: ImportKind = this.data?.kind ?? (this.data?.contacts ? 'contacts' : 'listings');
  /** Contacts : « un dossier par ligne » passe à l'import de leads (EX-CRM-039). */
  withDossier = false;
  /** Contacts, leads et dossiers : colonnes Société et ICE proposées (EX-CRM-039). */
  withCompany = false;
  caseType = 'CRM_LEAD_BUY';
  readonly caseTypes = CASE_TYPES;
  readonly channels = CHANNELS;

  get kind(): ImportKind {
    return this.opened === 'contacts' && this.withDossier ? 'leads' : this.opened;
  }
  get texts() {
    return TEXTS[this.kind];
  }
  get contacts(): boolean {
    return this.kind === 'contacts';
  }
  get leads(): boolean {
    return this.kind === 'leads' || this.kind === 'dossiers';
  }
  /** Imports de l'import guidé (SF-03) : tout sauf les annonces. */
  get guided(): boolean {
    return this.kind !== 'listings';
  }
  /** Un accord peut se déclarer pour les personnes, pas pour les sociétés. */
  get people(): boolean {
    return this.guided && this.kind !== 'companies';
  }

  /** Accord : « à recueillir » par défaut, ou déclaré pour tout le fichier (EX-CRM-042). */
  consentMode: 'COLLECT' | 'DECLARED' = 'COLLECT';
  consentOrigin = '';
  consentChannels = new Set<ConsentChannel>();
  consentType: 'TRANSACTIONNEL' | 'MARKETING' = 'TRANSACTIONNEL';
  readonly consentOptions: DsRadioOption[] = [
    { value: 'COLLECT', label: 'À recueillir', description: 'Aucun accord n’est noté : vous le demanderez à chaque personne.' },
    { value: 'DECLARED', label: 'Je déclare l’accord pour tout le fichier', description: 'Les personnes ont déjà donné leur accord ailleurs ; dites où. Une personne déjà connue garde ses choix.' }
  ];
  readonly consentTypeOptions: DsSelectOption[] = [
    { value: 'TRANSACTIONNEL', label: 'Être contacté au sujet de sa demande' },
    { value: 'MARKETING', label: 'Recevoir des propositions de biens' }
  ];

  /** Choix de l'agent pour une ligne en doublon (EX-CRM-041). */
  rowModes: Record<number, DuplicateMode> = {};
  /** Cellules corrigées dans la simulation : ligne → colonne → valeur (EX-CRM-044). */
  corrections: Record<number, Record<number, string>> = {};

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
    const fields = (this.preview?.fields ?? []).filter(f => this.withCompany || !COMPANY_FIELDS.includes(f.key));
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
        // Une colonne Société reconnue coche « avec leur société » ; décochée, elle est ignorée.
        if (this.columnField.some(f => COMPANY_FIELDS.includes(f))) this.withCompany = true;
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
    if (this.kind === 'companies') {
      return chosen.has('NAME') ? [] : ['Nom de la société'];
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

  /** Ce qui manque à la déclaration d'accord, ou '' si elle est complète. */
  consentProblem(): string {
    if (!this.people || this.consentMode !== 'DECLARED') return '';
    if (!this.consentOrigin.trim()) return 'Dites d’où vient l’accord des personnes du fichier.';
    if (!this.consentChannels.size) return 'Choisissez au moins un canal pour l’accord.';
    return '';
  }

  toggleChannel(channel: ConsentChannel, checked: boolean): void {
    if (checked) this.consentChannels.add(channel);
    else this.consentChannels.delete(channel);
  }

  canSimulate(): boolean {
    return !!this.file && !this.busy && this.missingRequired().length === 0
      && this.duplicatedFields().length === 0 && !this.consentProblem();
  }

  private options(): ImportOptions {
    const mapping = this.mapping();
    if (!this.withCompany) COMPANY_FIELDS.forEach(f => delete mapping[f]);
    return {
      sheet: this.sheet,
      mapping,
      duplicates: this.duplicates,
      defaultType: this.kind === 'listings' ? this.defaultType : null,
      rowModes: this.rowModes,
      corrections: this.corrections,
      consent: this.people && this.consentMode === 'DECLARED'
        ? { origin: this.consentOrigin.trim(), channels: [...this.consentChannels], type: this.consentType }
        : null,
      caseType: this.kind === 'dossiers' ? this.caseType : null
    };
  }

  /** Choix possibles pour une ligne en doublon ; « Remplacer » pour l'administrateur seul. */
  rowModeOptions(): DsSelectOption[] {
    return [
      { value: 'COMPLETE', label: 'Compléter la fiche' },
      { value: 'IGNORE', label: 'Ignorer la ligne' },
      ...(this.canReplace ? [{ value: 'REPLACE', label: 'Remplacer les valeurs' }] : []),
      { value: 'CREATE', label: this.kind === 'companies' ? 'Autre société : créer une fiche' : 'Autre personne : créer une fiche' }
    ];
  }

  /** Choix en cours pour la ligne : le sien, sinon celui que la simulation a appliqué. */
  rowMode(l: ImportLine): DuplicateMode {
    if (this.rowModes[l.row]) return this.rowModes[l.row];
    return l.outcome === 'CREATED' ? 'CREATE' : this.duplicates;
  }

  /** L'agent décide pour cette ligne : la simulation est refaite avec son choix. */
  chooseRowMode(row: number, mode: DuplicateMode): void {
    this.rowModes = { ...this.rowModes, [row]: mode };
    this.simulate();
  }

  /** Lignes en doublon, à décider une par une (EX-CRM-041). */
  duplicateLines(report: ImportReport): ImportLine[] {
    return this.guided ? report.lines.filter(l => !!l.match && l.outcome !== 'REFUSED') : [];
  }

  /** Lignes refusées et colonnes associées, à corriger sur place (EX-CRM-044). */
  refusedLines(report: ImportReport): ImportLine[] {
    return this.guided ? report.lines.filter(l => l.outcome === 'REFUSED' && !!l.cells) : [];
  }

  /** Colonnes associées à un champ, dans l'ordre du fichier. */
  mappedColumns(): { index: number; header: string; label: string }[] {
    const mapping = this.options().mapping;
    return (this.preview?.columns ?? [])
      .filter(c => Object.values(mapping).includes(c.index))
      .map(c => ({ index: c.index, header: c.header, label: this.labelOf(this.columnField[c.index]) }));
  }

  cellValue(l: ImportLine, column: number): string {
    return this.corrections[l.row]?.[column] ?? l.cells?.[column] ?? '';
  }

  correct(row: number, column: number, value: string): void {
    this.corrections = { ...this.corrections, [row]: { ...(this.corrections[row] ?? {}), [column]: value } };
  }

  hasCorrections(): boolean {
    return Object.keys(this.corrections).length > 0;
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
    this.rowModes = {};
  }

  back(): void {
    this.preview = null;
    this.simulation = null;
    this.file = null;
    this.sheet = null;
    this.columnField = [];
    this.rowModes = {};
    this.corrections = {};
  }

  /** Fichier modèle à remplir (EX-CRM-043). */
  downloadTemplate(): void {
    const csv = templateCsv(this.kind);
    if (csv) this.save(csv, `modele-import-${this.kind}.csv`);
  }

  /** Lignes restées refusées, avec leurs colonnes et la raison (EX-CRM-044). */
  downloadErrors(report: ImportReport): void {
    const csv = errorsCsv((this.preview?.columns ?? []).map(c => c.header), report);
    if (csv) this.save(csv, `${(report.filename || 'import').replace(/\.[^.]+$/, '')}-erreurs.csv`);
  }

  /** Annulation de l'import qui vient d'être fait (EX-CRM-045). */
  cancelImport(): void {
    const id = this.result?.importJobId;
    if (!id || this.busy) return;
    this.busy = true;
    this.api.cancel(id).subscribe({
      next: c => {
        this.busy = false;
        this.cancelled = true;
        const parts = [
          c.contacts ? `${c.contacts} contact(s) archivé(s)` : '',
          c.dossiers ? `${c.dossiers} dossier(s) archivé(s)` : '',
          c.companies ? `${c.companies} société(s) effacée(s)` : ''
        ].filter(Boolean);
        this.toast.success(`Import annulé${parts.length ? ' : ' + parts.join(', ') : ''}.`);
        this.cancelNotes = c.kept;
      },
      error: err => {
        this.busy = false;
        this.toast.error(errorDetail(err, "L'import n'a pas pu être annulé."));
      }
    });
  }

  cancelled = false;
  cancelNotes: string[] = [];

  /** Lignes à montrer : celles qui ne sont pas simplement créées, et toutes au besoin. */
  linesToShow(report: ImportReport): ImportReport['lines'] {
    return report.lines.filter(l => l.outcome !== 'CREATED' || !!l.reason && !/^Nouve(au|lle)/.test(l.reason));
  }

  outcomeClass(outcome: ImportOutcome): string {
    return outcome === 'REFUSED' ? 'lid-error' : outcome === 'IGNORED' ? 'lid-faint' : '';
  }

  /** Bilan ou simulation en CSV, avec la raison de chaque ligne (EX-QDD-005). */
  download(report: ImportReport): void {
    const base = (report.filename || 'import').replace(/\.[^.]+$/, '');
    this.save(reportCsv(report), `${base}-${report.simulation ? 'simulation' : 'bilan'}.csv`);
  }

  private save(csv: string, name: string): void {
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = name;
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
