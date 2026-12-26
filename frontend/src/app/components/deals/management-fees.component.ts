import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AccountingApiService, FeeRequest } from '../../services/accounting-api.service';
import { CustomerAccount } from '../../services/people-api.service';
import { TVA_RATES, parseAmount } from '../../utils/accounting-view';
import { serverMessage } from '../annonce-publication-panel.component';
import { ManagementContractComponent } from './management-contract.component';
import { FeeRequestCardComponent } from '../fee-request-card/fee-request-card.component';

/** Honoraires de gestion d'un compte : une demande de facture par mois, sans dossier. */
@Component({
  selector: 'app-management-fees',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, FeeRequestCardComponent, ManagementContractComponent, WriteActionDirective],
  template: `
    <app-management-contract [account]="account()"></app-management-contract>
    <h3>Honoraires de gestion</h3>
    @if (account().status !== 'CLOSED') {
      <form class="mf-form" aria-label="Facturer un mois de gestion" (ngSubmit)="prepare()">
        <label class="ds-field"><span class="ds-field__label">Mois</span><input class="ds-field__input" type="month" name="period" placeholder="2027-01" [(ngModel)]="period" /></label>
        <label class="ds-field"><span class="ds-field__label">Montant HT (MAD)</span><input class="ds-field__input" name="amount" inputmode="decimal" [(ngModel)]="amount" /></label>
        <label class="ds-field"><span class="ds-field__label">TVA</span><select class="ds-field__input" name="tva" [(ngModel)]="tva">@for (t of rates; track t) { <option [ngValue]="t">{{ t }} %</option> }</select></label>
        <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="prepare()">Préparer la demande</ds-button>
      </form>
    }
    @if (error()) { <p class="mf-error" role="alert">{{ error() }}</p> }
    @for (r of requests(); track r.id) { <app-fee-request-card [request]="r" (changed)="load()"></app-fee-request-card> }
  `,
  styles: [`
    :host { display: grid; gap: var(--ds-space-3); margin-top: var(--ds-space-3); }
    h3 { margin: 0; font-size: var(--ds-text-lg); }
    .mf-form { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); }
    .mf-error { margin: 0; color: var(--ds-error-text, var(--ds-text)); }
  `],
})
export class ManagementFeesComponent {
  readonly account = input.required<CustomerAccount>();
  private readonly api = inject(AccountingApiService);
  private readonly toasts = inject(DsToastService);
  readonly rates = TVA_RATES;
  readonly requests = signal<FeeRequest[]>([]);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  /** Mois saisi à la main : rattrapage ou compte sans contrat. */
  period = currentMonth();
  amount = '';
  tva = 20;

  constructor() { effect(() => { this.account(); this.load(); }); }

  load(): void {
    this.api.forAccount(this.account().id).subscribe({
      next: (l) => this.requests.set(l),
      error: (e) => this.error.set(serverMessage(e, 'Les honoraires de gestion n’ont pas pu être chargés.')),
    });
  }

  prepare(): void {
    if (this.busy()) return;
    const cents = parseAmount(this.amount);
    if (!/^\d{4}-\d{2}$/.test(this.period)) { this.error.set('Choisissez le mois à facturer (ex. 2027-01).'); return; }
    if (!cents) { this.error.set('Montant illisible (ex. 1 500,00).'); return; }
    this.busy.set(true);
    this.error.set(null);
    this.api.prepareForAccount(this.account().id, { period: this.period, amountHtCents: cents, tvaRate: this.tva }).subscribe({
      next: () => { this.busy.set(false); this.amount = ''; this.toasts.success('Demande préparée : complétez-la puis faites-la valider.'); this.load(); },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'La demande n’a pas pu être préparée.')); },
    });
  }
}

function currentMonth(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}
