import { Component, OnInit, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { Subscription } from 'rxjs';
import { LeadApiService, LeadExportRequest } from '../services/lead-api.service';
import { DossierApiService } from '../services/dossier-api.service';
import { LISTED_DOSSIER_TYPES } from '../utils/dossier-types';
import { commonStateLabel, stageLabel } from '../utils/dossier-stages';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { 
  DsButtonComponent, 
  DsIconComponent, 
  DsSelectComponent, 
  DsSelectOption,
  DsInputComponent,
  DsCheckboxComponent,
  DsProgressBarComponent,
  DsCardComponent,
  DsToastService,
  DsDialogHeaderComponent,
  DsDialogContentComponent,
  DsDialogActionsComponent
} from '../design-system';

/**
 * Ce que la liste des dossiers montre à l'ouverture de la fenêtre (SF-03 EX-CRM-083) : l'export
 * part du même type et de la même étape, que l'on peut encore changer avant de télécharger.
 */
export interface LeadExportDialogData {
  caseType?: string;
  /** Étape du type choisi (code d'étape). */
  statusCode?: string;
  /** État commun à tous les types, quand aucun type n'est choisi. */
  status?: string;
}

export interface ColumnOption {
  value: string;
  label: string;
  selected: boolean;
}

@Component({
    selector: 'app-lead-export-dialog',
    standalone: true,
    templateUrl: './lead-export-dialog.component.html',
    styleUrls: ['./lead-export-dialog.component.css'],
    imports: [
      CommonModule,
      FormsModule,
      DsButtonComponent,
      DsIconComponent,
      DsSelectComponent,
      DsInputComponent,
      DsCheckboxComponent,
      DsProgressBarComponent,
      DsCardComponent,
      DsDialogHeaderComponent,
      DsDialogContentComponent,
      DsDialogActionsComponent
    ]
})
export class LeadExportDialogComponent implements OnInit {
  private leadApiService = inject(LeadApiService);
  private dossierApi = inject(DossierApiService);
  private data = inject<LeadExportDialogData | null>(DIALOG_DATA, { optional: true });
  private toastService = inject(DsToastService);

  columns: ColumnOption[] = [
    { value: 'id', label: 'ID', selected: true },
    { value: 'name', label: 'Nom du prospect', selected: true },
    { value: 'phone', label: 'Téléphone', selected: true },
    { value: 'email', label: 'Email', selected: true },
    { value: 'source', label: 'Source', selected: true },
    { value: 'lead_source', label: 'Source détaillée', selected: false },
    { value: 'status', label: 'Statut', selected: true },
    { value: 'score', label: 'Score', selected: false },
    { value: 'notes', label: 'Notes', selected: false },
    { value: 'annonce_id', label: 'ID Annonce', selected: false },
    { value: 'case_type', label: 'Type de dossier', selected: false },
    { value: 'status_code', label: 'Code statut', selected: false },
    { value: 'loss_reason', label: 'Raison perte', selected: false },
    { value: 'won_reason', label: 'Raison gain', selected: false },
    { value: 'created_at', label: 'Date de création', selected: true },
    { value: 'updated_at', label: 'Date de modification', selected: false },
    { value: 'created_by', label: 'Créé par', selected: false },
    { value: 'updated_by', label: 'Modifié par', selected: false }
  ];

  typeFilter = '';
  /** Étape du type choisi, ou état commun sans type : la valeur d'une option de `stageOptions`. */
  stageFilter = '';
  startDate = '';
  endDate = '';
  sourceFilter = '';

  isExporting = false;

  readonly typeOptions: DsSelectOption[] = [
    { value: '', label: 'Tous les types' },
    ...LISTED_DOSSIER_TYPES.map(t => ({ value: t.code, label: t.label })),
  ];

  /**
   * Étapes proposées : celles du type choisi, sinon les états communs à tous les types. Elles sont
   * lues sur le serveur, comme les puces de la liste : la fenêtre n'en tient aucune liste.
   */
  stageOptions: DsSelectOption[] = [{ value: '', label: 'Toutes les étapes' }];
  /** Les options sont les étapes d'un type (filtre `statusCode`), et non des états communs (`status`). */
  private stagesOfType = false;
  private stagesLoad?: Subscription;

  readonly sourceOptions: DsSelectOption[] = [
    { value: '', label: 'Toutes les sources' },
    { value: 'WEB', label: 'Web' },
    { value: 'MOBILE', label: 'Mobile' },
    { value: 'PHONE', label: 'Téléphone' },
    { value: 'EMAIL', label: 'Email' },
    { value: 'REFERRAL', label: 'Référence' },
    { value: 'WALK_IN', label: 'En personne' },
    { value: 'SOCIAL_MEDIA', label: 'Réseaux sociaux' }
  ];

  constructor(
    public dialogRef: DialogRef<any>
  ) {}

  ngOnInit(): void {
    this.typeFilter = this.data?.caseType ?? '';
    this.loadStages(this.typeFilter ? this.data?.statusCode ?? '' : this.data?.status ?? '');
  }

  /** Changer de type remplace les étapes proposées : celle qui était choisie n'a plus de sens. */
  onTypeChange(type: string): void {
    this.typeFilter = type ?? '';
    this.loadStages('');
  }

  private loadStages(selected: string): void {
    const type = this.typeFilter;
    this.stagesLoad?.unsubscribe();
    this.stagesOfType = !!type;
    this.stageFilter = selected;
    // En attendant le serveur, l'étape venue de la liste reste choisie et visible.
    this.stageOptions = this.withAll(selected ? [{ value: selected, label: stageLabel(selected) }] : []);
    this.stagesLoad = this.dossierApi.facets({ caseType: type || undefined }).subscribe({
      next: facets => {
        const ofType = !!type && facets.stages.length > 0;
        const options: DsSelectOption[] = ofType
          ? facets.stages.map(s => ({ value: s.statusCode, label: s.label }))
          : facets.statuses.map(s => ({ value: s.status, label: commonStateLabel(s) }));
        if (ofType !== this.stagesOfType) {
          // Le type n'a pas d'étapes propres : un code d'étape ne vaut pas pour un état commun.
          this.stagesOfType = ofType;
          this.stageFilter = '';
        } else if (this.stageFilter && !options.some(o => o.value === this.stageFilter)) {
          // Étape choisie que le serveur ne liste pas (hors du parcours) : elle garde son option.
          options.push({ value: this.stageFilter, label: stageLabel(this.stageFilter) });
        }
        this.stageOptions = this.withAll(options);
      },
      // Sans réponse : l'export reste possible, sur le type choisi et l'étape venue de la liste.
      error: () => undefined,
    });
  }

  private withAll(options: DsSelectOption[]): DsSelectOption[] {
    return [{ value: '', label: 'Toutes les étapes' }, ...options];
  }

  selectAllColumns(): void {
    this.columns.forEach(col => col.selected = true);
  }

  deselectAllColumns(): void {
    this.columns.forEach(col => col.selected = false);
  }

  getSelectedColumnsCount(): number {
    return this.columns.filter(col => col.selected).length;
  }

  canExport(): boolean {
    return this.getSelectedColumnsCount() > 0 && !this.isExporting;
  }

  exportLeads(): void {
    if (!this.canExport()) {
      this.toastService.warning('Veuillez sélectionner au moins une colonne');
      return;
    }

    this.isExporting = true;

    const selectedColumns = this.columns
      .filter(col => col.selected)
      .map(col => col.value);

    const request: LeadExportRequest = {
      columns: selectedColumns
    };

    if (this.typeFilter) {
      request.caseType = this.typeFilter;
    }
    if (this.stageFilter) {
      if (this.stagesOfType) request.statusCode = this.stageFilter;
      else request.status = this.stageFilter;
    }
    if (this.startDate) {
      request.startDate = this.startDate + 'T00:00:00';
    }
    if (this.endDate) {
      request.endDate = this.endDate + 'T23:59:59';
    }
    if (this.sourceFilter) {
      request.source = this.sourceFilter;
    }

    this.leadApiService.exportLeads(request)
      .subscribe({
        next: (blob) => {
          this.downloadFile(blob);
          this.toastService.success('Export réussi');
          this.isExporting = false;
          this.dialogRef.close(true);
        },
        error: (err) => {
          this.isExporting = false;
          const message = err.error?.message || 'Échec de l\'export';
          this.toastService.error(message);
        }
      });
  }

  private downloadFile(blob: Blob): void {
    const url = window.URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    
    const timestamp = new Date().toISOString().replace(/[:.]/g, '-').substring(0, 19);
    link.download = `leads_export_${timestamp}.csv`;
    
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    
    window.URL.revokeObjectURL(url);
  }

  close(): void {
    if (!this.isExporting) {
      this.dialogRef.close(false);
    }
  }
}
