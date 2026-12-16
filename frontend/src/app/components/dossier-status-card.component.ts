import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import {
  DossierApiService,
  DossierResponse,
  DossierTransitionOption,
  DossierTransitions,
} from '../services/dossier-api.service';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsSelectComponent,
  DsToastService,
} from '../design-system';
import type { DsSelectOption } from '../design-system';
import { serverMessage } from './annonce-publication-panel.component';
import { StatusApprovalApiService, StatusChangeRequestView, isApprovalRequest } from '../services/status-approval-api.service';
import { AuthService } from '../services/auth.service';
import { isManagerOrAdmin } from '../services/agency-role';

import { WriteActionDirective } from '../directives/write-action.directive';
/**
 * Message lisible pour un changement de statut refusé : la consigne du serveur (raison manquante,
 * rendez-vous à planifier, rôle insuffisant) plutôt que le détail technique.
 */
export function transitionErrorMessage(err: unknown): string {
  const props = (err as HttpErrorResponse)?.error?.properties;
  const errors = props?.validationErrors ?? {};
  const required: unknown = errors.requiredFieldsActionableMessages;
  if (Array.isArray(required) && required.length) return String(required[0]);
  if (typeof errors.roleAuthorizationError === 'string') {
    return 'Cette étape est réservée à un manager.';
  }
  if (typeof errors.actionableMessage === 'string') return errors.actionableMessage;
  return serverMessage(err, 'Le statut n\'a pas pu être changé');
}

/**
 * Statut du dossier et étapes suivantes (ADR 0004) : les actions viennent du workflow du type de
 * dossier, telles que le serveur les autorise. Une perte demande sa raison avant d'être envoyée.
 */
@Component({
  selector: 'app-dossier-status-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [WriteActionDirective, FormsModule, DsBadgeComponent, DsButtonComponent, DsSelectComponent],
  template: `
    <section class="st" aria-labelledby="st-title">
      @if (state(); as s) {
        <div class="st-line">
          <h2 class="st-title" id="st-title">Statut</h2>
          <ds-badge [status]="badge(s.stage)">{{ s.statusLabel }}</ds-badge>
          @if (!pending() && s.transitions.length) {
            <div class="st-actions" role="group" aria-label="Étapes suivantes">
              @for (t of s.transitions; track t.statusCode) {
                <span class="st-action">
                  <ds-button appWriteAction size="sm" [variant]="variant(t)" [disabled]="busy()" (dsClick)="choose(t)">
                    {{ t.label }}
                  </ds-button>
                  @if (t.requires.includes('appointment')) {
                    <span class="st-hint">Nécessite un rendez-vous planifié</span>
                  }
                  @if (t.requires.includes('completedAppointment')) {
                    <span class="st-hint">Nécessite un rendez-vous marqué effectué</span>
                  }
                  @if (t.needsApproval) {
                    <span class="st-hint">Validé par un manager avant de s’appliquer</span>
                  }
                </span>
              }
            </div>
          } @else if (!s.transitions.length) {
            <p class="st-final">Dossier clôturé.</p>
          }
        </div>

        @if (approval(); as a) {
          <div class="st-approval" role="status">
            <p class="st-approval__text">Passage vers « {{ a.toName }} » en attente de la validation d’un manager.</p>
            @if (manager()) {
              <label class="ds-field"><span class="ds-field__label">Note pour l’agent (facultatif)</span>
                <input class="ds-field__input" name="approvalNote" maxlength="500" [(ngModel)]="note" /></label>
              <div class="st-reason__actions">
                <ds-button appWriteAction size="sm" variant="ghost" [disabled]="busy()" (dsClick)="decide(a, false)">Refuser</ds-button>
                <ds-button appWriteAction size="sm" variant="marine" [disabled]="busy()" (dsClick)="decide(a, true)">Valider le passage</ds-button>
              </div>
            } @else if (a.requestedBy === me()) {
              <div class="st-reason__actions">
                <ds-button appWriteAction size="sm" variant="ghost" [disabled]="busy()" (dsClick)="withdraw(a)">Retirer ma demande</ds-button>
              </div>
            }
          </div>
        }

        @if (pending(); as p) {
          <div class="st-reason">
            <ds-select
                [label]="'Raison — ' + p.label"
                placeholder="Choisir une raison"
                [options]="reasonOptions(p)"
                [(ngModel)]="reason"
                [disabled]="busy()">
            </ds-select>
            <div class="st-reason__actions">
              <ds-button size="sm" variant="ghost" [disabled]="busy()" (dsClick)="cancel()">Annuler</ds-button>
              <ds-button size="sm" [variant]="p.stage === 'LOST' ? 'danger' : 'marine'"
                  [disabled]="busy() || !reason" (dsClick)="confirm(p)">Confirmer</ds-button>
            </div>
          </div>
        }
      } @else {
        <div class="st-line">
          <h2 class="st-title" id="st-title">Statut</h2>
          @if (label()) { <ds-badge status="active">{{ label() }}</ds-badge> }
          @if (failed()) { <p class="st-final">Étapes suivantes indisponibles.</p> }
        </div>
      }
    </section>
  `,
  styles: [`
    .st { display: flex; flex-direction: column; gap: 12px; }
    .st-line { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; min-height: 40px; }
    .st-title { margin: 0; font-size: 14px; font-weight: 700; color: var(--ds-marine); }
    .st-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
    .st-action { display: inline-flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; }
    .st-hint { font-size: 12px; color: var(--ds-text-muted); }
    .st-reason { display: flex; flex-direction: column; gap: 8px; max-width: 420px; }
    .st-reason__actions { display: flex; justify-content: flex-end; gap: 8px; }
    .st-final { margin: 0; font-size: 13px; color: var(--ds-text-muted); }
    .st-approval { display: grid; gap: 8px; max-width: 640px; padding: 10px 12px; border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); }
    .st-approval__text { margin: 0; font-size: 13px; color: var(--ds-text); }
  `],
})
export class DossierStatusCardComponent {
  readonly dossier = input.required<DossierResponse>();
  /** Statut déjà connu de la page, affiché tant que les étapes ne sont pas chargées. */
  readonly label = input<string | null>(null);
  /** Émis avec le dossier à jour après un changement de statut. */
  readonly changed = output<DossierResponse>();

  private readonly api = inject(DossierApiService);
  private readonly toast = inject(DsToastService);
  private readonly approvals = inject(StatusApprovalApiService);
  private readonly auth = inject(AuthService);

  /** Demande de passage en attente sur ce dossier. */
  readonly approval = signal<StatusChangeRequestView | null>(null);
  readonly manager = signal(isManagerOrAdmin(this.auth));
  readonly me = signal(this.auth.getUserId());
  note = '';

  readonly state = signal<DossierTransitions | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  /** Transition en attente de sa raison. */
  readonly pending = signal<DossierTransitionOption | null>(null);
  reason = '';

  /** Recharge les transitions quand le dossier ou son statut change. */
  private readonly key = computed(() => `${this.dossier().id}:${this.dossier().statusCode ?? this.dossier().status}`);

  constructor() {
    effect(() => {
      this.key();
      this.load();
    });
  }

  badge(stage: string | null): 'success' | 'error' | 'active' {
    return stage === 'WON' ? 'success' : stage === 'LOST' ? 'error' : 'active';
  }

  variant(t: DossierTransitionOption): 'danger' | 'ghost' | 'marine' {
    if (t.stage === 'LOST') return 'danger';
    return t.stage === 'WON' ? 'marine' : 'ghost';
  }

  reasonOptions(t: DossierTransitionOption): DsSelectOption[] {
    return t.reasons.map(r => ({ value: r.code, label: r.label }));
  }

  choose(t: DossierTransitionOption): void {
    if (this.needsReason(t)) {
      this.reason = '';
      this.pending.set(t);
      return;
    }
    this.send(t, {});
  }

  confirm(t: DossierTransitionOption): void {
    const extra = t.requires.includes('lossReason') || t.stage === 'LOST' ? { lossReason: this.reason } : { wonReason: this.reason };
    this.send(t, extra);
  }

  cancel(): void {
    this.pending.set(null);
    this.reason = '';
  }

  private needsReason(t: DossierTransitionOption): boolean {
    // Une clôture perdue demande toujours sa raison quand l'agence en propose (gagnés et perdus).
    return (t.requires.includes('lossReason') || t.requires.includes('wonReason') || t.stage === 'LOST') && t.reasons.length > 0;
  }

  private send(t: DossierTransitionOption, extra: { lossReason?: string; wonReason?: string }): void {
    this.busy.set(true);
    this.api.changeStatus(this.dossier().id, { statusCode: t.statusCode, ...extra }).subscribe({
      next: d => {
        this.busy.set(false);
        this.pending.set(null);
        if (isApprovalRequest(d)) {
          this.approval.set(d);
          this.toast.success(`Demande envoyée : un manager doit valider le passage vers « ${t.label} »`);
          return;
        }
        this.toast.success(`Statut : ${t.label}`);
        this.changed.emit(d);
      },
      error: err => {
        this.busy.set(false);
        this.toast.error(transitionErrorMessage(err));
      },
    });
  }

  decide(a: StatusChangeRequestView, approve: boolean): void {
    this.busy.set(true);
    (approve ? this.approvals.approve(a.id, this.note) : this.approvals.reject(a.id, this.note)).subscribe({
      next: () => {
        this.busy.set(false);
        this.approval.set(null);
        this.note = '';
        this.toast.success(approve ? `Passage vers « ${a.toName} » validé` : 'Demande refusée');
        if (approve) this.api.getById(this.dossier().id).subscribe({ next: d => this.changed.emit(d) });
      },
      error: err => {
        this.busy.set(false);
        this.toast.error(serverMessage(err, 'Décision impossible.'));
        this.loadApproval();
      },
    });
  }

  withdraw(a: StatusChangeRequestView): void {
    this.busy.set(true);
    this.approvals.cancel(a.id).subscribe({
      next: () => { this.busy.set(false); this.approval.set(null); this.toast.success('Demande retirée'); },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Retrait impossible.')); },
    });
  }

  private loadApproval(): void {
    this.approvals.list({ dossierId: this.dossier().id, status: 'PENDING' }).subscribe({
      next: list => this.approval.set(list[0] ?? null),
      error: () => this.approval.set(null),
    });
  }

  private load(): void {
    this.loadApproval();
    const id = this.dossier().id;
    this.api.transitions(id).subscribe({
      next: s => { this.state.set(s); this.failed.set(false); },
      error: () => { this.state.set(null); this.failed.set(true); },
    });
  }
}
