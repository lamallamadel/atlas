import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../annonce-publication-panel.component';
import { AuthService } from '../../services/auth.service';
import {
  AccountingApiService, BillingParty, BillingPartyKind, FeeKind, FeeRequest, LineInput, PaymentMethod,
} from '../../services/accounting-api.service';
import {
  FEE_KIND_LABEL, PAYER_LABEL, PAYMENT_METHOD_LABEL, PAYMENT_STATUS_LABEL, TVA_RATES, feeStatusBadge, feeStatusLabel, formatCents,
  isIssued, parseAmount,
} from '../../utils/accounting-view';
import { isAccountantOnly } from '../../services/agency-role';

interface LineDraft { label: string; feeKind: FeeKind; quantity: number; unitHt: string; tvaRate: number }

type Panel = 'cancel' | 'credit' | 'payment' | 'party' | null;

/**
 * Une demande de facture d'honoraires, un avoir ou une facture émise (SF-25, EX-CPT-017).
 * En préparation, les membres complètent client et lignes ; l'administrateur et le comptable
 * valident, saisissent les règlements et émettent les avoirs. Avant émission, la mention
 * « Demande de facture, ne vaut pas facture » reste affichée : Atlas ne numérote jamais.
 */
@Component({
  selector: 'app-fee-request-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, WriteActionDirective],
  template: `
    @let r = request();
    <ds-card [pad]="true" elevation="xs">
      <article class="fr" [attr.aria-labelledby]="'fr-title-' + r.id">
        <header class="fr-head">
          <div>
            <h3 [id]="'fr-title-' + r.id">{{ r.legalNumber ? (r.kind === 'CREDIT_NOTE' ? 'Avoir ' : 'Facture ') + r.legalNumber : r.title }}</h3>
            <p class="fr-muted">
              Réf. Atlas {{ r.atlasRef }}
              @if (r.payer) { · payeur : {{ payerLabel[r.payer] ?? r.payer }}@if (r.sharePercent !== null) { ({{ r.sharePercent }} %) } }
              @if (r.period) { · gestion de {{ r.period + '-01' | date: 'MMMM y' : '' : 'fr-FR' }} }
              @if (showDossier() && r.dossierId) { · @if (opensDossiers) { <a [routerLink]="['/pro/dossiers', r.dossierId]" [queryParams]="{ onglet: 'facturation' }">dossier {{ r.dossierId }}</a> } @else { dossier {{ r.dossierId }} } }
            </p>
            @if (r.notice) { <p class="fr-notice">{{ r.notice }}</p> }
            @if (r.issuedAt) { <p class="fr-muted">Émise le {{ r.issuedAt | date: 'd MMMM y' : '' : 'fr-FR' }} par le logiciel comptable.</p> }
            @if (r.replacedSoftware) { <p class="fr-notice">Restée dans l’ancien logiciel, {{ r.replacedSoftware }} : règlements et avoirs se font là-bas.</p> }
            @if (r.reason) { <p class="fr-muted">Motif : {{ r.reason }}</p> }
            @if (r.cancelReason) { <p class="fr-muted">Abandonnée : {{ r.cancelReason }}</p> }
          </div>
          <ds-badge [status]="badge()" size="sm">{{ statusLabel() }}</ds-badge>
        </header>

        <section class="fr-party" aria-label="Client facturé">
          <span class="fr-label">Client facturé</span>
          @if (r.billingParty; as p) {
            <span>{{ p.legalName }}@if (p.ice) { · ICE {{ p.ice }} }</span>
            @if (!p.invoiceable) { <span class="fr-warn">Fiche incomplète : une entreprise a besoin de son ICE (15 chiffres).</span> }
          } @else {
            <span class="fr-warn">À choisir avant la validation.</span>
          }
          @if (editable()) {
            <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="open('party')">{{ r.billingParty ? 'Changer' : 'Choisir' }}</ds-button>
          }
        </section>

        @if (panel() === 'party') {
          <div class="fr-panel">
            <label class="ds-field"><span class="ds-field__label">Rechercher un client facturé</span>
              <input class="ds-field__input" name="partySearch" [(ngModel)]="partyQuery" (ngModelChange)="searchParties()" autocomplete="off" /></label>
            @if (parties().length) {
              <ul class="fr-choices" aria-label="Clients trouvés">
                @for (p of parties(); track p.id) {
                  <li><button type="button" class="fr-choice" (click)="chooseParty(p)">{{ p.legalName }}@if (p.ice) { · ICE {{ p.ice }} }</button></li>
                }
              </ul>
            }
            <fieldset class="fr-new">
              <legend>Nouveau client facturé</legend>
              <label class="ds-field"><span class="ds-field__label">Type</span>
                <select class="ds-field__input" name="partyKind" [(ngModel)]="newParty.kind">
                  <option value="PERSON">Particulier</option><option value="COMPANY">Entreprise</option>
                </select></label>
              <label class="ds-field"><span class="ds-field__label">Nom ou raison sociale</span>
                <input class="ds-field__input" name="partyName" maxlength="200" [(ngModel)]="newParty.legalName" /></label>
              @if (newParty.kind === 'COMPANY') {
                <label class="ds-field"><span class="ds-field__label">ICE (15 chiffres)</span>
                  <input class="ds-field__input" name="partyIce" inputmode="numeric" maxlength="15" [(ngModel)]="newParty.ice" /></label>
              }
              <label class="ds-field"><span class="ds-field__label">Adresse</span>
                <input class="ds-field__input" name="partyAddress" maxlength="300" [(ngModel)]="newParty.addressLine" /></label>
              <label class="ds-field"><span class="ds-field__label">Ville</span>
                <input class="ds-field__input" name="partyCity" maxlength="100" [(ngModel)]="newParty.city" /></label>
              <div class="fr-actions">
                <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="createParty()">Créer et choisir</ds-button>
                <ds-button variant="ghost" size="sm" (dsClick)="open(null)">Fermer</ds-button>
              </div>
            </fieldset>
          </div>
        }

        @if (editable()) {
          <fieldset class="fr-lines-edit">
            <legend>Lignes</legend>
            @for (l of lines(); track $index; let i = $index) {
              <div class="fr-line-edit">
                <label class="ds-field fr-grow"><span class="ds-field__label">Libellé</span>
                  <input class="ds-field__input" [name]="'label' + i" maxlength="300" [(ngModel)]="l.label" /></label>
                <label class="ds-field"><span class="ds-field__label">Nature</span>
                  <select class="ds-field__input" [name]="'kind' + i" [(ngModel)]="l.feeKind">
                    @for (k of feeKinds; track k) { <option [value]="k">{{ feeKindLabel[k] }}</option> }
                  </select></label>
                <label class="ds-field fr-narrow"><span class="ds-field__label">Quantité</span>
                  <input class="ds-field__input" type="number" min="1" [name]="'qty' + i" [(ngModel)]="l.quantity" /></label>
                <label class="ds-field"><span class="ds-field__label">Prix unitaire HT (MAD)</span>
                  <input class="ds-field__input" inputmode="decimal" [name]="'unit' + i" [(ngModel)]="l.unitHt" /></label>
                <label class="ds-field fr-narrow"><span class="ds-field__label">TVA</span>
                  <select class="ds-field__input" [name]="'tva' + i" [(ngModel)]="l.tvaRate">
                    @for (t of tvaRates; track t) { <option [ngValue]="t">{{ t }} %</option> }
                  </select></label>
                <ds-button appWriteAction variant="ghost" size="sm" [attr.aria-label]="'Retirer la ligne ' + (i + 1)" (dsClick)="removeLine(i)">Retirer</ds-button>
              </div>
            }
            <div class="fr-actions">
              <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="plus" (dsClick)="addLine()">Ajouter une ligne</ds-button>
              <ds-button appWriteAction variant="copper" size="sm" [loading]="busy()" (dsClick)="saveLines()">Enregistrer les lignes</ds-button>
            </div>
          </fieldset>
        } @else {
          <table class="fr-table">
            <caption class="fr-sr">Lignes de {{ r.title }}</caption>
            <thead><tr><th scope="col">Libellé</th><th scope="col">Qté</th><th scope="col">PU HT</th><th scope="col">TVA</th><th scope="col">Total TTC</th></tr></thead>
            <tbody>
              @for (l of r.lines; track l.id) {
                <tr><td>{{ l.label }}</td><td>{{ l.quantity }}</td><td>{{ money(l.unitHtCents) }}</td><td>{{ l.tvaRate }} %</td><td>{{ money(l.totalTtcCents) }}</td></tr>
              } @empty {
                <tr><td colspan="5" class="fr-muted">Aucune ligne.</td></tr>
              }
            </tbody>
          </table>
        }

        <dl class="fr-totals">
          <div><dt>Total HT</dt><dd>{{ money(r.totalHtCents) }}</dd></div>
          <div><dt>TVA</dt><dd>{{ money(r.totalTvaCents) }}</dd></div>
          <div><dt>Total TTC</dt><dd><strong>{{ money(r.totalTtcCents) }}</strong></dd></div>
          @if (r.kind === 'INVOICE' && issued()) {
            <div><dt>Réglé</dt><dd>{{ money(r.paidCents) }}</dd></div>
            @if (r.creditedCents) { <div><dt>Crédité par avoir</dt><dd>{{ money(r.creditedCents) }}</dd></div> }
            <div><dt>Reste dû</dt><dd><strong>{{ money(r.remainingCents) }}</strong></dd></div>
          }
        </dl>

        @if (r.payments.length) {
          <section aria-label="Règlements">
            <h4>Règlements</h4>
            <ul class="fr-payments">
              @for (p of r.payments; track p.id) {
                <li>
                  <span>{{ methodLabel[p.method] }} de {{ money(p.amountCents) }} le {{ p.paidOn | date: 'd MMM y' : '' : 'fr-FR' }}
                    @if (p.reference) { · n° {{ p.reference }} }@if (p.bank) { · {{ p.bank }} }</span>
                  <span class="fr-muted">{{ paymentStatusLabel[p.status] }}@if (p.cancelReason) { : {{ p.cancelReason }} }</span>
                  @if (accountant() && p.status !== 'CANCELLED' && (!r.replacedSoftware || p.status === 'REVIEW')) {
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="startCancelPayment(p.id)">Annuler ce règlement</ds-button>
                  }
                </li>
              }
            </ul>
          </section>
        }

        @if (panel() === 'payment') {
          <fieldset class="fr-panel">
            <legend>Saisir un règlement</legend>
            <label class="ds-field"><span class="ds-field__label">Moyen</span>
              <select class="ds-field__input" name="method" [(ngModel)]="payment.method">
                @for (m of methods; track m) { <option [value]="m">{{ methodLabel[m] }}</option> }
              </select></label>
            <label class="ds-field"><span class="ds-field__label">Montant (MAD)</span>
              <input class="ds-field__input" name="amount" inputmode="decimal" [(ngModel)]="payment.amount" /></label>
            <label class="ds-field"><span class="ds-field__label">Date</span>
              <input class="ds-field__input" type="date" name="paidOn" [(ngModel)]="payment.paidOn" /></label>
            @if (payment.method === 'CHECK' || payment.method === 'TRANSFER') {
              <label class="ds-field"><span class="ds-field__label">{{ payment.method === 'CHECK' ? 'Numéro du chèque' : 'Référence du virement' }}</span>
                <input class="ds-field__input" name="reference" maxlength="100" [(ngModel)]="payment.reference" /></label>
            }
            @if (payment.method === 'CHECK') {
              <label class="ds-field"><span class="ds-field__label">Banque</span>
                <input class="ds-field__input" name="bank" maxlength="100" [(ngModel)]="payment.bank" /></label>
            }
            <div class="fr-actions">
              <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="recordPayment()">Enregistrer le règlement</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="open(null)">Annuler</ds-button>
            </div>
          </fieldset>
        }

        @if (panel() === 'cancel' || panel() === 'credit') {
          <div class="fr-panel">
            <label class="ds-field"><span class="ds-field__label">{{ reasonLabel() }}</span>
              <input class="ds-field__input" name="reason" maxlength="500" [(ngModel)]="reason" /></label>
            @if (panel() === 'credit') {
              <p class="fr-muted">L’avoir reprend tout ce qui reste à créditer sur la facture et part aussitôt au logiciel comptable.</p>
            }
            <div class="fr-actions">
              <ds-button appWriteAction [variant]="panel() === 'credit' ? 'marine' : 'danger'" size="sm" [loading]="busy()" (dsClick)="confirmReason()">{{ confirmLabel() }}</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="open(null)">Fermer</ds-button>
            </div>
          </div>
        }

        @if (error()) { <p class="fr-error" role="alert">{{ error() }}</p> }

        <div class="fr-actions">
          @if (r.status === 'DRAFT' && accountant()) {
            <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="validate()">Valider et envoyer au logiciel</ds-button>
          }
          @if (r.status === 'DRAFT' && !accountant()) {
            <span class="fr-muted">L’administrateur ou le comptable de l’agence valide la demande.</span>
          }
          @if (r.kind === 'INVOICE' && issued() && r.remainingCents > 0 && accountant() && !r.replacedSoftware && panel() !== 'payment') {
            <ds-button appWriteAction variant="copper" size="sm" (dsClick)="open('payment')">Saisir un règlement</ds-button>
          }
          @if (r.kind === 'INVOICE' && issued() && r.status !== 'CREDITED' && accountant() && !r.replacedSoftware) {
            <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="open('credit')">Émettre un avoir</ds-button>
          }
          @if (r.status === 'DRAFT' || r.status === 'READY' || r.status === 'REVIEW') {
            <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="open('cancel')">Abandonner la demande</ds-button>
          }
        </div>
      </article>
    </ds-card>
  `,
  styles: [`
    .fr { display: grid; gap: var(--ds-space-3); }
    .fr-head { display: flex; justify-content: space-between; gap: var(--ds-space-3); align-items: start; }
    .fr-head h3 { margin: 0; font-size: var(--ds-text-lg); }
    .fr-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .fr-notice { margin: var(--ds-space-1) 0 0; font-weight: 600; color: var(--ds-warning-text, var(--ds-text)); }
    .fr-warn { color: var(--ds-error-text, var(--ds-text)); font-size: var(--ds-text-sm); }
    .fr-error { margin: 0; color: var(--ds-error-text, var(--ds-text)); }
    .fr-label { font-weight: 600; }
    .fr-party { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .fr-panel, .fr-lines-edit, .fr-new { display: grid; gap: var(--ds-space-2); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); padding: var(--ds-space-3); margin: 0; }
    .fr-line-edit { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: flex-end; }
    .fr-grow { flex: 1; min-width: 200px; }
    .fr-narrow { width: 96px; }
    .fr-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .fr-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .fr-table th, .fr-table td { text-align: left; padding: var(--ds-space-1) var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); }
    .fr-totals { display: flex; flex-wrap: wrap; gap: var(--ds-space-4); margin: 0; }
    .fr-totals div { display: grid; }
    .fr-totals dt { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .fr-totals dd { margin: 0; }
    .fr-payments { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-2); }
    .fr-payments li { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .fr-choices { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-1); }
    .fr-choice { background: none; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-sm); padding: var(--ds-space-1) var(--ds-space-2); text-align: left; width: 100%; cursor: pointer; color: inherit; font: inherit; }
    .fr-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
    h4 { margin: 0 0 var(--ds-space-1); }
  `],
})
export class FeeRequestCardComponent {
  private readonly api = inject(AccountingApiService);
  private readonly auth = inject(AuthService);
  private readonly toasts = inject(DsToastService);

  readonly request = input.required<FeeRequest>();
  /** Lien vers le dossier (page Comptabilité) ; inutile sur la fiche dossier. */
  readonly showDossier = input(false);
  readonly changed = output<FeeRequest>();

  readonly feeKinds: FeeKind[] = ['SALE_COMMISSION', 'RENTAL_COMMISSION', 'FLAT_FEE', 'MANAGEMENT_FEE'];
  readonly methods: PaymentMethod[] = ['TRANSFER', 'CHECK', 'CARD_TERMINAL', 'CASH'];
  readonly tvaRates = TVA_RATES;
  readonly feeKindLabel = FEE_KIND_LABEL;
  readonly methodLabel = PAYMENT_METHOD_LABEL;
  readonly paymentStatusLabel = PAYMENT_STATUS_LABEL;

  /** Valider, encaisser, émettre un avoir : administrateur et comptable (SF-25 § 7). */
  readonly payerLabel = PAYER_LABEL;
  /** Le comptable n'ouvre pas les dossiers : le numéro lui sert de repère, sans lien. */
  readonly opensDossiers = !isAccountantOnly(this.auth);
  readonly accountant = computed(() => this.auth.hasRole('ADMIN') || this.auth.hasRole('ACCOUNTANT'));
  readonly issued = computed(() => isIssued(this.request().status));
  readonly editable = computed(() => this.request().status === 'DRAFT' && this.request().kind === 'INVOICE');
  readonly badge = computed(() => feeStatusBadge(this.request().status));
  readonly statusLabel = computed(() => feeStatusLabel(this.request()));

  readonly panel = signal<Panel>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly lines = signal<LineDraft[]>([]);
  readonly parties = signal<BillingParty[]>([]);
  private cancellingPayment: number | null = null;

  partyQuery = '';
  reason = '';
  newParty: { kind: BillingPartyKind; legalName: string; ice: string; addressLine: string; city: string } =
    { kind: 'PERSON', legalName: '', ice: '', addressLine: '', city: '' };
  payment = { method: 'TRANSFER' as PaymentMethod, amount: '', paidOn: today(), reference: '', bank: '' };

  constructor() {
    effect(() => {
      const r = this.request();
      this.lines.set(r.lines.map((l) => ({
        label: l.label, feeKind: l.feeKind, quantity: l.quantity, unitHt: (l.unitHtCents / 100).toFixed(2).replace('.', ','), tvaRate: l.tvaRate,
      })));
    });
  }

  money(c: number | null | undefined): string { return formatCents(c); }

  reasonLabel(): string {
    if (this.cancellingPayment != null) return 'Motif de l’annulation du règlement (chèque rejeté…)';
    return this.panel() === 'credit' ? 'Motif de l’avoir' : 'Motif de l’abandon';
  }

  confirmLabel(): string {
    if (this.cancellingPayment != null) return 'Annuler le règlement';
    return this.panel() === 'credit' ? 'Émettre l’avoir' : 'Abandonner la demande';
  }

  open(p: Panel): void {
    this.panel.set(p);
    this.error.set(null);
    this.reason = '';
    if (p !== 'cancel') this.cancellingPayment = null;
    if (p === 'payment') this.payment = { method: 'TRANSFER', amount: (this.request().remainingCents / 100).toFixed(2).replace('.', ','), paidOn: today(), reference: '', bank: '' };
  }

  startCancelPayment(id: number): void {
    this.open('cancel');
    this.cancellingPayment = id;
  }

  addLine(): void {
    this.lines.update((l) => [...l, { label: 'Honoraires', feeKind: 'SALE_COMMISSION', quantity: 1, unitHt: '', tvaRate: 20 }]);
  }

  removeLine(i: number): void {
    this.lines.update((l) => l.filter((_, j) => j !== i));
  }

  saveLines(): void {
    const out: LineInput[] = [];
    for (const l of this.lines()) {
      const unit = parseAmount(l.unitHt);
      if (!l.label.trim() || unit == null || !(l.quantity >= 1)) {
        this.error.set('Chaque ligne a besoin d’un libellé, d’une quantité et d’un prix HT (ex. 12 000,00).');
        return;
      }
      out.push({ label: l.label.trim(), feeKind: l.feeKind, quantity: Number(l.quantity), unitHtCents: unit, tvaRate: Number(l.tvaRate) });
    }
    this.run(this.api.update(this.request().id, null, out), 'Lignes enregistrées.');
  }

  searchParties(): void {
    const q = this.partyQuery.trim();
    if (q.length < 2) { this.parties.set([]); return; }
    this.api.searchParties(q).subscribe({ next: (l) => this.parties.set(l), error: () => this.parties.set([]) });
  }

  chooseParty(p: BillingParty): void {
    this.run(this.api.update(this.request().id, p.id, null), 'Client facturé choisi.', true);
  }

  createParty(): void {
    const n = this.newParty;
    if (!n.legalName.trim()) { this.error.set('Indiquez le nom ou la raison sociale.'); return; }
    if (n.kind === 'COMPANY' && !/^\d{15}$/.test(n.ice.trim())) { this.error.set('L’ICE d’une entreprise compte 15 chiffres.'); return; }
    this.busy.set(true);
    this.api.createParty({
      kind: n.kind, legalName: n.legalName.trim(), ice: n.kind === 'COMPANY' ? n.ice.trim() : null, addressLine: n.addressLine.trim() || null,
      city: n.city.trim() || null, country: 'MA', taxId: null, rcNumber: null, rcCourt: null, email: null, phone: null,
    }).subscribe({
      next: (p) => { this.busy.set(false); this.chooseParty(p); },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'Le client n’a pas pu être créé.')); },
    });
  }

  validate(): void {
    this.run(this.api.validate(this.request().id), 'Demande validée : elle part au logiciel comptable, qui l’émettra avec son numéro.');
  }

  recordPayment(): void {
    const amount = parseAmount(this.payment.amount);
    if (amount == null || amount <= 0) { this.error.set('Montant illisible (ex. 12 000,00).'); return; }
    const p = this.payment;
    this.run(this.api.recordPayment(this.request().id, {
      method: p.method, amountCents: amount, paidOn: p.paidOn, reference: p.reference.trim() || null, bank: p.bank.trim() || null,
    }), 'Règlement enregistré.');
  }

  confirmReason(): void {
    const reason = this.reason.trim();
    if (!reason) { this.error.set('Indiquez le motif.'); return; }
    if (this.cancellingPayment != null) {
      this.run(this.api.cancelPayment(this.cancellingPayment, reason), 'Règlement annulé.');
    } else if (this.panel() === 'credit') {
      this.busy.set(true);
      this.api.creditNote(this.request().id, reason, []).subscribe({
        next: () => {
          this.busy.set(false);
          this.panel.set(null);
          this.toasts.success('Avoir créé : il part au logiciel comptable.');
          this.api.get(this.request().id).subscribe((r) => this.changed.emit(r));
        },
        error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'L’avoir n’a pas pu être créé.')); },
      });
    } else {
      this.run(this.api.cancel(this.request().id, reason), 'Demande abandonnée.');
    }
  }

  private run(call: Observable<FeeRequest>, done: string, keepLines = false): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (r) => {
        this.busy.set(false);
        this.panel.set(null);
        this.cancellingPayment = null;
        this.toasts.success(done);
        if (keepLines) this.parties.set([]);
        this.changed.emit(r);
      },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'Action impossible.')); },
    });
  }
}

function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
