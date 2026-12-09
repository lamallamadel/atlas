import { ChangeDetectionStrategy, Component, ElementRef, Input, OnChanges, SimpleChanges, ViewChild, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsCheckboxComponent,
  DsIconComponent,
  DsInputComponent,
  DsSelectComponent,
  DsSkeletonComponent,
  DsSwitchComponent,
  DsToastService,
} from '../../design-system';
import type { DsBadgeStatus, DsSelectOption } from '../../design-system';
import {
  Closing,
  ClosingApiService,
  ClosingCondition,
  ClosingParty,
  ClosingStatus,
  CompromisDraft,
  PARTY_LABELS,
  REMINDER_ISSUES,
  STATUS_LABELS,
  draftParts,
  dueLabel,
} from '../../services/closing-api.service';
import { CompromisClausesComponent } from './compromis-clauses.component';

const STATUS_BADGES: Record<ClosingStatus, DsBadgeStatus> = {
  PENDING: 'warning',
  MET: 'success',
  WAIVED: 'neutral',
  FAILED: 'error',
};

function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * Onglet « Compromis et acte » : conditions suspensives et étapes jusqu'à l'acte (tâche de l'agent,
 * rappels au client) et projet de compromis pré-rempli, à faire relire par le notaire ou l'adoul.
 */
@Component({
  selector: 'app-dossier-closing',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule,
    DsBadgeComponent,
    DsButtonComponent,
    DsCardComponent,
    DsCheckboxComponent,
    DsIconComponent,
    DsInputComponent,
    DsSelectComponent,
    DsSkeletonComponent,
    DsSwitchComponent,
    CompromisClausesComponent,
  ],
  template: `
    <div class="cl-stack">
      <ds-card [pad]="true" elevation="xs">
        <h2 class="cl-title" id="cl-conditions">Conditions suspensives et étapes jusqu’à l’acte</h2>
        <p class="cl-hint">Chaque condition a une échéance, la partie qui doit agir et une tâche pour l’agent. Les rappels partent au client 7 jours puis 2 jours avant l’échéance, avec son accord.</p>

        @if (loading()) {
          <ds-skeleton variant="rect" height="160px"></ds-skeleton>
        } @else if (closing(); as cl) {
          @if (!cl.conditions.length) {
            <div class="cl-start">
              <p class="cl-start__text">
                {{ cl.compromiseSigned ? 'Le compromis est signé : posez la liste des conditions à lever.' : 'Posez la liste dès que le compromis est signé ; elle se pose aussi d’elle-même au passage à « Compromis signé ».' }}
                Liste usuelle, à adapter avec le notaire ou l’adoul.
              </p>
              <div class="cl-start__form">
                <ds-input label="Date du compromis" type="date" [(ngModel)]="startDate" name="startDate"></ds-input>
                <ds-checkbox label="Achat financé par un prêt" [(ngModel)]="includeLoan" name="includeLoan"></ds-checkbox>
                <ds-button variant="marine" [loading]="busy()" (dsClick)="initialize()">Poser la liste de départ</ds-button>
              </div>
            </div>
          } @else {
            <p class="cl-summary" aria-live="polite">
              {{ cl.pending }} en attente
              @if (cl.overdue) { · <span class="cl-late">{{ cl.overdue }} en retard</span> }
            </p>
            <ul class="cl-list" aria-labelledby="cl-conditions">
              @for (c of cl.conditions; track c.id) {
                <li class="cl-item" [class.cl-item--done]="c.status !== 'PENDING'">
                  <div class="cl-item__head">
                    <span class="cl-item__label">{{ c.label }}</span>
                    <ds-badge size="sm" [status]="badge(c.status)">{{ statusLabel(c.status) }}</ds-badge>
                  </div>
                  <div class="cl-item__meta">
                    <span>{{ partyLabel(c.party) }}</span>
                    <span aria-hidden="true">·</span>
                    <span>Échéance : {{ c.dueDate ? date(c.dueDate) : 'à fixer' }}</span>
                    @if (due(c); as d) { <span [class.cl-late]="c.overdue">({{ d }})</span> }
                  </div>
                  @if (c.party !== 'AGENCY' && c.status === 'PENDING') {
                    <div class="cl-item__reminders">
                      <ds-switch [checked]="c.remindClient" (checkedChange)="update(c, { remindClient: $event })"
                        [label]="c.party === 'BUYER' ? 'Rappels à l’acquéreur' : 'Rappels au vendeur'"
                        [ariaLabel]="(c.party === 'BUYER' ? 'Rappels à l’acquéreur : ' : 'Rappels au vendeur : ') + c.label"></ds-switch>
                      @if (c.reminderIssue) {
                        <p class="cl-issue" role="note">{{ issue(c) }}</p>
                      } @else if (c.lastReminderAt) {
                        <p class="cl-muted">{{ c.reminderCount }} rappel{{ c.reminderCount > 1 ? 's' : '' }}, le dernier le {{ date(c.lastReminderAt) }}</p>
                      }
                    </div>
                  }
                  <div class="cl-item__actions">
                    @if (c.status === 'PENDING') {
                      <ds-button size="sm" variant="marine" [disabled]="busy()" (dsClick)="update(c, { status: 'MET' })" [ariaLabel]="'Marquer levée : ' + c.label">Levée</ds-button>
                      <ds-button size="sm" variant="ghost" [disabled]="busy()" (dsClick)="update(c, { status: 'WAIVED' })" [ariaLabel]="'Marquer renoncée : ' + c.label">Renoncée</ds-button>
                      <ds-button size="sm" variant="ghost" [disabled]="busy()" (dsClick)="update(c, { status: 'FAILED' })" [ariaLabel]="'Marquer non levée : ' + c.label">Non levée</ds-button>
                      <span class="cl-date">
                        <ds-input type="date" [ngModel]="c.dueDate" (ngModelChange)="changeDate(c, $event)"
                          [ariaLabelInput]="'Échéance : ' + c.label" [name]="'due-' + c.id"></ds-input>
                      </span>
                    } @else {
                      <ds-button size="sm" variant="ghost" [disabled]="busy()" (dsClick)="update(c, { status: 'PENDING' })" [ariaLabel]="'Rouvrir : ' + c.label">Rouvrir</ds-button>
                    }
                    <ds-button size="sm" variant="icon" [disabled]="busy()" (dsClick)="remove(c)" [ariaLabel]="'Retirer : ' + c.label">
                      <ds-icon name="trash" [size]="16" aria-hidden="true"></ds-icon>
                    </ds-button>
                  </div>
                </li>
              }
            </ul>

            @if (adding()) {
              <form class="cl-add" (ngSubmit)="add()" aria-label="Ajouter une condition">
                <ds-input label="Condition ou étape" [(ngModel)]="newLabel" name="newLabel" placeholder="Ex. : accord de la banque sur la mainlevée"></ds-input>
                <ds-select label="Partie qui doit agir" [options]="partyOptions" [(ngModel)]="newParty" name="newParty"></ds-select>
                <ds-input label="Échéance" type="date" [(ngModel)]="newDue" name="newDue"></ds-input>
                @if (newParty !== 'AGENCY') {
                  <ds-checkbox label="Rappels au client" [(ngModel)]="newRemind" name="newRemind"></ds-checkbox>
                }
                <div class="cl-add__actions">
                  <ds-button nativeType="submit" variant="marine" [disabled]="busy() || !newLabel.trim()">Ajouter</ds-button>
                  <ds-button variant="ghost" (dsClick)="adding.set(false)">Annuler</ds-button>
                </div>
              </form>
            } @else {
              <ds-button variant="ghost" prefixIcon="plus" (dsClick)="adding.set(true)">Ajouter une condition</ds-button>
            }
          }
        } @else if (error()) {
          <p class="cl-issue" role="alert">{{ error() }}</p>
        }
      </ds-card>

      <app-compromis-clauses [dossierId]="dossierId" (saved)="clausesSaved()"></app-compromis-clauses>

      <ds-card [pad]="true" elevation="xs">
        <div #draftAnchor tabindex="-1" class="cl-anchor"></div>
        <h2 class="cl-title" id="cl-draft">Projet de compromis</h2>
        <p class="cl-hint">Brouillon pré-rempli depuis le dossier : parties, bien et titre foncier, offre acceptée, honoraires du mandat et conditions ci-dessus, prix en dirhams et en lettres. Rien n’est inventé : ce qui manque reste « à compléter ». À faire relire par le notaire ou l’adoul avant toute signature.</p>
        <div class="cl-draft__form">
          <ds-input label="Avance à la signature (% du prix)" type="number" [(ngModel)]="deposit" name="deposit"></ds-input>
          <ds-button variant="marine" [loading]="drafting()" (dsClick)="preview()">Prévisualiser</ds-button>
          <ds-button variant="ghost" [disabled]="saving()" (dsClick)="saveDraft()">Enregistrer dans les documents</ds-button>
        </div>

        @if (draft(); as dr) {
          <div class="cl-draft" aria-labelledby="cl-draft">
            <p class="cl-notice" role="note">{{ dr.notice }}</p>
            @for (w of dr.warnings; track w) { <p class="cl-warning" role="note">{{ w }}</p> }
            @if (dr.missing.length) {
              <div class="cl-missing">
                <p class="cl-missing__title">À compléter ({{ dr.missing.length }})</p>
                <ul>@for (m of dr.missing; track m) { <li>{{ m }}</li> }</ul>
              </div>
            }
            <article class="cl-doc">
              <h3 class="cl-doc__title">{{ dr.title }}</h3>
              @for (s of dr.sections; track s.heading) {
                <h4 class="cl-doc__heading">{{ s.heading }}</h4>
                @for (p of s.paragraphs; track $index) {
                  <p>@for (part of parts(p); track $index) {@if (part.missing) {<mark>{{ part.text }}</mark>} @else {{{ part.text }}}}</p>
                }
              }
            </article>
          </div>
        }
      </ds-card>
    </div>
  `,
  styles: [`
    :host { display: block; }
    .cl-stack { display: flex; flex-direction: column; gap: var(--ds-space-5); }
    .cl-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .cl-hint { margin: var(--ds-space-1) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); line-height: 1.5; }
    .cl-start__text { margin: 0 0 var(--ds-space-3); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .cl-start__form, .cl-draft__form { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); }
    .cl-summary { margin: 0 0 var(--ds-space-3); font-size: var(--ds-text-sm); color: var(--ds-text); font-weight: 600; }
    .cl-late { color: var(--ds-error); font-weight: 600; }
    .cl-list { list-style: none; margin: 0 0 var(--ds-space-4); padding: 0; display: flex; flex-direction: column; }
    .cl-item { padding: var(--ds-space-3) 0; border-bottom: 1px solid var(--ds-border); display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .cl-item--done .cl-item__label { color: var(--ds-text-muted); }
    .cl-item__head { display: flex; justify-content: space-between; gap: var(--ds-space-3); align-items: flex-start; }
    .cl-item__label { font-weight: 600; color: var(--ds-text); font-size: var(--ds-text-sm); }
    .cl-item__head ds-badge { flex-shrink: 0; white-space: nowrap; }
    .cl-item__meta { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .cl-item__reminders { display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .cl-item__actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .cl-date { width: 11rem; }
    .cl-issue { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-error); }
    .cl-muted { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .cl-add { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); align-items: end; padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); }
    .cl-add__actions { display: flex; gap: var(--ds-space-2); }
    .cl-anchor { outline: none; }
    .cl-draft { margin-top: var(--ds-space-4); display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .cl-notice { margin: 0; padding: var(--ds-space-3); border: 1px solid var(--ds-primary); border-radius: var(--ds-radius-md); background: var(--ds-primary-subtle); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .cl-warning { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .cl-missing { font-size: var(--ds-text-sm); color: var(--ds-text); }
    .cl-missing__title { margin: 0 0 var(--ds-space-1); font-weight: 600; }
    .cl-missing ul { margin: 0; padding-inline-start: var(--ds-space-5); columns: 2; }
    .cl-doc { padding: var(--ds-space-5); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); line-height: 1.7; color: var(--ds-text); }
    .cl-doc__title { margin: 0 0 var(--ds-space-3); font-family: var(--ds-font-display); font-size: var(--ds-text-xl); }
    .cl-doc__heading { margin: var(--ds-space-4) 0 var(--ds-space-1); font-family: var(--ds-font-display); font-size: var(--ds-text-base); }
    .cl-doc p { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-sm); }
    .cl-doc mark { background: var(--ds-primary-subtle); color: var(--ds-primary); padding: 0 2px; border-radius: 2px; white-space: nowrap; }
    @media (max-width: 640px) { .cl-missing ul { columns: 1; } }
  `],
})
export class DossierClosingComponent implements OnChanges {
  @Input({ required: true }) dossierId!: number;
  /** Incrémenté par la fiche (bouton « Générer compromis ») pour ouvrir l'aperçu. */
  @Input() draftRequest = 0;

  @ViewChild('draftAnchor') draftAnchor?: ElementRef<HTMLElement>;

  private readonly api = inject(ClosingApiService);
  private readonly toast = inject(DsToastService);

  readonly closing = signal<Closing | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  readonly adding = signal(false);
  readonly draft = signal<CompromisDraft | null>(null);
  readonly drafting = signal(false);
  readonly saving = signal(false);

  startDate = today();
  includeLoan = true;
  deposit = 10;
  newLabel = '';
  newParty: ClosingParty = 'SELLER';
  newDue = '';
  newRemind = true;

  readonly partyOptions: DsSelectOption[] = (Object.keys(PARTY_LABELS) as ClosingParty[]).map(p => ({ value: p, label: PARTY_LABELS[p] }));
  readonly parts = draftParts;
  readonly due = dueLabel;

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['dossierId'] && this.dossierId) {
      this.load();
    }
    if (changes['draftRequest'] && this.draftRequest > 0) {
      this.preview(true);
    }
  }

  badge(status: ClosingStatus): DsBadgeStatus { return STATUS_BADGES[status]; }
  statusLabel(status: ClosingStatus): string { return STATUS_LABELS[status]; }
  partyLabel(party: ClosingParty): string { return PARTY_LABELS[party]; }
  issue(c: ClosingCondition): string { return c.reminderIssue ? REMINDER_ISSUES[c.reminderIssue] : ''; }

  date(value: string): string {
    const d = new Date(value.length === 10 ? value + 'T00:00:00' : value);
    return d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
  }

  initialize(): void {
    this.run(this.api.init(this.dossierId, this.startDate, this.includeLoan), 'Liste des conditions posée, avec une tâche pour chacune.');
  }

  update(c: ClosingCondition, body: Parameters<ClosingApiService['update']>[1]): void {
    this.run(this.api.update(c.id, body));
  }

  changeDate(c: ClosingCondition, value: string): void {
    if (value && /^\d{4}-\d{2}-\d{2}$/.test(value) && value !== c.dueDate) {
      this.update(c, { dueDate: value });
    }
  }

  remove(c: ClosingCondition): void {
    this.run(this.api.remove(c.id), 'Condition retirée, sa tâche est annulée.');
  }

  add(): void {
    if (!this.newLabel.trim()) return;
    this.run(
      this.api.add(this.dossierId, { label: this.newLabel.trim(), party: this.newParty, dueDate: this.newDue || null, remindClient: this.newRemind }),
      'Condition ajoutée.',
      () => { this.adding.set(false); this.newLabel = ''; this.newDue = ''; },
    );
  }

  preview(scroll = false): void {
    this.drafting.set(true);
    this.api.draft(this.dossierId, this.deposit).subscribe({
      next: d => {
        this.draft.set(d);
        this.drafting.set(false);
        if (scroll) setTimeout(() => this.draftAnchor?.nativeElement.focus());
      },
      error: () => { this.drafting.set(false); this.toast.error('Projet de compromis indisponible.'); },
    });
  }

  /** Les clauses changent le projet : l'aperçu ouvert est relu. */
  clausesSaved(): void {
    if (this.draft()) this.preview();
  }

  saveDraft(): void {
    this.saving.set(true);
    this.api.saveDraft(this.dossierId, this.deposit).subscribe({
      next: doc => { this.saving.set(false); this.toast.success(`« ${doc.fileName} » enregistré : onglet Documents, pour l’imprimer ou l’envoyer en signature.`); },
      error: () => { this.saving.set(false); this.toast.error('Enregistrement impossible.'); },
    });
  }

  private load(): void {
    this.loading.set(true);
    this.api.get(this.dossierId).subscribe({
      next: c => { this.closing.set(c); this.loading.set(false); },
      error: () => { this.loading.set(false); this.error.set('Conditions indisponibles. Réessayez dans un instant.'); },
    });
  }

  private run(call: ReturnType<ClosingApiService['get']>, message?: string, after?: () => void): void {
    this.busy.set(true);
    call.subscribe({
      next: c => {
        this.closing.set(c);
        this.busy.set(false);
        if (message) this.toast.success(message);
        after?.();
        if (this.draft()) this.preview();
      },
      error: err => {
        this.busy.set(false);
        this.toast.error(err?.status === 409 ? 'La liste existe déjà.' : 'Modification impossible. Réessayez.');
      },
    });
  }
}
