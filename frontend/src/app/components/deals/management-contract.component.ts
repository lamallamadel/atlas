import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AccountingApiService, ManagementContract, ManagementContractInput } from '../../services/accounting-api.service';
import { CustomerAccount } from '../../services/people-api.service';
import { TVA_RATES, formatCents, parseAmount } from '../../utils/accounting-view';
import { serverMessage } from '../annonce-publication-panel.component';

interface ContractForm {
  mode: 'PERCENT' | 'FLAT';
  rent: string;
  percent: string;
  flat: string;
  tva: number;
  startsOn: string;
  endsOn: string;
}

/** Contrat de gestion d'un compte : Atlas en prépare la demande de facture chaque mois. */
@Component({
  selector: 'app-management-contract',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsButtonComponent, WriteActionDirective],
  template: `
    <h3>Contrat de gestion</h3>
    @if (current(); as c) {
      <p><strong>{{ fee(c) }}</strong>, soit {{ cents(c.monthlyFeeCents) }} HT par mois (TVA {{ c.tvaRate }} %).
        Du {{ c.startsOn | date: 'd MMMM y' : '' : 'fr-FR' }}@if (c.endsOn) { au {{ c.endsOn | date: 'd MMMM y' : '' : 'fr-FR' }}}.</p>
      @if (account().status === 'CLOSED') { <p class="mc-muted">Compte clos : plus rien n’est préparé.</p> }
      @else if (account().status === 'SUSPENDED') { <p class="mc-muted">Compte suspendu : les mois de suspension ne sont pas facturés.</p> }
      @else if (c.nextPeriod) { <p class="mc-muted">Prochaine demande préparée par Atlas : {{ c.nextPeriod + '-01' | date: 'MMMM y' : '' : 'fr-FR' }}, à valider dans Comptabilité.</p> }
      @else { <p class="mc-muted">Tous les mois du contrat sont préparés.</p> }
    } @else if (contracts()) { <p>Aucun contrat en cours : rien n’est préparé automatiquement.</p> }
    @if (open()) {
      <form class="mc-form" aria-label="Contrat de gestion" (ngSubmit)="save()">
        <label class="ds-field"><span class="ds-field__label">Honoraires</span>
          <select class="ds-field__input" name="mode" [(ngModel)]="form.mode"><option value="PERCENT">Pourcentage du loyer</option><option value="FLAT">Forfait mensuel</option></select></label>
        @if (form.mode === 'PERCENT') {
          <label class="ds-field"><span class="ds-field__label">Loyer mensuel (MAD)</span><input class="ds-field__input" name="rent" inputmode="decimal" [(ngModel)]="form.rent" /></label>
          <label class="ds-field"><span class="ds-field__label">Pourcentage HT</span><input class="ds-field__input" name="percent" inputmode="decimal" [(ngModel)]="form.percent" /></label>
        } @else {
          <label class="ds-field"><span class="ds-field__label">Forfait HT (MAD)</span><input class="ds-field__input" name="flat" inputmode="decimal" [(ngModel)]="form.flat" /></label>
        }
        <label class="ds-field"><span class="ds-field__label">TVA</span><select class="ds-field__input" name="tva" [(ngModel)]="form.tva">@for (t of rates; track t) { <option [ngValue]="t">{{ t }} %</option> }</select></label>
        <label class="ds-field"><span class="ds-field__label">Début</span><input class="ds-field__input" type="date" name="startsOn" [(ngModel)]="form.startsOn" /></label>
        <label class="ds-field"><span class="ds-field__label">Fin (facultatif)</span><input class="ds-field__input" type="date" name="endsOn" [(ngModel)]="form.endsOn" /></label>
        <p class="mc-muted mc-wide">Tout mois commencé est préparé en entier ; le montant reste modifiable avant validation. Les mois déjà passés ne sont pas repris.</p>
        @if (error()) { <p class="mc-error mc-wide" role="alert">{{ error() }}</p> }
        <div class="mc-actions mc-wide">
          <ds-button variant="ghost" size="sm" (dsClick)="open.set(false)">Annuler</ds-button>
          <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="save()">Enregistrer le contrat</ds-button>
        </div>
      </form>
    } @else {
      @if (error()) { <p class="mc-error" role="alert">{{ error() }}</p> }
      @if (contracts() && account().status !== 'CLOSED') {
        <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="edit(current())">{{ current() ? 'Modifier ou terminer' : 'Créer le contrat' }}</ds-button>
      }
    }
    @if (past().length) {
      <p class="mc-muted">Contrats terminés :
        @for (c of past(); track c.id) { {{ fee(c) }}, jusqu’au {{ c.endsOn | date: 'd MMMM y' : '' : 'fr-FR' }}{{ $last ? '.' : ' ; ' }} }</p>
    }
  `,
  styles: [`
    :host { display: grid; gap: var(--ds-space-2); justify-items: start; }
    h3 { margin: 0; font-size: var(--ds-text-lg); }
    p { margin: 0; }
    .mc-muted { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .mc-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); width: 100%; }
    .mc-wide { grid-column: 1 / -1; }
    .mc-actions { display: flex; gap: var(--ds-space-2); }
    .mc-error { color: var(--ds-error-text, var(--ds-text)); }
  `],
})
export class ManagementContractComponent {
  readonly account = input.required<CustomerAccount>();
  private readonly api = inject(AccountingApiService);
  private readonly toasts = inject(DsToastService);
  readonly rates = TVA_RATES;
  readonly cents = formatCents;
  readonly contracts = signal<ManagementContract[] | null>(null);
  readonly current = computed(() => this.contracts()?.find((c) => !c.ended) ?? null);
  readonly past = computed(() => (this.contracts() ?? []).filter((c) => c.ended));
  readonly open = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  form: ContractForm = blank();
  private editing: number | null = null;

  constructor() { effect(() => this.load(this.account().id)); }

  fee(c: ManagementContract): string {
    return c.feeMode === 'FLAT' ? 'Forfait mensuel' : `${decimal(c.feePercent)} % du loyer de ${formatCents(c.monthlyRentCents)}`;
  }

  edit(c: ManagementContract | null): void {
    this.editing = c?.id ?? null;
    this.form = c
      ? { mode: c.feeMode, rent: amount(c.monthlyRentCents), percent: decimal(c.feePercent), flat: amount(c.flatFeeCents), tva: c.tvaRate, startsOn: c.startsOn, endsOn: c.endsOn ?? '' }
      : blank();
    this.error.set(null);
    this.open.set(true);
  }

  save(): void {
    if (this.busy()) return;
    const f = this.form;
    const percent = f.mode === 'PERCENT';
    const rent = parseAmount(f.rent);
    const share = parseAmount(f.percent);
    const flat = parseAmount(f.flat);
    if (percent && !rent) { this.error.set('Loyer illisible (ex. 6 500,00).'); return; }
    if (percent && (!share || share > 10_000)) { this.error.set('Pourcentage attendu entre 0 et 100 (ex. 8,5).'); return; }
    if (!percent && !flat) { this.error.set('Forfait illisible (ex. 500,00).'); return; }
    if (!f.startsOn) { this.error.set('Indiquez la date de début.'); return; }
    const input: ManagementContractInput = {
      feeMode: f.mode,
      monthlyRentCents: percent ? rent : null,
      feePercent: percent && share ? share / 100 : null,
      flatFeeCents: percent ? null : flat,
      tvaRate: f.tva,
      startsOn: f.startsOn,
      endsOn: f.endsOn || null,
    };
    this.busy.set(true);
    this.error.set(null);
    const sent = this.editing ? this.api.updateManagementContract(this.editing, input) : this.api.createManagementContract(this.account().id, input);
    sent.subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.toasts.success('Contrat de gestion enregistré'); this.load(this.account().id); },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'Le contrat n’a pas pu être enregistré.')); },
    });
  }

  private load(id: number): void {
    this.api.managementContracts(id).subscribe({
      next: (l) => this.contracts.set(l),
      error: (e) => this.error.set(serverMessage(e, 'Le contrat de gestion n’a pas pu être chargé.')),
    });
  }
}

function blank(): ContractForm {
  return { mode: 'PERCENT', rent: '', percent: '', flat: '', tva: 20, startsOn: '', endsOn: '' };
}

function amount(cents: number | null): string {
  return cents == null ? '' : (cents / 100).toFixed(2).replace('.', ',');
}

function decimal(value: number | null): string {
  return value == null ? '' : String(value).replace('.', ',');
}
