import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WorkflowApiService, WorkflowDefinition, WorkflowState, WorkflowTransition } from '../../services/workflow-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { WorkflowGraphComponent } from './workflow-graph/workflow-graph.component';
import { TransitionRuleFormComponent } from './transition-rule-form/transition-rule-form.component';
import { WorkflowPreviewComponent } from './workflow-preview/workflow-preview.component';
import { dossierTypeOptions } from '../../utils/dossier-types';
import { PieceRulesComponent } from './piece-rules.component';
import { EffortThresholdRuleComponent } from './effort-threshold-rule.component';

/** Types dont l'agence règle le parcours : libellés du référentiel unique (SF-03 EX-CRM-047). */
export const CASE_TYPES = dossierTypeOptions(['CRM_LEAD_BUY', 'CRM_LEAD_RENT', 'CRM_LEAD', 'CRM_MANDATE_SALE', 'CRM_MANDATE_RENT']);
export const MANAGERS = ['MANAGER', 'ADMIN', 'SUPER_ADMIN'];
/** Champs qu'une règle peut exiger avant un passage (lus par le serveur). */
export const REQUIRABLE = [
  { value: 'leadPhone', label: 'Téléphone' },
  { value: 'leadEmail', label: 'E-mail' },
  { value: 'annonceId', label: 'Annonce liée' },
  { value: 'completedAppointment', label: 'Rendez-vous réalisé' },
];

/**
 * Règles des dossiers de l'agence, par type de dossier : quels passages de statut sont permis et
 * qui peut les faire. On part toujours du workflow standard (mêmes statuts) ; un brouillon se publie
 * puis s'active ; l'agence peut revenir au standard. Le serveur refuse une activation qui laisserait
 * des dossiers ouverts dans un statut retiré.
 */
@Component({
  selector: 'app-workflow-rules',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective, WorkflowGraphComponent, TransitionRuleFormComponent, WorkflowPreviewComponent, PieceRulesComponent, EffortThresholdRuleComponent],
  template: `
    <div class="wr">
      <label class="ds-field wr-type">
        <span class="ds-field__label">Type de dossier</span>
        <select class="ds-field__input" [value]="caseType()" (change)="choose($any($event.target).value)">
          @for (c of caseTypes; track c.value) { <option [value]="c.value">{{ c.label }}</option> }
        </select>
      </label>

      @if (loading()) {
        <ds-skeleton variant="rect" height="80px"></ds-skeleton>
      } @else {
        <ds-card [pad]="true">
          @if (active(); as a) {
            <p class="wr-state"><ds-badge status="success" size="sm">Actives</ds-badge> Les règles de l’agence s’appliquent (version {{ a.version }}).</p>
            @if (confirmStandard()) {
              <div class="wr-row" role="group" aria-label="Confirmer le retour au standard">
                <span>Les dossiers suivront de nouveau les règles standard d’Atlas.</span>
                <ds-button appWriteAction variant="danger" size="sm" (dsClick)="backToStandard(a)">Oui, revenir au standard</ds-button>
                <ds-button variant="ghost" size="sm" (dsClick)="confirmStandard.set(false)">Non</ds-button>
              </div>
            } @else {
              <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirmStandard.set(true)">Revenir aux règles standard</ds-button>
            }
          } @else {
            <p class="wr-state">Les règles standard d’Atlas s’appliquent à ce type de dossier.</p>
          }

          @if (pending(); as p) {
            <div class="wr-version">
              @if (!p.isPublished) {
                <p><ds-badge status="draft" size="sm">Brouillon</ds-badge> Version {{ p.version }}, pas encore publiée.</p>
                <div class="wr-row">
                  @if (!editing()) {
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="edit(p)">Modifier le brouillon</ds-button>
                  }
                  <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="publish(p)">Publier</ds-button>
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="remove(p)">Supprimer le brouillon</ds-button>
                </div>
              } @else {
                <p><ds-badge status="info" size="sm">Publiée</ds-badge> Version {{ p.version }}, prête à remplacer les règles en cours.</p>
                <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="activate(p)">Activer pour l’agence</ds-button>
              }
            </div>
          } @else if (!editing()) {
            <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="customize()">Personnaliser les règles</ds-button>
          }
          @if (error()) { <p class="wr-error" role="alert">{{ error() }}</p> }
        </ds-card>
      }

      @if (editing(); as d) {
        <div class="wr-row" role="group" aria-label="Affichage des règles">
          <ds-button variant="ghost" size="sm" [attr.aria-pressed]="view() === 'graph'" (dsClick)="view.set('graph')">Graphe</ds-button>
          <ds-button variant="ghost" size="sm" [attr.aria-pressed]="view() === 'list'" (dsClick)="view.set('list')">Liste</ds-button>
          @if (dirty()) { <span class="wr-muted wr-inline">Changements non enregistrés</span> }
        </div>
      }
      @if (editing(); as d) {
        @if (view() === 'graph') {
          <ds-card [pad]="true">
            <h2 class="wr-h2">Graphe des règles</h2>
            <div class="wr-graph">
              <app-workflow-graph [definition]="d" [selected]="selectedState()" [selectedMove]="selectedMove()"
                (selectState)="pickState($event)" (selectMove)="pickMove($event)" (addMove)="addMove(d, $event.from, $event.to)" (moved)="touch()"></app-workflow-graph>
              <aside class="wr-panel" aria-label="Réglages">
                @if (selectedMove(); as t) {
                  <app-transition-rule-form [transition]="t" [fromName]="name(d, t.fromState)" [toName]="name(d, t.toState)"
                    (changed)="touch()" (remove)="removeMove(d, $event)"></app-transition-rule-form>
                } @else if (selectedStateObj(d); as st) {
                  <h3 class="wr-h3">{{ st.stateName }}</h3>
                  @if (!st.isFinal && (st.stage ?? 'OPEN') === 'OPEN') {
                    <p class="wr-muted">Passages depuis ce statut :</p>
                    <ul class="wr-out">
                      @for (t of outgoing(d, st.stateCode); track t.toState) {
                        <li><ds-button variant="ghost" size="sm" (dsClick)="pickMove(t)">→ {{ name(d, t.toState) }}</ds-button></li>
                      } @empty { <li class="wr-muted">Aucun.</li> }
                    </ul>
                    <ds-button appWriteAction variant="marine" size="sm" prefixIcon="plus" (dsClick)="graph()?.startLink(st)">Ajouter un passage</ds-button>
                    <label class="ds-field wr-to"><span class="ds-field__label">Ou choisir le statut d’arrivée</span>
                      <select class="ds-field__input" name="addTarget" (change)="addFromSelect(d, st.stateCode, $event)">
                        <option value="">—</option>
                        @for (to of missingTargets(d, st.stateCode); track to.stateCode) { <option [value]="to.stateCode">{{ to.stateName }}</option> }
                      </select></label>
                  } @else {
                    <p class="wr-muted">Statut de fin : aucun passage n’en part.</p>
                  }
                } @else {
                  <p class="wr-muted">Choisissez un statut ou une flèche pour la régler.</p>
                }
              </aside>
            </div>
            <div class="wr-row">
              <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="save(d)">Enregistrer le brouillon</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="close()">Fermer sans enregistrer</ds-button>
            </div>
          </ds-card>
        } @else {
        <ds-card [pad]="true">
          <h2 class="wr-h2">Passages permis</h2>
          <p class="wr-muted">Pour chaque statut, cochez les statuts vers lesquels un dossier peut passer. Les statuts eux-mêmes sont ceux d’Atlas.</p>
          @for (from of openStates(d); track from.stateCode) {
            <fieldset class="wr-fieldset">
              <legend>Depuis « {{ from.stateName }} »</legend>
              @for (to of d.statesJson; track to.stateCode) {
                @if (to.stateCode !== from.stateCode) {
                  <label class="wr-check">
                    <input type="checkbox" [checked]="!!move(d, from.stateCode, to.stateCode)"
                      [attr.aria-label]="from.stateName + ' → ' + to.stateName"
                      (change)="toggle(from, to)" />
                    {{ to.stateName }}
                  </label>
                }
              }
            </fieldset>
          }

          <h2 class="wr-h2">Qui peut faire chaque passage, et ce qu’il exige</h2>
          <ul class="wr-moves">
            @for (t of d.transitionsJson; track t.fromState + '>' + t.toState) {
              <li>
                <strong>{{ name(d, t.fromState) }} → {{ name(d, t.toState) }}</strong>
                <select class="ds-field__input wr-who" [attr.aria-label]="'Qui peut faire ' + name(d, t.fromState) + ' → ' + name(d, t.toState)"
                  [value]="isManagersOnly(t) ? 'MANAGERS' : 'ALL'" (change)="setWho(t, $any($event.target).value)">
                  <option value="ALL">Toute l’équipe</option>
                  <option value="MANAGERS">Managers et administrateur</option>
                </select>
                <span class="wr-req">
                  @for (f of requirable; track f.value) {
                    <label class="wr-check">
                      <input type="checkbox" [checked]="t.requiredFields.includes(f.value)"
                        [attr.aria-label]="f.label + ' exigé pour ' + name(d, t.fromState) + ' → ' + name(d, t.toState)"
                        (change)="toggleField(t, f.value)" /> {{ f.label }}
                    </label>
                  }
                </span>
              </li>
            }
          </ul>
          <div class="wr-row">
            <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="save(d)">Enregistrer le brouillon</ds-button>
            <ds-button variant="ghost" size="sm" (dsClick)="close()">Fermer sans enregistrer</ds-button>
          </div>
        </ds-card>
        }
        <ds-card [pad]="true">
          <app-workflow-preview [definition]="d" [dirty]="dirty()"></app-workflow-preview>
        </ds-card>
      }
      <app-piece-rules [caseType]="caseType()"></app-piece-rules>
      <app-effort-threshold-rule [caseType]="caseType()"></app-effort-threshold-rule>
    </div>
  `,
  styles: [`
    .wr { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .wr-type { max-width: 320px; }
    .wr-state { margin: 0 0 var(--ds-space-3); display: flex; align-items: center; gap: var(--ds-space-2); }
    .wr-version { margin-top: var(--ds-space-3); }
    .wr-version p { margin: 0 0 var(--ds-space-2); display: flex; align-items: center; gap: var(--ds-space-2); }
    .wr-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin-top: var(--ds-space-2); }
    .wr-error { margin: var(--ds-space-3) 0 0; color: var(--ds-error); }
    .wr-h2 { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-lg); }
    .wr-muted { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .wr-fieldset { border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-sm); padding: var(--ds-space-3); margin: 0 0 var(--ds-space-3); display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-4); }
    .wr-fieldset legend { font-weight: 600; padding: 0 var(--ds-space-1); }
    .wr-check { display: inline-flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .wr-moves { list-style: none; margin: 0 0 var(--ds-space-3); padding: 0; display: grid; gap: var(--ds-space-3); }
    .wr-moves li { display: grid; gap: var(--ds-space-2); padding-bottom: var(--ds-space-3); border-bottom: 1px solid var(--ds-divider); }
    .wr-who { max-width: 280px; }
    .wr-inline { margin: 0; }
    .wr-graph { display: grid; grid-template-columns: minmax(0, 1fr) 320px; gap: var(--ds-space-4); align-items: start; margin-bottom: var(--ds-space-3); }
    @media (max-width: 1024px) { .wr-graph { grid-template-columns: 1fr; } }
    .wr-panel { display: grid; gap: var(--ds-space-2); padding: var(--ds-space-3); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); }
    .wr-h3 { margin: 0; font-size: var(--ds-text-lg); }
    .wr-out { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-1); }
    .wr-to { margin-top: var(--ds-space-2); }
    .wr-req { display: flex; flex-wrap: wrap; gap: var(--ds-space-3); }
  `],
})
export class WorkflowRulesComponent {
  private readonly api = inject(WorkflowApiService);
  private readonly toasts = inject(DsToastService);

  readonly caseTypes = CASE_TYPES;
  readonly requirable = REQUIRABLE;
  readonly caseType = signal(CASE_TYPES[0].value);
  readonly versions = signal<WorkflowDefinition[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly editing = signal<WorkflowDefinition | null>(null);
  readonly confirmStandard = signal(false);
  readonly view = signal<'graph' | 'list'>('graph');
  readonly dirty = signal(false);
  readonly selectedState = signal<string | null>(null);
  readonly selectedMove = signal<WorkflowTransition | null>(null);
  readonly graph = viewChild(WorkflowGraphComponent);

  readonly active = computed(() => this.versions().find((v) => v.isActive) ?? null);
  /** Version la plus récente pas encore active (brouillon ou publiée). */
  readonly pending = computed(() =>
    [...this.versions()].filter((v) => !v.isActive && !(v.isPublished && this.isOlderThanActive(v)))
      .sort((a, b) => (b.version ?? 0) - (a.version ?? 0))[0] ?? null);

  constructor() { this.load(); }

  private isOlderThanActive(v: WorkflowDefinition): boolean {
    const a = this.active();
    return !!a && (v.version ?? 0) < (a.version ?? 0);
  }

  choose(caseType: string): void {
    this.caseType.set(caseType);
    this.editing.set(null);
    this.load();
  }

  private load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.listWorkflows(this.caseType(), undefined, undefined, 0, 50).subscribe({
      next: (page) => { this.versions.set((page.content ?? []).filter((v) => !v.isTemplate)); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  private replace(def: WorkflowDefinition): void {
    this.versions.update((all) => {
      const others = all.filter((v) => v.id !== def.id).map((v) => (def.isActive ? { ...v, isActive: false } : v));
      return [...others, def];
    });
  }

  name(d: WorkflowDefinition, code: string): string {
    return d.statesJson.find((s) => s.stateCode === code)?.stateName || code;
  }

  openStates(d: WorkflowDefinition): WorkflowState[] {
    return d.statesJson.filter((s) => !s.isFinal && (s.stage ?? 'OPEN') === 'OPEN');
  }

  move(d: WorkflowDefinition, from: string, to: string): WorkflowTransition | undefined {
    return d.transitionsJson.find((t) => t.fromState === from && t.toState === to);
  }

  isManagersOnly(t: WorkflowTransition): boolean {
    return t.allowedRoles.length > 0 && !t.allowedRoles.includes('AGENT') && !t.allowedRoles.includes('PRO');
  }

  customize(): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.draftFromStandard(this.caseType()).subscribe({
      next: (d) => { this.busy.set(false); this.replace(d); this.edit(d); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Le brouillon n’a pas pu être créé.')); },
    });
  }

  edit(d: WorkflowDefinition): void {
    this.editing.set(structuredClone(d));
    this.dirty.set(false);
    this.selectedState.set(null);
    this.selectedMove.set(null);
  }

  close(): void {
    this.editing.set(null);
    this.dirty.set(false);
  }

  /** Le brouillon a changé en place : on le signale pour réafficher et prévenir. */
  touch(): void {
    this.dirty.set(true);
    this.editing.update((d) => (d ? { ...d } : d));
  }

  pickState(code: string): void { this.selectedState.set(code); this.selectedMove.set(null); }
  pickMove(t: WorkflowTransition): void { this.selectedMove.set(t); this.selectedState.set(t.fromState); }

  selectedStateObj(d: WorkflowDefinition): WorkflowState | null {
    return d.statesJson.find((s) => s.stateCode === this.selectedState()) ?? null;
  }

  outgoing(d: WorkflowDefinition, code: string): WorkflowTransition[] {
    return d.transitionsJson.filter((t) => t.fromState === code);
  }

  missingTargets(d: WorkflowDefinition, code: string): WorkflowState[] {
    return d.statesJson.filter((s) => s.stateCode !== code && !this.move(d, code, s.stateCode));
  }

  addFromSelect(d: WorkflowDefinition, from: string, e: Event): void {
    const to = (e.target as HTMLSelectElement).value;
    if (to) this.addMove(d, from, to);
  }

  /** Nouveau passage : reprend ce qu'exigent déjà les passages vers ce statut (raison de perte…). */
  addMove(d: WorkflowDefinition, from: string, to: string): void {
    const fromState = d.statesJson.find((s) => s.stateCode === from);
    if (!fromState || fromState.isFinal || (fromState.stage ?? 'OPEN') !== 'OPEN') {
      this.toasts.error('Aucun passage ne peut partir d’un statut de fin.');
      return;
    }
    let t = this.move(d, from, to);
    if (!t) {
      const required = new Set(d.transitionsJson.filter((x) => x.toState === to).flatMap((x) => x.requiredFields));
      t = { fromState: from, toState: to, requiredFields: [...required], allowedRoles: [], isActive: true };
      d.transitionsJson = [...d.transitionsJson, t];
      this.touch();
    }
    this.pickMove(t);
  }

  removeMove(d: WorkflowDefinition, t: WorkflowTransition): void {
    d.transitionsJson = d.transitionsJson.filter((x) => x !== t);
    this.selectedMove.set(null);
    this.touch();
  }

  toggle(from: WorkflowState, to: WorkflowState): void {
    const d = this.editing();
    if (!d) return;
    const existing = this.move(d, from.stateCode, to.stateCode);
    if (existing) {
      d.transitionsJson = d.transitionsJson.filter((t) => t !== existing);
    } else {
      // Un nouveau passage reprend ce qu'exigent déjà les passages vers ce statut (raison de perte…).
      const required = new Set(d.transitionsJson.filter((t) => t.toState === to.stateCode).flatMap((t) => t.requiredFields));
      d.transitionsJson = [...d.transitionsJson, { fromState: from.stateCode, toState: to.stateCode, requiredFields: [...required], allowedRoles: [], isActive: true }];
    }
    this.touch();
  }

  setWho(t: WorkflowTransition, who: string): void {
    t.allowedRoles = who === 'MANAGERS' ? [...MANAGERS] : [];
    this.touch();
  }

  toggleField(t: WorkflowTransition, field: string): void {
    t.requiredFields = t.requiredFields.includes(field) ? t.requiredFields.filter((f) => f !== field) : [...t.requiredFields, field];
    this.touch();
  }

  save(d: WorkflowDefinition): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.updateWorkflow(d.id!, d).subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.replace(saved);
        const move = this.selectedMove();
        this.editing.set(structuredClone(saved));
        this.dirty.set(false);
        // La flèche choisie reste choisie (nouvel objet après enregistrement).
        this.selectedMove.set(move ? this.move(this.editing()!, move.fromState, move.toState) ?? null : null);
        this.toasts.success('Brouillon enregistré');
      },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Le brouillon n’a pas pu être enregistré.')); },
    });
  }

  publish(d: WorkflowDefinition): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.publishWorkflow(d.id!).subscribe({
      next: (p) => { this.busy.set(false); this.editing.set(null); this.replace(p); this.toasts.success('Règles publiées : activez-les pour qu’elles s’appliquent.'); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Publication refusée.')); },
    });
  }

  activate(d: WorkflowDefinition): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.activateWorkflow(d.id!).subscribe({
      next: (a) => { this.busy.set(false); this.replace(a); this.toasts.success('Les règles de l’agence s’appliquent désormais.'); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Activation refusée.')); },
    });
  }

  backToStandard(a: WorkflowDefinition): void {
    this.confirmStandard.set(false);
    this.api.backToStandard(a.id!).subscribe({
      next: (d) => { this.replace(d); this.toasts.success('Les règles standard s’appliquent de nouveau.'); },
      error: (err) => this.error.set(serverMessage(err, 'Retour au standard impossible.')),
    });
  }

  remove(d: WorkflowDefinition): void {
    this.api.deleteWorkflow(d.id!).subscribe({
      next: () => { this.versions.update((all) => all.filter((v) => v.id !== d.id)); this.editing.set(null); this.toasts.success('Brouillon supprimé'); },
      error: (err) => this.error.set(serverMessage(err, 'Suppression impossible.')),
    });
  }
}
