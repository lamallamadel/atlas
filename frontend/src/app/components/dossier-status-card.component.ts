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
  DsButtonComponent,
  DsSelectComponent,
  DsToastService,
} from '../design-system';
import type { DsSelectOption } from '../design-system';
import { serverMessage } from './annonce-publication-panel.component';
import { StatusApprovalApiService, StatusChangeRequestView, isApprovalRequest } from '../services/status-approval-api.service';
import { AuthService } from '../services/auth.service';
import { isManagerOrAdmin } from '../services/agency-role';

import { DossierSaleFormComponent } from './dossier-sale-form.component';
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
 * Le passage demande une raison avant d'être envoyé. Une clôture perdue la demande toujours quand
 * l'agence en propose (gagnés et perdus). Même règle sur la fiche et dans le tableau (EX-CRM-052).
 */
export function moveNeedsReason(t: DossierTransitionOption): boolean {
  return (t.requires.includes('lossReason') || t.requires.includes('wonReason') || t.stage === 'LOST') && t.reasons.length > 0;
}

/**
 * Statut du dossier et étapes suivantes (ADR 0004) : les actions viennent du workflow du type de
 * dossier, telles que le serveur les autorise. Une perte demande sa raison avant d'être envoyée.
 */
@Component({
  selector: 'app-dossier-status-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [WriteActionDirective, FormsModule, DossierSaleFormComponent, DsButtonComponent, DsSelectComponent],
  template: `
    <section class="st" aria-labelledby="st-title">
      @if (state(); as s) {
        <h2 class="st-title" id="st-title">Statut</h2>
        <div class="st-head">
          <div class="st-now">
            <span class="st-eyebrow" aria-hidden="true">Étape</span>
            <span class="st-label">{{ head(s.statusLabel) }}@if (tail(s.statusLabel)) { <em class="st-label__em"> {{ tail(s.statusLabel) }}</em> }</span>
          </div>
          @if (!pending() && (others().length || next())) {
            <div class="st-actions" role="group" aria-label="Passer à une autre étape">
              @for (t of others(); track t.statusCode) {
                <button type="button" appWriteAction class="st-go st-go--out" [class.st-go--lost]="t.stage === 'LOST'" [disabled]="busy()" (click)="choose(t)">{{ t.stage === 'LOST' ? 'Marquer ' + t.label.toLowerCase() : t.label }}</button>
              }
              @if (next(); as n) {
                <ds-button appWriteAction variant="marine" size="md" [disabled]="busy()" (dsClick)="choose(n)">Passer à {{ n.label }} →</ds-button>
              }
            </div>
          } @else if (!s.transitions.length) {
            <p class="st-final">Dossier clôturé.</p>
          }
        </div>
        @if (steps().length) {
          <ol class="st-steps" aria-label="Étapes du dossier">
            @for (p of steps(); track p.statusCode) {
              <li class="st-step" [class.st-step--done]="p.done" [class.st-step--now]="p.now" [class.st-step--next]="!!p.move" [attr.aria-current]="p.now ? 'step' : null">
                @if (p.move; as t) {
                  <button type="button" appWriteAction class="st-go" [disabled]="busy()" (click)="choose(t)">
                    <span class="st-bar" aria-hidden="true"></span><span class="st-name">{{ p.label }}</span>
                  </button>
                } @else {
                  <span class="st-bar" aria-hidden="true"></span>
                  <span class="st-name">{{ p.label }}@if (p.done) { <span class="st-sr"> (passée)</span> } @else if (p.skipped) { <span> (non faite)</span> }</span>
                }
              </li>
            }
          </ol>
        }
        @if (hints().length) {
          <ul class="st-hints">
            @for (h of hints(); track h) { <li>{{ h }}</li> }
          </ul>
        }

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

        @if (sale(); as t) {
          <app-dossier-sale-form [dossierId]="dossier().id" [option]="t" (concluded)="onConcluded(t, $event)" (closed)="sale.set(null)"></app-dossier-sale-form>
        }

        @if (pending(); as p) {
          <div class="st-reason">
            @if (needsReason(p)) { <ds-select
                [label]="'Raison — ' + p.label"
                placeholder="Choisir une raison"
                [options]="reasonOptions(p)"
                [(ngModel)]="reason"
                [disabled]="busy()">
            </ds-select> } @else { <p class="st-final">Passer le dossier à « {{ p.label }} » ? Il ne sera plus à suivre.</p> }
            @if (p.stage === 'LOST' && upcoming(); as n) {
              <p class="st-final" role="note">{{ n === 1 ? 'Son rendez-vous à venir sera annulé' : 'Ses ' + n + ' rendez-vous à venir seront annulés' }}. Prévenez le client.</p>
            }
            <div class="st-reason__actions">
              <ds-button size="sm" variant="ghost" [disabled]="busy()" (dsClick)="cancel()">Annuler</ds-button>
              <ds-button size="sm" [variant]="p.stage === 'LOST' ? 'danger' : 'marine'"
                  [disabled]="busy() || (needsReason(p) && !reason)" (dsClick)="confirm(p)">Confirmer</ds-button>
            </div>
          </div>
        }
      } @else {
        <h2 class="st-title" id="st-title">Statut</h2>
        <div class="st-head">
          <div class="st-now">
            <span class="st-eyebrow" aria-hidden="true">Étape</span>
            @if (label()) { <span class="st-label">{{ label() }}</span> }
          </div>
          @if (failed()) { <p class="st-final">Étapes suivantes indisponibles.</p> }
        </div>
      }
    </section>
  `,
  styles: [`
    /* Barre des étapes (design system, maquette « Fiche dossier ») : l'étape en cours en grand,
       puis une barre par étape. Les étapes permises maintenant sont des boutons. */
    .st { display: flex; flex-direction: column; gap: 14px; padding: 18px 20px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg, 12px); background: var(--ds-surface); }
    .st-head { display: flex; flex-wrap: wrap; align-items: flex-end; justify-content: space-between; gap: 12px; }
    .st-now { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
    .st-eyebrow { font-size: 11px; font-weight: 600; letter-spacing: 1.4px; text-transform: uppercase; color: var(--ds-text-muted); }
    .st-label { font-family: var(--ds-font-display); font-size: 26px; font-weight: 600; line-height: 1.15; color: var(--ds-text); }
    .st-label__em { font-style: italic; font-weight: 500; color: var(--ds-primary); }
    .st-steps { display: flex; flex-wrap: wrap; gap: 8px; margin: 0; padding: 0; list-style: none; }
    /* Jamais plus étroite que son plus long mot : « commercialisation » ne se coupe pas. */
    .st-step { flex: 1 1 0; min-width: min-content; display: flex; flex-direction: column; gap: 6px; font-size: 12px; font-weight: 500; color: var(--ds-text-muted); }
    .st-bar { display: block; height: 8px; border-radius: 4px; background: var(--ds-surface-offset); }
    .st-name { overflow-wrap: break-word; }
    .st-step--done { color: var(--ds-marine); }
    .st-step--done .st-bar { background: var(--ds-marine); }
    .st-step--now { color: var(--ds-primary); font-weight: 700; }
    .st-step--now .st-bar { background: var(--ds-primary); }
    .st-step--next .st-bar { background: var(--ds-marine-hl); }
    .st-step .st-go { display: flex; flex-direction: column; align-items: stretch; gap: 6px; width: 100%; min-height: 40px; padding: 0 0 4px; border: 0; border-radius: var(--ds-radius-sm, 4px); background: transparent; color: var(--ds-marine); font: inherit; font-weight: 600; text-align: left; cursor: pointer; }
    .st-step .st-go:hover:not(:disabled):not([aria-disabled='true']) .st-bar { background: var(--ds-marine); }
    .st-step .st-go:hover:not(:disabled):not([aria-disabled='true']) .st-name { text-decoration: underline; }
    .st-go:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .st-go:disabled, .st-go[aria-disabled='true'] { cursor: not-allowed; color: var(--ds-text-muted); }
    .st-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
    .st-go--out { display: inline-flex; align-items: center; min-height: 40px; padding: 0 14px; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-marine); font: inherit; font-size: 13px; font-weight: 600; cursor: pointer; }
    .st-go--out:hover:not(:disabled):not([aria-disabled='true']) { border-color: var(--ds-marine); }
    .st-go--lost { color: var(--ds-error); }
    .st-go--lost:hover:not(:disabled):not([aria-disabled='true']) { border-color: var(--ds-error); }
    .st-hints { margin: 0; padding: 0; list-style: none; display: flex; flex-wrap: wrap; gap: 2px 16px; font-size: 12px; color: var(--ds-text-muted); }
    .st-title, .st-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
    /* Téléphone : l'étape en cours et celles qu'on peut choisir ; le reste n'aide pas à décider. */
    @media (max-width: 640px) {
      .st { padding: 14px 16px; }
      .st-label { font-size: 22px; }
      .st-step:not(.st-step--now):not(.st-step--next) { display: none; }
    }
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
  /** Issue demandée depuis le tableau : son formulaire s'ouvre avec la page. */
  readonly open = input<'WON' | 'LOST' | null>(null);
  /** Étape exacte visée par le dépôt dans le tableau, quand le workflow a plusieurs clôtures. */
  readonly openCode = input<string | null>(null);
  /** Rendez-vous à venir du dossier : « Perdu » les annule. */
  readonly upcoming = input(0);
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
  /** « Gagné » d'un acheteur, locataire ou mandat : le bien et le prix se demandent d'abord. */
  readonly sale = signal<DossierTransitionOption | null>(null);

  /** Recharge les transitions quand le dossier ou son statut change. */
  private readonly key = computed(() => `${this.dossier().id}:${this.dossier().statusCode ?? this.dossier().status}`);

  /** Ligne des étapes : faite, en cours, permise maintenant (bouton) ou à venir. */
  readonly steps = computed(() => {
    const s = this.state();
    const list = s?.steps ?? [];
    const current = list.findIndex(x => x.statusCode === s?.statusCode);
    const moves = this.pending() || this.sale() ? [] : s?.transitions ?? [];
    return list.map((x, i) => ({ ...x, now: i === current, done: i < current && x.reached !== false, skipped: i < current && x.reached === false, move: moves.find(t => t.statusCode === x.statusCode) ?? null }));
  });
  /** L'étape en cours est sur la ligne (un dossier perdu n'y est plus). */
  readonly onLine = computed(() => this.steps().some(x => x.now));
  /** Passages hors de la ligne : « Perdu », ou une étape propre à l'agence. */
  readonly others = computed(() => {
    const codes = new Set(this.steps().map(x => x.statusCode));
    return (this.state()?.transitions ?? []).filter(t => !codes.has(t.statusCode));
  });
  /** Étape suivante sur la ligne, permise maintenant : le bouton principal « Passer à … ». */
  readonly next = computed(() => {
    const list = this.steps();
    const now = list.findIndex(x => x.now);
    return now < 0 ? null : list.slice(now + 1).find(x => !!x.move)?.move ?? null;
  });

  /** Libellé de l'étape (maquette) : le premier mot droit, la suite en italique. */
  head(label: string): string {
    const i = label.indexOf(' ');
    return i < 0 ? label : label.slice(0, i);
  }

  tail(label: string): string {
    const i = label.indexOf(' ');
    return i < 0 ? '' : label.slice(i + 1);
  }

  readonly hints = computed(() => (this.pending() ? [] : this.state()?.transitions ?? []).flatMap(t => [
    ...(t.requires.includes('appointment') ? [`${t.label} : nécessite un rendez-vous planifié`] : []),
    ...(t.requires.includes('startedAppointment') ? [`${t.label} : possible à partir de l’heure du rendez-vous`] : []),
    ...(t.requires.includes('completedAppointment') ? [`${t.label} : nécessite un rendez-vous marqué effectué`] : []),
    ...(t.needsApproval ? [`${t.label} : validé par un manager avant de s’appliquer`] : []),
  ]));

  constructor() {
    effect(() => {
      this.key();
      this.load();
    });
  }

  badge(stage: string | null): 'success' | 'error' | 'active' {
    return stage === 'WON' ? 'success' : stage === 'LOST' ? 'error' : 'active';
  }

  reasonOptions(t: DossierTransitionOption): DsSelectOption[] {
    return t.reasons.map(r => ({ value: r.code, label: r.label }));
  }

  choose(t: DossierTransitionOption): void {
    if (t.stage === 'WON' && this.asksPrice()) {
      this.sale.set(t);
      return;
    }
    if (this.needsReason(t) || t.stage === 'WON') {
      this.reason = '';
      this.pending.set(t);
      return;
    }
    this.send(t, {});
  }

  confirm(t: DossierTransitionOption): void {
    const extra = !this.reason ? {} : t.requires.includes('lossReason') || t.stage === 'LOST' ? { lossReason: this.reason } : { wonReason: this.reason };
    this.send(t, extra);
  }

  cancel(): void {
    this.pending.set(null);
    this.reason = '';
  }

  private opened = false;

  private openRequested(s: DossierTransitions): void {
    const closings = this.open() && !this.opened ? s.transitions.filter(t => t.stage === this.open()) : [];
    const move = closings.find(t => t.statusCode === this.openCode()) ?? closings[0];
    if (!move) return;
    this.opened = true;
    if (move.stage === 'WON' || this.needsReason(move)) this.choose(move);
  }

  private asksPrice(): boolean {
    const type = this.state()?.caseType ?? '';
    return type.startsWith('CRM_MANDATE') || (type.startsWith('CRM_LEAD') && type !== 'CRM_LEAD_B2B_DEMO');
  }

  onConcluded(t: DossierTransitionOption, waiting: StatusChangeRequestView | null): void {
    this.sale.set(null);
    if (waiting) {
      this.approval.set(waiting);
      this.toast.success(`Demande envoyée : un manager doit valider le passage vers « ${t.label} »`);
      return;
    }
    this.toast.success('Affaire conclue');
    this.api.getById(this.dossier().id).subscribe({ next: d => this.changed.emit(d) });
  }

  needsReason(t: DossierTransitionOption): boolean {
    return moveNeedsReason(t);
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
      next: s => { this.state.set(s); this.failed.set(false); this.openRequested(s); },
      error: () => { this.state.set(null); this.failed.set(true); },
    });
  }
}
