import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { DsBadgeComponent, DsButtonComponent } from '../../../design-system';
import { SimulatedMove, WorkflowApiService, WorkflowDefinition } from '../../../services/workflow-api.service';
import { serverMessage } from '../../../components/annonce-publication-panel.component';

/** Ce qu'on peut cocher comme « déjà sur le dossier » pour l'essai. */
export const TEST_FACTS = [
  { value: 'leadPhone', label: 'Téléphone du client' },
  { value: 'leadEmail', label: 'E-mail du client' },
  { value: 'annonceId', label: 'Annonce liée' },
  { value: 'appointment', label: 'Rendez-vous planifié' },
  { value: 'completedAppointment', label: 'Rendez-vous réalisé' },
  { value: 'lossReason', label: 'Raison de la perte' },
  { value: 'wonReason', label: 'Raison du gain' },
];
export const TEST_ROLES = [
  { value: 'AGENT', label: 'Agent' },
  { value: 'MANAGER', label: 'Manager' },
  { value: 'ADMIN', label: 'Administrateur' },
];

/**
 * « Tester les règles » : pour un dossier dans un statut, avec un rôle et ce qui est déjà
 * renseigné, le serveur dit quels passages du brouillon enregistré sont permis, pourquoi les
 * autres sont bloqués, et quelles actions suivraient.
 */
@Component({
  selector: 'app-workflow-preview',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsButtonComponent],
  template: `
    <section class="wp" aria-labelledby="wp-title">
      <h2 id="wp-title" class="wp-h2">Tester les règles</h2>
      <div class="wp-grid">
        <label class="ds-field"><span class="ds-field__label">Dossier au statut</span>
          <select class="ds-field__input" name="testState" [value]="state()" (change)="chosenState.set(val($event)); moves.set(null)">
            @for (s of openStates(); track s.stateCode) { <option [value]="s.stateCode">{{ s.stateName }}</option> }
          </select></label>
        <label class="ds-field"><span class="ds-field__label">Passage fait par</span>
          <select class="ds-field__input" name="testRole" [value]="role()" (change)="role.set(val($event)); moves.set(null)">
            @for (r of roles; track r.value) { <option [value]="r.value">{{ r.label }}</option> }
          </select></label>
      </div>
      <fieldset class="wp-facts">
        <legend>Déjà renseigné sur le dossier</legend>
        @for (f of facts; track f.value) {
          <label class="wp-check"><input type="checkbox" [checked]="filled().has(f.value)" (change)="toggle(f.value)" /> {{ f.label }}</label>
        }
      </fieldset>
      @if (dirty()) {
        <p class="wp-muted" role="status">Enregistrez le brouillon pour tester vos derniers changements.</p>
      }
      <div>
        <ds-button variant="copper" size="sm" [loading]="busy()" [disabled]="dirty() || !definition().id" (dsClick)="run()">Tester</ds-button>
      </div>
      @if (error()) { <p class="wp-error" role="alert">{{ error() }}</p> }
      @if (moves(); as list) {
        <ul class="wp-moves" aria-label="Résultat de l’essai" aria-live="polite">
          @for (m of list; track m.toState) {
            <li>
              <ds-badge [status]="m.allowed ? 'success' : 'error'" size="sm">{{ m.allowed ? 'Permis' : 'Bloqué' }}</ds-badge>
              <strong>→ {{ m.toName }}</strong>
              @for (r of m.reasons; track r) { <span class="wp-reason">{{ r }}</span> }
              @if (m.allowed && m.needsApproval) { <span class="wp-reason">Après validation d’un manager.</span> }
              @if (m.allowed && m.actions.length) {
                <span class="wp-actions">Ensuite : {{ m.actions.join(' ; ') }}</span>
              }
            </li>
          } @empty {
            <li>Aucun passage depuis ce statut.</li>
          }
        </ul>
      }
    </section>
  `,
  styles: [`
    .wp { display: grid; gap: var(--ds-space-3); }
    .wp-h2 { margin: 0; font-size: var(--ds-text-lg); }
    .wp-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); }
    .wp-facts { border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-sm); padding: var(--ds-space-3); margin: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-4); }
    .wp-facts legend { font-weight: 600; padding: 0 var(--ds-space-1); }
    .wp-check { display: inline-flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .wp-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .wp-error { margin: 0; color: var(--ds-error); }
    .wp-moves { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-2); }
    .wp-moves li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); padding: var(--ds-space-2) 0; border-bottom: 1px solid var(--ds-divider); }
    .wp-reason, .wp-actions { font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
  `],
})
export class WorkflowPreviewComponent {
  private readonly api = inject(WorkflowApiService);
  readonly definition = input.required<WorkflowDefinition>();
  /** Le brouillon affiché a des changements pas encore enregistrés. */
  readonly dirty = input(false);

  readonly facts = TEST_FACTS;
  readonly roles = TEST_ROLES;
  readonly openStates = computed(() => this.definition().statesJson.filter((s) => !s.isFinal && (s.stage ?? 'OPEN') === 'OPEN'));
  readonly chosenState = signal<string | null>(null);
  readonly state = computed(() => this.chosenState() ?? this.definition().initialState ?? this.openStates()[0]?.stateCode ?? '');
  readonly role = signal('AGENT');
  readonly filled = signal(new Set<string>(['leadPhone']));
  readonly moves = signal<SimulatedMove[] | null>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  val(e: Event): string { return (e.target as HTMLSelectElement).value; }

  toggle(f: string): void {
    this.filled.update((s) => { const n = new Set(s); if (n.has(f)) n.delete(f); else n.add(f); return n; });
    this.moves.set(null);
  }

  run(): void {
    const id = this.definition().id;
    if (!id) return;
    this.busy.set(true);
    this.error.set(null);
    const testDataJson: Record<string, boolean> = {};
    this.filled().forEach((f) => (testDataJson[f] = true));
    this.api.runSimulation({ workflowDefinitionId: id, simulationName: 'Essai depuis l’éditeur', currentState: this.state(), role: this.role(), testDataJson })
      .subscribe({
        next: (r) => { this.busy.set(false); this.moves.set((r.resultJson?.moves ?? []) as SimulatedMove[]); },
        error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'L’essai n’a pas pu être fait.')); },
      });
  }
}
