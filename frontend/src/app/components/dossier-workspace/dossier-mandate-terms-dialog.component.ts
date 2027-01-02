import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import {
  DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent, DsSelectComponent, DsSelectOption,
} from '../../design-system';
import { DossierMandateTermsApiService, DossierMandateTermsRequest, DossierMandateTermsView } from '../../services/dossier-mandate-terms-api.service';
import { TERMS_WORDING } from '../../utils/dossier-mandate-terms-view';
import { serverText } from '../../utils/server-text';

export interface DossierMandateTermsDialogData {
  dossierId: number;
  /** Ce que la carte affiche : les valeurs à reprendre. */
  terms: DossierMandateTermsView;
}

type Field = 'estimateLow' | 'estimateHigh' | 'monthlyCharges' | 'depositMonths' | 'minLeaseMonths' | 'commissionValue' | 'commissionPayer';

/** Un champ de nombre laissé vide vaut « non renseigné » ; le navigateur rend un nombre ou rien. */
function number(value: number | string | null | undefined): number | null {
  if (value === null || value === undefined || value === '') return null;
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

/**
 * Saisie de l'estimation de l'agence (mandat de vente) ou des conditions de location (mandat de
 * location), SF-03 EX-CRM-070 et 073. Les conditions s'écrivent sur l'annonce du bien.
 *
 * Mandat de vente conclu sur papier ou verbalement : ses honoraires se saisissent ici aussi
 * (EX-CRM-086), pour que la carte calcule le net vendeur. Ceux d'un mandat signé sur Atlas se
 * lisent sur le mandat : les champs ne sont alors pas proposés.
 */
@Component({
  selector: 'app-dossier-mandate-terms-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsDialogHeaderComponent, DsDialogContentComponent, DsDialogActionsComponent, DsInputComponent, DsSelectComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">{{ title }}</ds-dialog-header>
    <ds-dialog-content>
      <!-- Entrée dans un champ enregistre, comme le bouton. -->
      <form class="dt-form" (ngSubmit)="save()" (keydown.enter)="$event.preventDefault(); save()">
        @if (sale) {
          <ds-input label="Estimation basse (MAD)" type="number" name="estimateLow" [(ngModel)]="estimateLow" [error]="errors().estimateLow ?? null"></ds-input>
          <ds-input label="Estimation haute (MAD)" type="number" name="estimateHigh" [(ngModel)]="estimateHigh" [error]="errors().estimateHigh ?? null"></ds-input>
          <p class="dt-muted">L’estimation saisie ici reste dans le dossier : le propriétaire ne la voit pas. Videz les deux champs pour la retirer.</p>
          @if (feesEditable) {
            <fieldset class="dt-group">
              <legend>Honoraires du mandat</legend>
              <ds-select label="Honoraires" name="commissionKind" [options]="kinds" [(ngModel)]="commissionKind"></ds-select>
              @if (commissionKind) {
                <ds-input [label]="commissionKind === 'PERCENT' ? 'Taux (% du prix)' : 'Montant (MAD)'" type="number" name="commissionValue"
                  [(ngModel)]="commissionValue" [error]="errors().commissionValue ?? null"></ds-input>
                <ds-select label="À la charge de" name="commissionPayer" [options]="payers" [(ngModel)]="commissionPayer" [error]="errors().commissionPayer ?? null"></ds-select>
              }
              <p class="dt-muted">Pour un mandat signé sur papier ou conclu verbalement : reprenez les honoraires convenus avec le propriétaire. Ils servent au calcul du net vendeur et restent dans le dossier.</p>
            </fieldset>
          }
        } @else {
          <ds-input label="Charges mensuelles (MAD)" type="number" name="monthlyCharges" [(ngModel)]="monthlyCharges" [error]="errors().monthlyCharges ?? null"></ds-input>
          <ds-select label="Charges comprises" name="chargesIncluded" [options]="tri" [(ngModel)]="chargesIncluded"></ds-select>
          <ds-input label="Dépôt de garantie (mois)" type="number" name="depositMonths" [(ngModel)]="depositMonths" [error]="errors().depositMonths ?? null"></ds-input>
          <ds-input label="Durée minimale (mois)" type="number" name="minLeaseMonths" [(ngModel)]="minLeaseMonths" [error]="errors().minLeaseMonths ?? null"></ds-input>
          <ds-input label="Disponible à partir du" type="date" name="availableFrom" [(ngModel)]="availableFrom"></ds-input>
          <p class="dt-muted">Ces conditions sont celles de l’annonce du bien : elles s’affichent aussi sur le portail.</p>
        }
        @if (error()) { <p class="dt-error" role="alert">{{ error() }}</p> }
      </form>
    </ds-dialog-content>
    <ds-dialog-actions align="end">
      <ds-button variant="ghost" size="md" [disabled]="saving()" (dsClick)="ref.close()">Annuler</ds-button>
      <ds-button variant="marine" size="md" [loading]="saving()" (dsClick)="save()">Enregistrer</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .dt-form { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; }
    .dt-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); }
    .dt-error { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-error); }
    .dt-group { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; margin: 0; padding: var(--ds-space-4) 0 0; border: 0; border-top: 1px solid var(--ds-divider); }
    .dt-group legend { padding: 0; font-size: 14px; font-weight: 700; color: var(--ds-marine); }
  `],
})
export class DossierMandateTermsDialogComponent {
  readonly data = inject<DossierMandateTermsDialogData>(DIALOG_DATA);
  readonly ref = inject<DialogRef<DossierMandateTermsView>>(DialogRef);
  private readonly api = inject(DossierMandateTermsApiService);

  readonly sale = this.data.terms.kind === 'SALE';
  /** Vente sans mandat signé sur Atlas : les honoraires se saisissent dans le dossier. */
  readonly feesEditable = this.sale && !!this.data.terms.fees?.editable;
  readonly title = !this.sale ? TERMS_WORDING.RENT.title : this.feesEditable ? 'Estimation et honoraires' : 'Estimation de l’agence';
  readonly kinds: DsSelectOption[] = [
    { value: '', label: 'Non renseignés' },
    { value: 'PERCENT', label: 'Pourcentage du prix' },
    { value: 'FLAT', label: 'Montant fixe' },
  ];
  readonly payers: DsSelectOption[] = [
    { value: '', label: 'À préciser' },
    { value: 'SELLER', label: 'Propriétaire' },
    { value: 'BUYER', label: 'Acquéreur' },
    { value: 'SHARED', label: 'Partagés entre les deux' },
  ];
  readonly tri: DsSelectOption[] = [
    { value: '', label: 'Non précisé' },
    { value: 'yes', label: 'Oui' },
    { value: 'no', label: 'Non' },
  ];

  /** L'estimation de la proposition acceptée est reprise : la corriger l'inscrit dans le dossier. */
  estimateLow: number | string | null = this.data.terms.pricing?.estimateLow ?? null;
  estimateHigh: number | string | null = this.data.terms.pricing?.estimateHigh ?? null;
  monthlyCharges: number | string | null = this.data.terms.conditions?.monthlyCharges ?? null;
  chargesIncluded: string = this.data.terms.conditions?.chargesIncluded == null ? '' : this.data.terms.conditions.chargesIncluded ? 'yes' : 'no';
  depositMonths: number | string | null = this.data.terms.conditions?.depositMonths ?? null;
  minLeaseMonths: number | string | null = this.data.terms.conditions?.minLeaseMonths ?? null;
  availableFrom: string = this.data.terms.conditions?.availableFrom ?? '';
  commissionKind: string = this.data.terms.fees?.commissionKind ?? '';
  commissionValue: number | string | null = this.data.terms.fees?.commissionValue ?? null;
  commissionPayer: string = this.data.terms.fees?.commissionPayer ?? '';

  readonly saving = signal(false);
  readonly error = signal('');
  readonly errors = signal<Partial<Record<Field, string>>>({});

  save(): void {
    if (this.saving()) return;
    const request = this.request();
    const errors = this.sale ? { ...this.estimateErrors(request), ...this.feeErrors(request) } : this.conditionErrors(request);
    this.errors.set(errors);
    if (Object.keys(errors).length) return;
    this.saving.set(true);
    this.error.set('');
    this.api.save(this.data.dossierId, request).subscribe({
      next: saved => { this.saving.set(false); this.ref.close(saved); },
      error: (err: HttpErrorResponse) => {
        this.saving.set(false);
        this.error.set(serverText(err.error?.detail, `${this.title} : l’enregistrement a échoué.`));
      },
    });
  }

  private request(): DossierMandateTermsRequest {
    if (this.sale) {
      const estimate = { estimateLow: number(this.estimateLow), estimateHigh: number(this.estimateHigh) };
      // Honoraires d'un mandat signé sur Atlas : ils ne partent pas, le serveur les refuserait.
      if (!this.feesEditable) return estimate;
      // « Non renseignés » retire les trois champs ensemble.
      if (!this.commissionKind) return { ...estimate, commissionKind: null, commissionValue: null, commissionPayer: null };
      return {
        ...estimate,
        commissionKind: this.commissionKind as 'PERCENT' | 'FLAT',
        commissionValue: number(this.commissionValue),
        commissionPayer: (this.commissionPayer || null) as 'SELLER' | 'BUYER' | 'SHARED' | null,
      };
    }
    return {
      monthlyCharges: number(this.monthlyCharges),
      chargesIncluded: this.chargesIncluded === '' ? null : this.chargesIncluded === 'yes',
      depositMonths: number(this.depositMonths),
      minLeaseMonths: number(this.minLeaseMonths),
      availableFrom: this.availableFrom || null,
    };
  }

  private estimateErrors(r: DossierMandateTermsRequest): Partial<Record<Field, string>> {
    const errors: Partial<Record<Field, string>> = {};
    const low = r.estimateLow ?? null;
    const high = r.estimateHigh ?? null;
    if (low === null && high === null) return errors;
    if (low === null) errors.estimateLow = 'Indiquez aussi l’estimation basse.';
    else if (low <= 0) errors.estimateLow = 'L’estimation basse doit être un montant positif.';
    if (high === null) errors.estimateHigh = 'Indiquez aussi l’estimation haute.';
    else if (high <= 0) errors.estimateHigh = 'L’estimation haute doit être un montant positif.';
    else if (low !== null && low > high) errors.estimateHigh = 'L’estimation haute ne peut pas être sous l’estimation basse.';
    return errors;
  }

  /** Les mêmes bornes que le serveur : un montant positif, un taux de 10 % au plus, qui les paie. */
  private feeErrors(r: DossierMandateTermsRequest): Partial<Record<Field, string>> {
    const errors: Partial<Record<Field, string>> = {};
    if (!this.feesEditable || !r.commissionKind) return errors;
    const value = r.commissionValue ?? null;
    if (value === null) errors.commissionValue = r.commissionKind === 'PERCENT' ? 'Indiquez le taux des honoraires.' : 'Indiquez le montant des honoraires.';
    else if (value <= 0) errors.commissionValue = 'Les honoraires doivent être positifs.';
    else if (r.commissionKind === 'PERCENT' && value > 10) errors.commissionValue = 'Le taux ne peut pas dépasser 10 %.';
    if (!r.commissionPayer) errors.commissionPayer = 'Indiquez qui paie les honoraires.';
    return errors;
  }

  private conditionErrors(r: DossierMandateTermsRequest): Partial<Record<Field, string>> {
    const errors: Partial<Record<Field, string>> = {};
    if ((r.monthlyCharges ?? 0) < 0) errors.monthlyCharges = 'Les charges ne peuvent pas être négatives.';
    const deposit = r.depositMonths ?? null;
    if (deposit !== null && (!Number.isInteger(deposit) || deposit < 0 || deposit > 12)) errors.depositMonths = 'Le dépôt de garantie se compte en mois entiers, de 0 à 12.';
    const lease = r.minLeaseMonths ?? null;
    if (lease !== null && (!Number.isInteger(lease) || lease < 1 || lease > 120)) errors.minLeaseMonths = 'La durée minimale se compte en mois entiers, de 1 à 120.';
    return errors;
  }
}
