import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, map } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsTabsComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsTab } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { isAccountantOnly } from '../../services/agency-role';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { FeeRequestCardComponent } from '../../components/fee-request-card/fee-request-card.component';
import {
  AccountingApiService, AccountingReview, FeeRequest, FeeRequestStatus, ReviewAction, ReviewOperation,
} from '../../services/accounting-api.service';
import { FINDING_LABEL, OPERATION_LABEL, PAYMENT_METHOD_LABEL, REVIEW_ACTION_LABEL, formatCents } from '../../utils/accounting-view';

type Tab = 'valider' | 'encaisser' | 'traiter';

const STATUSES: Record<Exclude<Tab, 'traiter'>, FeeRequestStatus[]> = {
  valider: ['DRAFT'],
  encaisser: ['ISSUED', 'PARTIALLY_PAID', 'READY', 'ISSUING'],
};

/** Validée, pas encore émise : le logiciel n'a pas répondu, Atlas renvoie seul. */
const inTransit = (r: FeeRequest): boolean => r.status === 'READY' || r.status === 'ISSUING';

/**
 * Comptabilité de l'agence (SF-25, lot 2.4) pour l'administrateur et le comptable : demandes à
 * valider, factures émises à encaisser, et ce que le logiciel a refusé ou que le contrôle
 * quotidien a relevé (EX-CPT-016, EX-CPT-018). Atlas ne corrige rien seul : chaque action ici
 * est notée au journal des échanges.
 */
@Component({
  selector: 'app-comptabilite',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsTabsComponent,
    FeeRequestCardComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Agence" titleAccent="Comptabilité"
        description="Les demandes de facture à valider, les factures à encaisser et ce que le logiciel comptable a refusé. Le numéro légal vient toujours du logiciel."></ds-page-header>
      <ds-tabs [tabs]="tabs()" [activeTab]="tab()" label="Sections de la comptabilité" (tabChange)="select($event)"></ds-tabs>

      @if (tab() !== 'traiter') {
        @if (requests(); as list) {
          @for (r of list; track r.id) {
            <app-fee-request-card [request]="r" [showDossier]="true" (changed)="reload()"></app-fee-request-card>
          } @empty {
            @if (!sending().length) { <p class="cp-muted">{{ tab() === 'valider' ? 'Aucune demande n’attend de validation.' : 'Aucune facture émise n’attend de règlement.' }}</p> }
          }
          @if (sending().length) {
            <h2 class="cp-h2">En cours d’envoi au logiciel comptable</h2>
            <p class="cp-muted">Atlas les renvoie seul jusqu’à la réponse du logiciel ; rien à faire de votre côté.</p>
            @for (r of sending(); track r.id) {
              <app-fee-request-card [request]="r" [showDossier]="true" (changed)="reload()"></app-fee-request-card>
            }
          }
          @if (former().length) {
            <h2 class="cp-h2">Restées dans l’ancien logiciel comptable</h2>
            <p class="cp-muted">Suivez leur règlement dans l’ancien logiciel : Atlas ne les met plus à jour.</p>
            @for (r of former(); track r.id) {
              <app-fee-request-card [request]="r" [showDossier]="true" (changed)="reload()"></app-fee-request-card>
            }
          }
        } @else if (error()) {
          <p class="cp-error" role="alert">{{ error() }}</p>
        } @else {
          <ds-skeleton variant="rect" height="160px"></ds-skeleton>
        }
      } @else {
        @if (review(); as rv) {
          @if (rv.total === 0) {
            <p class="cp-muted">Rien à traiter : tous les envois sont passés et le dernier contrôle n’a relevé aucun écart.</p>
          }
          @if (rv.operations.length) {
            <ds-card [pad]="true" elevation="xs">
              <section aria-labelledby="cp-ops">
                <h2 id="cp-ops" class="cp-h2">Envois refusés ou en échec</h2>
                <ul class="cp-list">
                  @for (op of rv.operations; track op.id) {
                    <li class="cp-row">
                      <div class="cp-main">
                        <strong>{{ operationLabel[op.operation] }} · {{ op.subject }}</strong>
                        <span>{{ op.message || 'Refusé par le logiciel.' }}</span>
                        <span class="cp-muted">
                          {{ op.status === 'FAILED' ? 'Sans réponse après ' + op.attempts + ' essais' : op.errorCode === 'ACCOUNTING_SOFTWARE_REPLACED' ? 'Logiciel remplacé' : 'Refusé par le logiciel' }}
                          @if (op.since) { · {{ op.since | date: 'd MMM, HH:mm' : '' : 'fr-FR' }} }
                          @if (op.dossierId) { · @if (opensDossiers) { <a [routerLink]="['/pro/dossiers', op.dossierId]" [queryParams]="{ onglet: 'facturation' }">dossier {{ op.dossierId }}</a> } @else { dossier {{ op.dossierId }} } }
                        </span>
                      </div>
                      <ds-badge [status]="op.status === 'FAILED' ? 'error' : 'warning'" size="sm">{{ op.status === 'FAILED' ? 'En échec' : 'À traiter' }}</ds-badge>
                      <div class="cp-actions">
                        @for (a of op.actions; track a) {
                          <ds-button appWriteAction [variant]="a === 'RETRY' ? 'marine' : 'ghost'" size="sm" [disabled]="busy() === op.id"
                            (dsClick)="act(op, a)">{{ actionLabel[a] }}</ds-button>
                        }
                      </div>
                      @if (form()?.id === op.id) {
                        <div class="cp-form">
                          @switch (form()!.action) {
                            @case ('LINK') {
                              <label class="ds-field"><span class="ds-field__label">Identifiant du document dans le logiciel</span>
                                <input class="ds-field__input" name="remoteId" inputmode="numeric" [(ngModel)]="formValue" /></label>
                              <p class="cp-muted">Le document doit y être validé, avec les mêmes totaux qu’Atlas au centime.</p>
                            }
                            @case ('HANDLED') {
                              @if (op.operation === 'INVOICE' || op.operation === 'CREDIT_NOTE') {
                                <label class="ds-field"><span class="ds-field__label">Numéro donné par le logiciel</span>
                                  <input class="ds-field__input" name="legalNumber" maxlength="64" [(ngModel)]="formValue" /></label>
                              }
                              <label class="ds-field"><span class="ds-field__label">Note (facultative)</span>
                                <input class="ds-field__input" name="note" maxlength="300" [(ngModel)]="formNote" /></label>
                            }
                            @case ('CANCEL') {
                              <label class="ds-field"><span class="ds-field__label">Motif de l’annulation</span>
                                <input class="ds-field__input" name="cancelReason" maxlength="300" [(ngModel)]="formValue" /></label>
                              <p class="cp-muted">Rien ne partira au logiciel ; une demande jamais émise est abandonnée.</p>
                            }
                          }
                          <div class="cp-actions">
                            <ds-button appWriteAction variant="marine" size="sm" [loading]="busy() === op.id" (dsClick)="confirm(op)">Confirmer</ds-button>
                            <ds-button variant="ghost" size="sm" (dsClick)="form.set(null)">Fermer</ds-button>
                          </div>
                        </div>
                      }
                    </li>
                  }
                </ul>
              </section>
            </ds-card>
          }
          @if (rv.findings.length) {
            <ds-card [pad]="true" elevation="xs">
              <section aria-labelledby="cp-findings">
                <h2 id="cp-findings" class="cp-h2">Écarts relevés par le contrôle quotidien</h2>
                <p class="cp-muted">Atlas ne corrige rien seul : vérifiez dans le logiciel, faites la correction utile (règlement, avoir), puis marquez l’écart traité.</p>
                <ul class="cp-list">
                  @for (f of rv.findings; track f.id) {
                    <li class="cp-row">
                      <div class="cp-main">
                        <strong>{{ findingLabel[f.kind] }} · {{ f.subject }}</strong>
                        <span>{{ f.message }}</span>
                        @if (f.atlasValue || f.remoteValue) { <span class="cp-muted">Atlas : {{ f.atlasValue || '—' }} · logiciel : {{ f.remoteValue || '—' }}</span> }
                      </div>
                      <div class="cp-actions">
                        <label class="ds-field cp-note"><span class="ds-field__label">Ce qui a été fait</span>
                          <input class="ds-field__input" [attr.name]="'resolution' + f.id" maxlength="300" [(ngModel)]="notes[f.id]" /></label>
                        <ds-button appWriteAction variant="copper" size="sm" [disabled]="busy() === -f.id" (dsClick)="resolve(f.id)">Marquer traité</ds-button>
                      </div>
                    </li>
                  }
                </ul>
              </section>
            </ds-card>
          }
          @if (rv.payments.length) {
            <ds-card [pad]="true" elevation="xs">
              <section aria-labelledby="cp-payments">
                <h2 id="cp-payments" class="cp-h2">Règlements au-delà du reste dû</h2>
                <p class="cp-muted">Ils ne sont ni comptés ni envoyés. Annulez-les depuis la facture, puis saisissez le bon montant.</p>
                <ul class="cp-list">
                  @for (p of rv.payments; track p.id) {
                    <li class="cp-row">
                      <div class="cp-main">
                        <strong>{{ methodLabel[p.method] }} de {{ money(p.amountCents) }} · {{ p.subject }}</strong>
                        <span class="cp-muted">Reçu le {{ p.paidOn | date: 'd MMM y' : '' : 'fr-FR' }}
                          @if (p.dossierId) { · @if (opensDossiers) { <a [routerLink]="['/pro/dossiers', p.dossierId]" [queryParams]="{ onglet: 'facturation' }">dossier {{ p.dossierId }}</a> } @else { dossier {{ p.dossierId }} } }</span>
                      </div>
                    </li>
                  }
                </ul>
              </section>
            </ds-card>
          }
        } @else if (error()) {
          <p class="cp-error" role="alert">{{ error() }}</p>
        } @else {
          <ds-skeleton variant="rect" height="160px"></ds-skeleton>
        }
      }
    </div>
  `,
  styles: [`
    .cp-h2 { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-lg); }
    .cp-list { list-style: none; margin: 0; padding: 0; display: grid; }
    .cp-row { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: var(--ds-space-2) var(--ds-space-3); align-items: start; padding: var(--ds-space-3) 0; border-bottom: 1px solid var(--ds-divider); }
    .cp-main { display: grid; gap: var(--ds-space-1); }
    .cp-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .cp-error { margin: 0; color: var(--ds-error-text, var(--ds-text)); }
    .cp-actions { grid-column: 1 / -1; display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: flex-end; }
    .cp-form { grid-column: 1 / -1; display: grid; gap: var(--ds-space-2); }
    .cp-note { flex: 1; min-width: 220px; }
  `],
})
export class ComptabiliteComponent {
  private readonly api = inject(AccountingApiService);
  private readonly toasts = inject(DsToastService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly operationLabel = OPERATION_LABEL;
  readonly actionLabel = REVIEW_ACTION_LABEL;
  readonly findingLabel = FINDING_LABEL;
  readonly methodLabel = PAYMENT_METHOD_LABEL;

  readonly tab = toSignal(
    this.route.queryParamMap.pipe(map((q) => (['valider', 'encaisser', 'traiter'].includes(q.get('onglet') ?? '') ? q.get('onglet') as Tab : 'valider'))),
    { initialValue: 'valider' as Tab },
  );
  readonly opensDossiers = !isAccountantOnly(inject(AuthService));
  readonly requests = signal<FeeRequest[] | null>(null);
  /** Factures et avoirs validés que le logiciel n'a pas encore reçus. */
  readonly sending = signal<FeeRequest[]>([]);
  /** Factures émises par un logiciel remplacé depuis : en lecture seule. */
  readonly former = signal<FeeRequest[]>([]);
  readonly review = signal<AccountingReview | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal<number | null>(null);
  readonly form = signal<{ id: number; action: ReviewAction } | null>(null);
  readonly counts = signal<Record<Tab, number | null>>({ valider: null, encaisser: null, traiter: null });
  formValue = '';
  formNote = '';
  notes: Record<number, string> = {};

  readonly tabs = computed<DsTab[]>(() => {
    const c = this.counts();
    return [
      { value: 'valider', label: 'À valider', badge: c.valider || undefined },
      { value: 'encaisser', label: 'À encaisser', badge: c.encaisser || undefined },
      { value: 'traiter', label: 'À traiter', badge: c.traiter || undefined },
    ];
  });

  private lastTab: Tab | null = null;

  constructor() {
    this.route.queryParamMap.subscribe(() => {
      if (this.tab() !== this.lastTab) {
        this.lastTab = this.tab();
        this.reload();
      }
    });
    this.loadCounts();
  }

  money(c: number): string { return formatCents(c); }

  select(value: string): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: value }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  reload(): void {
    this.error.set(null);
    this.form.set(null);
    const t = this.tab();
    if (t === 'traiter') {
      this.review.set(null);
      this.api.review().subscribe({
        next: (rv) => { this.review.set(rv); this.setCount('traiter', rv.total); },
        error: (e) => this.error.set(serverMessage(e, 'La revue comptable n’a pas pu être chargée.')),
      });
    } else {
      this.requests.set(null);
      this.sending.set([]);
      this.former.set([]);
      this.api.list(STATUSES[t]).subscribe({
        next: (l) => {
          const waiting = this.waiting(t, l);
          this.sending.set(l.filter(inTransit));
          this.former.set(l.filter((r) => r.kind === 'INVOICE' && !!r.replacedSoftware));
          this.requests.set(waiting);
          this.setCount(t, waiting.length);
        },
        error: (e) => this.error.set(serverMessage(e, 'Les demandes n’ont pas pu être chargées.')),
      });
    }
  }

  act(op: ReviewOperation, action: ReviewAction): void {
    if (action === 'RETRY') {
      this.run(op.id, this.api.retry(op.id), 'Relancé : Atlas renvoie l’opération au logiciel.');
      return;
    }
    this.formValue = '';
    this.formNote = '';
    this.form.set({ id: op.id, action });
  }

  confirm(op: ReviewOperation): void {
    const f = this.form();
    if (!f) return;
    const value = this.formValue.trim();
    if (f.action === 'LINK') {
      const id = Number(value);
      if (!Number.isInteger(id) || id <= 0) { this.toasts.error('Indiquez l’identifiant numérique du document dans le logiciel.'); return; }
      this.run(op.id, this.api.link(op.id, id), 'Lié au document du logiciel.');
    } else if (f.action === 'HANDLED') {
      this.run(op.id, this.api.handled(op.id, value || null, this.formNote.trim() || null), 'Marqué traité dans le logiciel.');
    } else if (f.action === 'CANCEL') {
      if (!value) { this.toasts.error('Indiquez le motif de l’annulation.'); return; }
      this.run(op.id, this.api.cancelOperation(op.id, value), 'Opération annulée.');
    }
  }

  resolve(id: number): void {
    const note = (this.notes[id] ?? '').trim();
    if (!note) { this.toasts.error('Indiquez ce qui a été fait.'); return; }
    this.busy.set(-id);
    this.api.resolveFinding(id, note).subscribe({
      next: () => { this.busy.set(null); this.toasts.success('Écart marqué traité.'); this.reload(); },
      error: (e) => { this.busy.set(null); this.toasts.error(serverMessage(e, 'Action impossible.')); },
    });
  }

  private run(id: number, call: Observable<unknown>, done: string): void {
    this.busy.set(id);
    call.subscribe({
      next: () => { this.busy.set(null); this.toasts.success(done); this.reload(); this.loadCounts(); },
      error: (e) => { this.busy.set(null); this.toasts.error(serverMessage(e, 'Action impossible.')); this.reload(); },
    });
  }

  /** Un avoir émis n'attend aucun règlement : il se lit dans le dossier. */
  private waiting(t: Tab, l: FeeRequest[]): FeeRequest[] {
    return t === 'encaisser' ? l.filter((r) => r.kind === 'INVOICE' && !inTransit(r) && !r.replacedSoftware) : l;
  }

  private setCount(t: Tab, n: number): void {
    this.counts.update((c) => ({ ...c, [t]: n }));
  }

  /** Badges des onglets : ce qui attend l'agence dans chacun. */
  private loadCounts(): void {
    this.api.list(STATUSES.valider).subscribe({ next: (l) => this.setCount('valider', l.length), error: () => undefined });
    this.api.list(STATUSES.encaisser).subscribe({ next: (l) => this.setCount('encaisser', this.waiting('encaisser', l).length), error: () => undefined });
    this.api.review().subscribe({ next: (rv) => this.setCount('traiter', rv.total), error: () => undefined });
  }
}
