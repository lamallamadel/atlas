import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { DsButtonComponent } from '../../../design-system';
import { TransitionAction, WorkflowTransition } from '../../../services/workflow-api.service';
import { WriteActionDirective } from '../../../directives/write-action.directive';

export const MANAGER_ROLES = ['MANAGER', 'ADMIN', 'SUPER_ADMIN'];
/** Champs qu'une règle peut exiger avant un passage (lus par le serveur). */
export const REQUIRABLE_FIELDS = [
  { value: 'leadPhone', label: 'Téléphone' },
  { value: 'leadEmail', label: 'E-mail' },
  { value: 'annonceId', label: 'Annonce liée' },
  { value: 'completedAppointment', label: 'Rendez-vous réalisé' },
];

export function managersOnly(t: WorkflowTransition): boolean {
  return t.allowedRoles.length > 0 && !t.allowedRoles.includes('AGENT') && !t.allowedRoles.includes('PRO');
}

/**
 * Réglage d'un passage de statut : son nom, qui peut le faire, ce qu'il exige, et les actions
 * automatiques qui suivent (tâche pour l'agent, e-mail au client avec son accord).
 */
@Component({
  selector: 'app-transition-rule-form',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, WriteActionDirective],
  template: `
    @if (transition(); as t) {
      <section class="trf" [attr.aria-label]="'Passage ' + fromName() + ' → ' + toName()">
        <h3 class="trf-h3">{{ fromName() }} → {{ toName() }}</h3>
        <label class="ds-field"><span class="ds-field__label">Nom du passage (facultatif)</span>
          <input class="ds-field__input" name="moveLabel" maxlength="80" [value]="t.label ?? ''" (input)="set(t, 'label', val($event))" /></label>
        <label class="ds-field"><span class="ds-field__label">Qui peut le faire</span>
          <select class="ds-field__input" name="moveWho" [value]="managersOnly(t) ? 'MANAGERS' : 'ALL'" (change)="who(t, val($event))">
            <option value="ALL">Toute l’équipe</option>
            <option value="MANAGERS">Managers et administrateur</option>
          </select></label>
        <label class="trf-check"><input type="checkbox" name="moveApproval" [checked]="t.requiresApproval === true" (change)="approval(t, $event)" />
          Validation d’un manager avant le passage (les managers et l’administrateur passent directement)</label>
        <fieldset class="trf-fieldset">
          <legend>Exigé avant le passage</legend>
          @for (f of fields; track f.value) {
            <label class="trf-check"><input type="checkbox" [checked]="t.requiredFields.includes(f.value)" (change)="toggleField(t, f.value)" /> {{ f.label }}</label>
          }
        </fieldset>

        <h4 class="trf-h4">Ensuite, automatiquement</h4>
        @if (!(t.actionsJson ?? []).length) { <p class="trf-muted">Aucune action.</p> }
        <ol class="trf-actions">
          @for (a of t.actionsJson ?? []; track $index; let i = $index) {
            <li class="trf-action">
              @if (a.type === 'CREATE_TASK') {
                <fieldset class="trf-fieldset">
                  <legend>Tâche {{ i + 1 }}</legend>
                  <label class="ds-field"><span class="ds-field__label">Titre de la tâche</span>
                    <input class="ds-field__input" [name]="'taskTitle' + i" maxlength="200" [value]="a.title" (input)="setAction(t, i, 'title', val($event))" /></label>
                  <label class="ds-field"><span class="ds-field__label">À faire sous (jours)</span>
                    <input class="ds-field__input" [name]="'taskDue' + i" type="number" min="0" max="365" [value]="a.dueInDays" (input)="setAction(t, i, 'dueInDays', num(val($event)))" /></label>
                  <label class="ds-field"><span class="ds-field__label">Pour</span>
                    <select class="ds-field__input" [name]="'taskFor' + i" [value]="a.assignTo" (change)="setAction(t, i, 'assignTo', val($event))">
                      <option value="DOSSIER_AGENT">L’agent du dossier</option>
                      <option value="MOVER">La personne qui fait le passage</option>
                    </select></label>
                </fieldset>
              } @else {
                <fieldset class="trf-fieldset">
                  <legend>E-mail au client {{ i + 1 }}</legend>
                  <label class="ds-field"><span class="ds-field__label">Objet</span>
                    <input class="ds-field__input" [name]="'mailSubject' + i" maxlength="200" [value]="a.subject ?? ''" (input)="setAction(t, i, 'subject', val($event))" /></label>
                  <label class="ds-field"><span class="ds-field__label">Texte</span>
                    <textarea class="ds-field__input" [name]="'mailText' + i" rows="4" maxlength="2000" [attr.aria-describedby]="'mailHelp' + i" [value]="a.text" (input)="setAction(t, i, 'text', val($event))"></textarea></label>
                  <p class="trf-muted" [id]="'mailHelp' + i">{{ '{prenom}' }}, {{ '{nom}' }} et {{ '{agence}' }} sont remplacés. Envoyé seulement si le client a accepté d’être suivi par e-mail.</p>
                </fieldset>
              }
              <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="removeAction(t, i)">Retirer cette action</ds-button>
            </li>
          }
        </ol>
        <div class="trf-row">
          <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="plus" (dsClick)="addTask(t)">Ajouter une tâche</ds-button>
          <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="plus" (dsClick)="addEmail(t)">Ajouter un e-mail au client</ds-button>
        </div>

        <div class="trf-row trf-danger">
          @if (confirmDelete()) {
            <span>Retirer ce passage du brouillon ?</span>
            <ds-button appWriteAction variant="danger" size="sm" (dsClick)="confirmDelete.set(false); remove.emit(t)">Oui, retirer le passage</ds-button>
            <ds-button variant="ghost" size="sm" (dsClick)="confirmDelete.set(false)">Non</ds-button>
          } @else {
            <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirmDelete.set(true)">Retirer ce passage</ds-button>
          }
        </div>
      </section>
    }
  `,
  styles: [`
    .trf { display: grid; gap: var(--ds-space-3); }
    .trf-h3 { margin: 0; font-size: var(--ds-text-lg); }
    .trf-h4 { margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-base); }
    .trf-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .trf-fieldset { border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-sm); padding: var(--ds-space-3); margin: 0; display: grid; gap: var(--ds-space-2); }
    .trf-fieldset legend { font-weight: 600; padding: 0 var(--ds-space-1); }
    .trf-check { display: inline-flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .trf-actions { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
    .trf-action { display: grid; gap: var(--ds-space-2); justify-items: start; }
    .trf-action .trf-fieldset { width: 100%; box-sizing: border-box; }
    .trf-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .trf-danger { padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-divider); }
  `],
})
export class TransitionRuleFormComponent {
  readonly transition = input<WorkflowTransition | null>(null);
  readonly fromName = input('');
  readonly toName = input('');
  readonly changed = output<void>();
  readonly remove = output<WorkflowTransition>();
  readonly confirmDelete = signal(false);

  readonly fields = REQUIRABLE_FIELDS;
  readonly managersOnly = managersOnly;

  val(e: Event): string { return (e.target as HTMLInputElement).value; }
  num(v: string): number { const n = Number(v); return Number.isFinite(n) ? Math.round(n) : 0; }

  set(t: WorkflowTransition, key: 'label', value: string): void {
    t[key] = value.trim() ? value : undefined;
    this.changed.emit();
  }

  who(t: WorkflowTransition, v: string): void {
    t.allowedRoles = v === 'MANAGERS' ? [...MANAGER_ROLES] : [];
    this.changed.emit();
  }

  approval(t: WorkflowTransition, e: Event): void {
    t.requiresApproval = (e.target as HTMLInputElement).checked || undefined;
    this.changed.emit();
  }

  toggleField(t: WorkflowTransition, f: string): void {
    t.requiredFields = t.requiredFields.includes(f) ? t.requiredFields.filter((x) => x !== f) : [...t.requiredFields, f];
    this.changed.emit();
  }

  setAction(t: WorkflowTransition, i: number, key: string, value: unknown): void {
    const list = [...(t.actionsJson ?? [])];
    list[i] = { ...list[i], [key]: value } as TransitionAction;
    t.actionsJson = list;
    this.changed.emit();
  }

  addTask(t: WorkflowTransition): void {
    t.actionsJson = [...(t.actionsJson ?? []), { type: 'CREATE_TASK', title: '', dueInDays: 1, assignTo: 'DOSSIER_AGENT' }];
    this.changed.emit();
  }

  addEmail(t: WorkflowTransition): void {
    t.actionsJson = [...(t.actionsJson ?? []), { type: 'SEND_EMAIL', subject: '', text: 'Bonjour {prenom},\n\n\n{agence}' }];
    this.changed.emit();
  }

  removeAction(t: WorkflowTransition, i: number): void {
    t.actionsJson = (t.actionsJson ?? []).filter((_, j) => j !== i);
    this.changed.emit();
  }
}
