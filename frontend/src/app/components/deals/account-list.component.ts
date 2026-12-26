import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AccountStatus, CustomerAccount, PeopleApiService } from '../../services/people-api.service';
import { ACCOUNT_BADGE, ACCOUNT_KIND, ACCOUNT_STATUS, accountAction } from '../../utils/people-view';
import { serverMessage } from '../annonce-publication-panel.component';

/** Comptes d'un client : ce que l'agence gère pour lui, et leur état. Clore demande un motif. */
@Component({
  selector: 'app-account-list',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, WriteActionDirective],
  template: `
    <ul class="ac-list" aria-label="Comptes">
      @for (a of accounts(); track a.id) {
        <li class="ac-row">
          <div class="ac-main">
            <strong>{{ kinds[a.kind] }}</strong>
            <span class="ac-muted">Ouvert le {{ a.openedAt | date: 'd MMM y' : '' : 'fr-FR' }}@if (a.closedAt) { · clos le {{ a.closedAt | date: 'd MMM y' : '' : 'fr-FR' }}@if (a.closeReason) { · {{ a.closeReason }} } }</span>
            @if (showDossier() && a.dossierId) { <a [routerLink]="['/pro/dossiers', a.dossierId]">Dossier {{ a.dossierId }}</a> }
          </div>
          <ds-badge [status]="badges[a.status]" size="sm">{{ statuses[a.status] }}</ds-badge>
          @if (closing() === a.id) {
            <form class="ac-close" (ngSubmit)="change(a, 'CLOSED', reason)">
              <label class="ds-field ac-reason"><span class="ds-field__label">Motif de clôture</span>
                <input class="ds-field__input" name="reason" maxlength="500" required [(ngModel)]="reason" /></label>
              <ds-button variant="ghost" size="sm" (dsClick)="closing.set(null)">Annuler</ds-button>
              <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || !reason.trim()" (dsClick)="change(a, 'CLOSED', reason)">Clore le compte</ds-button>
            </form>
          } @else if (a.next.length) {
            <div class="ac-actions">
              @for (n of a.next; track n) {
                <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()"
                  [ariaLabel]="action(a.status, n) + ' le compte ' + kinds[a.kind].toLowerCase()" (dsClick)="start(a, n)">{{ action(a.status, n) }}</ds-button>
              }
            </div>
          }
        </li>
      }
    </ul>
  `,
  styles: [`
    .ac-list { list-style: none; margin: 0; padding: 0; display: grid; }
    .ac-row { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: var(--ds-space-2) var(--ds-space-3); align-items: start; padding: var(--ds-space-3) 0; }
    .ac-row + .ac-row { border-top: 1px solid var(--ds-divider); }
    .ac-main { display: grid; gap: var(--ds-space-1); overflow-wrap: anywhere; }
    .ac-muted { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .ac-actions, .ac-close { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-2); }
    .ac-reason { flex: 1; min-width: 180px; }
  `],
})
export class AccountListComponent {
  readonly accounts = input.required<CustomerAccount[]>();
  readonly showDossier = input(true);
  readonly changed = output<CustomerAccount>();

  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly kinds = ACCOUNT_KIND;
  readonly statuses = ACCOUNT_STATUS;
  readonly badges = ACCOUNT_BADGE;
  readonly action = accountAction;
  readonly closing = signal<number | null>(null);
  readonly busy = signal(false);
  reason = '';

  start(a: CustomerAccount, target: AccountStatus): void {
    if (target !== 'CLOSED') { this.change(a, target); return; }
    this.reason = '';
    this.closing.set(a.id);
  }

  change(a: CustomerAccount, target: AccountStatus, reason?: string): void {
    if (this.busy() || (target === 'CLOSED' && !reason?.trim())) return;
    this.busy.set(true);
    this.api.changeAccountStatus(a.id, target, reason?.trim()).subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.closing.set(null);
        this.toasts.success(`Compte : ${ACCOUNT_STATUS[saved.status].toLowerCase()}`);
        this.changed.emit(saved);
      },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Le compte n’a pas pu être modifié.')); },
    });
  }
}
