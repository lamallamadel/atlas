import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import {
  DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent, DsSelectComponent, DsSelectOption,
} from '../../design-system';
import {
  BankAgreement, DossierFinance, DossierFinanceApiService, DossierFinanceKind, DossierFinanceRequest, EmploymentStatus,
} from '../../services/dossier-finance-api.service';
import { BANK_AGREEMENT_LABELS, EMPLOYMENT_STATUS_LABELS, FINANCE_WORDING } from '../../utils/dossier-finance-view';
import { serverText } from '../../utils/server-text';

export interface DossierFinanceDialogData {
  dossierId: number;
  kind: DossierFinanceKind;
  /** Valeurs déjà lues ; absentes pour une première saisie. */
  finance: DossierFinance | null;
}

const NONE = '';

/** Un champ de montant laissé vide vaut « non renseigné » ; le navigateur rend un nombre ou rien. */
function amount(value: number | string | null | undefined): number | null {
  if (value === null || value === undefined || value === '') return null;
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

/**
 * Saisie du financement d'un acquéreur ou de la solvabilité d'un locataire (SF-03 EX-CRM-064).
 * Tout laisser vide efface les données.
 */
@Component({
  selector: 'app-dossier-finance-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsDialogHeaderComponent, DsDialogContentComponent, DsDialogActionsComponent, DsInputComponent, DsSelectComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">{{ wording.title }}</ds-dialog-header>
    <ds-dialog-content>
      <!-- Entrée dans un champ enregistre, comme le bouton. -->
      <form class="df-form" (ngSubmit)="save()" (keydown.enter)="$event.preventDefault(); save()">
        @if (data.kind === 'FINANCING') {
          <ds-input label="Apport (MAD)" type="number" name="downPayment" [(ngModel)]="downPayment" [error]="errors().downPayment ?? null"></ds-input>
          <ds-input label="Crédit envisagé (MAD)" type="number" name="loanAmount" [(ngModel)]="loanAmount" [error]="errors().loanAmount ?? null"></ds-input>
          <ds-select label="Accord de principe" name="bankAgreement" [options]="agreements" [(ngModel)]="bankAgreement"></ds-select>
        } @else {
          <ds-select label="Situation professionnelle" name="employmentStatus" [options]="statuses" [(ngModel)]="employmentStatus"></ds-select>
          <ds-input label="Profession" name="occupation" [(ngModel)]="occupation" [error]="errors().occupation ?? null"></ds-input>
          <ds-input label="Revenu mensuel net (MAD)" type="number" name="monthlyNetIncome" [(ngModel)]="monthlyNetIncome" [error]="errors().monthlyNetIncome ?? null"></ds-input>
        }
        <p class="df-muted">Ces données restent réservées à l’agent du dossier et aux managers. Chaque consultation est notée dans le journal de l’agence.</p>
        @if (error()) { <p class="df-error" role="alert">{{ error() }}</p> }
      </form>
    </ds-dialog-content>
    <ds-dialog-actions align="end">
      <ds-button variant="ghost" size="md" [disabled]="saving()" (dsClick)="ref.close()">Annuler</ds-button>
      <ds-button variant="marine" size="md" [loading]="saving()" (dsClick)="save()">Enregistrer</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .df-form { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; }
    .df-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); }
    .df-error { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-error); }
  `],
})
export class DossierFinanceDialogComponent {
  readonly data = inject<DossierFinanceDialogData>(DIALOG_DATA);
  readonly ref = inject<DialogRef<DossierFinance>>(DialogRef);
  private readonly api = inject(DossierFinanceApiService);

  readonly wording = FINANCE_WORDING[this.data.kind];
  readonly agreements: DsSelectOption[] = [
    { value: NONE, label: 'Non renseigné' },
    ...Object.entries(BANK_AGREEMENT_LABELS).map(([value, label]) => ({ value, label })),
  ];
  readonly statuses: DsSelectOption[] = [
    { value: NONE, label: 'Non renseignée' },
    ...Object.entries(EMPLOYMENT_STATUS_LABELS).map(([value, label]) => ({ value, label })),
  ];

  downPayment: number | string | null = this.data.finance?.financing?.downPayment ?? null;
  loanAmount: number | string | null = this.data.finance?.financing?.loanAmount ?? null;
  bankAgreement: string = this.data.finance?.financing?.bankAgreement ?? NONE;
  employmentStatus: string = this.data.finance?.solvency?.employmentStatus ?? NONE;
  occupation: string = this.data.finance?.solvency?.occupation ?? '';
  monthlyNetIncome: number | string | null = this.data.finance?.solvency?.monthlyNetIncome ?? null;

  readonly saving = signal(false);
  readonly error = signal('');
  readonly errors = signal<Partial<Record<'downPayment' | 'loanAmount' | 'occupation' | 'monthlyNetIncome', string>>>({});

  save(): void {
    if (this.saving()) return;
    const request = this.request();
    const errors = this.validate(request);
    this.errors.set(errors);
    if (Object.keys(errors).length) return;
    this.saving.set(true);
    this.error.set('');
    this.api.save(this.data.dossierId, request).subscribe({
      next: saved => { this.saving.set(false); this.ref.close(saved); },
      error: (err: HttpErrorResponse) => {
        this.saving.set(false);
        this.error.set(serverText(err.error?.detail, `${this.wording.title} : l’enregistrement a échoué.`));
      },
    });
  }

  private request(): DossierFinanceRequest {
    if (this.data.kind === 'FINANCING') {
      return {
        downPayment: amount(this.downPayment),
        loanAmount: amount(this.loanAmount),
        bankAgreement: (this.bankAgreement || null) as BankAgreement | null,
      };
    }
    return {
      employmentStatus: (this.employmentStatus || null) as EmploymentStatus | null,
      occupation: this.occupation.trim() || null,
      monthlyNetIncome: amount(this.monthlyNetIncome),
    };
  }

  private validate(r: DossierFinanceRequest): Partial<Record<'downPayment' | 'loanAmount' | 'occupation' | 'monthlyNetIncome', string>> {
    const errors: Partial<Record<'downPayment' | 'loanAmount' | 'occupation' | 'monthlyNetIncome', string>> = {};
    if ((r.downPayment ?? 0) < 0) errors.downPayment = 'L’apport ne peut pas être négatif.';
    if ((r.loanAmount ?? 0) < 0) errors.loanAmount = 'Le crédit envisagé ne peut pas être négatif.';
    if ((r.monthlyNetIncome ?? 0) < 0) errors.monthlyNetIncome = 'Le revenu mensuel net ne peut pas être négatif.';
    if ((r.occupation ?? '').length > 80) errors.occupation = 'La profession tient en 80 caractères.';
    return errors;
  }
}
