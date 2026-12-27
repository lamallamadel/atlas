import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnInit, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsSelectComponent, DsSelectOption, DsToastService } from '../../design-system';
import { DossierApiService } from '../../services/dossier-api.service';
import { TeamApiService, TeamMember, canFollowDossiers } from '../../services/team-api.service';

const UNASSIGNED = '__none__';

/**
 * Barre d'attribution groupée de la liste des dossiers (manager, admin) : les dossiers cochés
 * passent à un agent, ou reviennent « à attribuer ».
 */
@Component({
  selector: 'app-dossier-bulk-assign',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsSelectComponent],
  template: `
    <div class="dba" role="region" aria-label="Attribution groupée">
      <p class="dba__count" aria-live="polite">{{ ids.length }} dossier{{ ids.length > 1 ? 's' : '' }} sélectionné{{ ids.length > 1 ? 's' : '' }}</p>
      <ds-select class="dba__select" label="Attribuer à" placeholder="Choisir un agent" [options]="options()"
        [(ngModel)]="target" [disabled]="busy()"></ds-select>
      <ds-button variant="marine" size="md" [disabled]="busy() || !target" [loading]="busy()" (dsClick)="assign()">Attribuer</ds-button>
      <ds-button variant="ghost" size="md" [disabled]="busy()" (dsClick)="clear.emit()">Annuler la sélection</ds-button>
    </div>
  `,
  styles: [`
    .dba { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); padding: var(--ds-space-3) var(--ds-space-4);
      border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface-2); }
    .dba__count { margin: 0 auto 0 0; align-self: center; font-weight: 600; color: var(--ds-text); }
    .dba__select { min-width: 220px; }
  `],
})
export class DossierBulkAssignComponent implements OnInit {
  private readonly api = inject(DossierApiService);
  private readonly team = inject(TeamApiService);
  private readonly toast = inject(DsToastService);

  @Input({ required: true }) ids: number[] = [];
  /** Attribution faite : la liste se recharge et la sélection se vide. */
  @Output() done = new EventEmitter<void>();
  // eslint-disable-next-line @angular-eslint/no-output-native
  @Output() clear = new EventEmitter<void>();

  readonly members = signal<TeamMember[]>([]);
  readonly busy = signal(false);
  target = '';

  readonly options = computed<DsSelectOption[]>(() => [
    { value: UNASSIGNED, label: 'À attribuer' },
    ...this.members().map(m => ({ value: m.userId, label: m.name })),
  ]);

  ngOnInit(): void {
    this.team.members().subscribe({ next: m => this.members.set(m.filter(canFollowDossiers)), error: () => this.members.set([]) });
  }

  assign(): void {
    const userId = this.target === UNASSIGNED ? null : this.target;
    const name = userId ? this.members().find(m => m.userId === userId)?.name ?? userId : null;
    this.busy.set(true);
    this.api.bulkReassign(this.ids, userId).subscribe({
      next: r => {
        this.busy.set(false);
        const ok = r.successCount;
        if (r.failureCount) {
          this.toast.error(`${ok} dossier${ok > 1 ? 's' : ''} attribué${ok > 1 ? 's' : ''}, ${r.failureCount} refusé${r.failureCount > 1 ? 's' : ''}.`);
        } else {
          this.toast.success(name
            ? `${ok} dossier${ok > 1 ? 's' : ''} attribué${ok > 1 ? 's' : ''} à ${name}.`
            : `${ok} dossier${ok > 1 ? 's' : ''} remis à attribuer.`);
        }
        this.target = '';
        this.done.emit();
      },
      error: () => {
        this.busy.set(false);
        this.toast.error("L'attribution a échoué. Réessayez.");
      },
    });
  }
}
