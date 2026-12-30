import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsEmptyStateComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsToastService,
  PageHeaderComponent,
} from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { BillingApiService, PlatformRow, longDate, mad } from '../../services/billing-api.service';
import { ACCESS_BADGES } from '../settings/subscription-settings.component';

const PLAN_LABELS = { ESSENTIEL: 'Essentiel', AGENCE: 'Agence', PREMIUM: 'Premium', RESEAU: 'Réseau' } as const;

/**
 * Plateforme : abonnements de toutes les agences. Les virements reçus se rapprochent ici (numéro
 * de facture = motif du virement) ; l'accès peut être offert (partenaire, démonstration).
 */
@Component({
  selector: 'app-platform-billing',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent, DsSkeletonComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack pb-page">
      <ds-page-header eyebrow="Plateforme" titleBefore="Abonnements des" titleAccent="agences"
        description="Virements à rapprocher, essais, lectures seules et accès offerts."></ds-page-header>

      <dl class="pb-kpis">
        <div><dt>Virements attendus</dt><dd>{{ pending().length }}</dd></div>
        <div><dt>Abonnements actifs</dt><dd>{{ count('ACTIVE') }}</dd></div>
        <div><dt>En essai</dt><dd>{{ count('TRIAL') }}</dd></div>
        <div><dt>Lecture seule</dt><dd>{{ count('READ_ONLY') }}</dd></div>
      </dl>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (rows().length === 0) {
        <ds-empty-state title="Aucune agence" description="Les agences apparaissent ici dès leur inscription."></ds-empty-state>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <div class="pb-wrap">
            <table class="pb-table">
              <caption class="sr-only">Abonnements des agences</caption>
              <thead>
                <tr><th scope="col">Agence</th><th scope="col">État</th><th scope="col">Offre</th><th scope="col">Couverte jusqu’au</th><th scope="col">Facture à payer</th><th scope="col"><span class="sr-only">Actions</span></th></tr>
              </thead>
              <tbody>
                @for (r of rows(); track r.orgId) {
                  <tr>
                    <th scope="row"><span class="pb-name">{{ r.agencyName }}</span><span class="pb-id">{{ r.orgId }}</span></th>
                    <td class="pb-nowrap"><ds-badge [status]="badge(r).status" size="sm">{{ badge(r).label }}</ds-badge>
                      @if (r.cancelAtPeriodEnd) { <span class="pb-id">résilié</span> }</td>
                    <td>{{ r.plan ? planLabel(r) : '—' }}</td>
                    <td>{{ r.coveredUntil ? date(r.coveredUntil) : '—' }}</td>
                    <td>
                      @if (r.openInvoice; as i) {
                        <span class="pb-mono">{{ i.number }}</span><br>
                        <span>{{ money(i.amountTtcCents) }} · {{ i.method === 'CARD' ? 'carte' : 'virement' }} · avant le {{ date(i.dueAt) }}</span>
                      } @else { — }
                    </td>
                    <td><div class="pb-actions">
                      @if (r.openInvoice?.method === 'TRANSFER') {
                        @if (paying() === r.openInvoice!.id) {
                          <form class="pb-pay" (ngSubmit)="markPaid(r)" novalidate>
                            <ds-input label="Référence du virement" name="ref" [(ngModel)]="reference" [error]="refError()"></ds-input>
                            <ds-input label="Reçu le" type="date" name="paidOn" [(ngModel)]="paidOn"></ds-input>
                            <div class="pb-row">
                              <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy() === r.orgId" [disabled]="busy() !== null">Confirmer</ds-button>
                              <ds-button variant="ghost" size="sm" (dsClick)="paying.set(null)">Annuler</ds-button>
                            </div>
                          </form>
                        } @else {
                          <ds-button variant="ghost" size="sm" [ariaLabel]="'Virement reçu pour la facture ' + r.openInvoice!.number" (dsClick)="startPay(r)">Virement reçu</ds-button>
                        }
                      }
                      <ds-button variant="ghost" size="sm" [loading]="busy() === r.orgId + ':gift'" [disabled]="busy() !== null"
                        [ariaLabel]="(r.status === 'COMPLIMENTARY' ? 'Retirer l’accès offert à ' : 'Offrir l’accès à ') + r.agencyName"
                        (dsClick)="toggleGift(r)">{{ r.status === 'COMPLIMENTARY' ? 'Retirer l’accès offert' : 'Offrir l’accès' }}</ds-button>
                    </div></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </ds-card>
      }
    </div>
  `,
  styles: [`
    .pb-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--ds-space-3); margin: 0; }
    .pb-kpis div { padding: var(--ds-space-4); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .pb-kpis dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.6px; text-transform: uppercase; color: var(--ds-text-muted); }
    .pb-kpis dd { margin: var(--ds-space-1) 0 0; font-family: var(--ds-font-display); font-size: var(--ds-text-2xl); color: var(--ds-text); }
    .pb-wrap { overflow-x: auto; }
    .pb-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .pb-table th, .pb-table td { text-align: start; vertical-align: top; padding: var(--ds-space-3) var(--ds-space-2); border-bottom: 1px solid var(--ds-border); color: var(--ds-text); }
    .pb-table thead th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); }
    .pb-name { display: block; font-weight: 600; }
    .pb-id { display: block; font-size: var(--ds-text-xs); font-weight: 400; color: var(--ds-text-muted); }
    .pb-nowrap { white-space: nowrap; }
    .pb-mono { font-family: var(--ds-font-mono, monospace); }
    .pb-actions { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-2); min-width: 220px; }
    .pb-pay { display: flex; flex-direction: column; gap: var(--ds-space-2); width: 100%; }
    .pb-row { display: flex; gap: var(--ds-space-2); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `],
})
export class PlatformBillingComponent {
  private readonly api = inject(BillingApiService);
  private readonly toast = inject(DsToastService);

  readonly loading = signal(true);
  readonly rows = signal<PlatformRow[]>([]);
  readonly paying = signal<number | null>(null);
  readonly busy = signal<string | null>(null);
  readonly refError = signal<string | null>(null);
  reference = '';
  paidOn = new Date().toISOString().slice(0, 10);

  readonly pending = computed(() => this.rows().filter((r) => r.openInvoice?.method === 'TRANSFER'));

  constructor() {
    this.api.platformRows().subscribe({
      next: (rows) => { this.rows.set(this.sorted(rows)); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  /** Virements à rapprocher d'abord, puis les lectures seules. */
  private sorted(rows: PlatformRow[]): PlatformRow[] {
    const rank = (r: PlatformRow) => (r.openInvoice ? 0 : r.state === 'READ_ONLY' ? 1 : r.state === 'PAYMENT_DUE' ? 2 : 3);
    return [...rows].sort((a, b) => rank(a) - rank(b) || a.agencyName.localeCompare(b.agencyName, 'fr'));
  }

  count(state: PlatformRow['state']): number { return this.rows().filter((r) => r.state === state).length; }

  startPay(r: PlatformRow): void {
    this.reference = '';
    this.refError.set(null);
    this.paidOn = new Date().toISOString().slice(0, 10);
    this.paying.set(r.openInvoice!.id);
  }

  markPaid(r: PlatformRow): void {
    if (!this.reference.trim()) {
      this.refError.set('Indiquez la référence du virement reçu.');
      return;
    }
    this.busy.set(r.orgId);
    this.api.markPaid(r.openInvoice!.id, this.reference.trim(), this.paidOn || null).subscribe({
      next: (row) => {
        this.busy.set(null);
        this.paying.set(null);
        this.replace(row);
        this.toast.success(`Virement enregistré pour ${row.agencyName}.`);
      },
      error: (err) => {
        this.busy.set(null);
        this.refError.set(serverMessage(err, 'Le virement n’a pas pu être enregistré.'));
      },
    });
  }

  toggleGift(r: PlatformRow): void {
    this.busy.set(r.orgId + ':gift');
    this.api.setComplimentary(r.orgId, r.status !== 'COMPLIMENTARY').subscribe({
      next: (row) => {
        this.busy.set(null);
        this.replace(row);
        this.toast.success(row.status === 'COMPLIMENTARY' ? `Accès offert à ${row.agencyName}.` : `Accès offert retiré : ${row.agencyName} repart en essai.`);
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'Le changement n’a pas pu être enregistré.'));
      },
    });
  }

  private replace(row: PlatformRow): void {
    this.rows.update((list) => this.sorted(list.map((r) => (r.orgId === row.orgId ? row : r))));
  }

  badge(r: PlatformRow) { return ACCESS_BADGES[r.state]; }
  planLabel(r: PlatformRow): string { return `${PLAN_LABELS[r.plan!]} · ${r.period === 'ANNUAL' ? 'annuel' : 'mensuel'}`; }
  money(c: number): string { return mad(c); }
  date(iso: string): string { return longDate(iso); }
}
