import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AsyncPipe, DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, FilterBarComponent, PageHeaderComponent } from '../../design-system';
import type { DsBadgeStatus, DsFilterOption } from '../../design-system';
import { APPROVAL_LABEL, ApprovalStatus, StatusApprovalApiService, StatusChangeRequestView } from '../../services/status-approval-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { NavigationService } from '../../layout/navigation';
import { MemberNamePipe } from '../../pipes/member-name.pipe';

const BADGE: Record<ApprovalStatus, DsBadgeStatus> = {
  PENDING: 'warning', APPROVED: 'success', REJECTED: 'error', CANCELLED: 'neutral', EXPIRED: 'neutral',
};

/**
 * Passages de statut à valider (managers et administrateur) : les demandes des agents sur les
 * passages réglés « validation d'un manager ». Valider applique le passage au nom du manager ;
 * refuser laisse le dossier où il est ; l'agent est prévenu dans les deux cas.
 */
@Component({
  selector: 'app-validations',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [AsyncPipe, DatePipe, FormsModule, MemberNamePipe, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Activité" titleBefore="Passages à" titleAccent="valider"
        description="Les changements de statut demandés par les agents sur les passages qui exigent la validation d’un manager."></ds-page-header>
      <ds-filter-bar label="des demandes" [showSearch]="false" [filters]="scopes" [activeFilter]="filter() ?? ''"
        (filterChange)="show($event === 'PENDING' ? 'PENDING' : null)"></ds-filter-bar>
      @if (rows(); as list) {
        @if (list.length) {
          <ds-card [pad]="true">
            <ul class="va-list" aria-label="Demandes de passage">
              @for (r of list; track r.id) {
                <li class="va-row">
                  <div class="va-main">
                    <a [routerLink]="['/pro/dossiers', r.dossierId]">{{ r.dossierName || 'Dossier ' + r.dossierId }}</a>
                    <span>{{ r.fromName }} → <strong>{{ r.toName }}</strong></span>
                    <span class="va-muted">Demandé par {{ r.requestedBy | memberName | async }} le {{ r.createdAt | date: 'd MMM, HH:mm' : '' : 'fr-FR' }}@if (r.reason) { · {{ r.reason }} }</span>
                    @if (r.decisionNote) { <span class="va-muted">Note : {{ r.decisionNote }}</span> }
                  </div>
                  <ds-badge [status]="badge(r.status)" size="sm">{{ label(r.status) }}</ds-badge>
                  @if (r.status === 'PENDING') {
                    <div class="va-actions">
                      <label class="ds-field va-note"><span class="ds-field__label">Note pour l’agent</span>
                        <input class="ds-field__input" [attr.name]="'note' + r.id" maxlength="500" [(ngModel)]="notes[r.id]" /></label>
                      <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy() === r.id" (dsClick)="decide(r, false)">Refuser</ds-button>
                      <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() === r.id" (dsClick)="decide(r, true)">Valider</ds-button>
                    </div>
                  }
                </li>
              }
            </ul>
          </ds-card>
        } @else {
          <p class="va-muted">{{ filter() === 'PENDING' ? 'Aucun passage n’attend de validation.' : 'Aucune demande.' }}</p>
        }
      } @else {
        <ds-skeleton variant="rect" height="120px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .va-list { list-style: none; margin: 0; padding: 0; display: grid; }
    .va-row { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: var(--ds-space-2) var(--ds-space-3); align-items: start; padding: var(--ds-space-3) 0; border-bottom: 1px solid var(--ds-divider); }
    .va-main { display: grid; gap: var(--ds-space-1); }
    .va-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .va-actions { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-2); }
    .va-note { flex: 1; min-width: 220px; }
  `],
})
export class ValidationsComponent {
  private readonly api = inject(StatusApprovalApiService);
  private readonly toasts = inject(DsToastService);
  private readonly nav = inject(NavigationService);
  readonly filter = signal<ApprovalStatus | null>('PENDING');
  readonly rows = signal<StatusChangeRequestView[] | null>(null);
  readonly busy = signal<number | null>(null);
  notes: Record<number, string> = {};

  constructor() { this.load(); }

  label(s: ApprovalStatus): string { return APPROVAL_LABEL[s] ?? s; }
  badge(s: ApprovalStatus): DsBadgeStatus { return BADGE[s] ?? 'neutral'; }

  readonly scopes: DsFilterOption[] = [{ value: 'PENDING', label: 'En attente' }, { value: '', label: 'Toutes' }];

  show(f: ApprovalStatus | null): void { this.filter.set(f); this.load(); }

  private load(): void {
    this.rows.set(null);
    this.api.list(this.filter() ? { status: this.filter()! } : {}).subscribe({
      next: (l) => this.rows.set(l),
      error: () => this.rows.set([]),
    });
  }

  decide(r: StatusChangeRequestView, approve: boolean): void {
    this.busy.set(r.id);
    const note = this.notes[r.id];
    (approve ? this.api.approve(r.id, note) : this.api.reject(r.id, note)).subscribe({
      next: () => {
        this.busy.set(null);
        this.toasts.success(approve ? `Passage vers « ${r.toName} » validé` : 'Demande refusée');
        this.nav.loadValidationsCount();
        this.load();
      },
      error: (err) => { this.busy.set(null); this.toasts.error(serverMessage(err, 'Décision impossible.')); this.load(); },
    });
  }
}
