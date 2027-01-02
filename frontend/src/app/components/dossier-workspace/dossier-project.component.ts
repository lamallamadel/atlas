import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { DsButtonComponent, DsCardComponent, DsDialogService, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { DossierMatchingApiService, DossierSearchCriteria } from '../../services/dossier-matching-api.service';
import { DossierCriteriaDialogComponent } from './dossier-criteria-dialog.component';
import { projectSummary } from './dossier-criteria-form.component';

/** « Son projet » : ce que cherche le client, en quelques lignes. « Modifier » ouvre les critères. */
@Component({
  selector: 'app-dossier-project',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section aria-labelledby="pj-title">
        <div class="pj-head">
          <h2 class="pj-title" id="pj-title">Son projet</h2>
          @if (lines().length) {
            <ds-button appWriteAction variant="ghost" size="sm" ariaLabel="Modifier le projet" (dsClick)="edit()">Modifier</ds-button>
          }
        </div>
        @if (loading()) {
          <ds-skeleton variant="rect" width="100%" height="96px"></ds-skeleton>
        } @else if (failed()) {
          <p class="pj-muted" role="alert">Le projet n’a pas pu être chargé.</p>
        } @else if (lines().length) {
          <dl class="pj-list">
            @for (l of lines(); track l.label) { <div><dt>{{ l.label }}</dt><dd>{{ l.value }}</dd></div> }
          </dl>
        } @else {
          <p class="pj-muted">Que cherche-t-il ? Budget, type de bien, quartiers : Atlas en tire les biens à proposer.</p>
          <ds-button appWriteAction variant="marine" size="sm" (dsClick)="edit()">Décrire son projet</ds-button>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    .pj-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 32px; margin-bottom: 8px; }
    .pj-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .pj-list { display: flex; flex-direction: column; gap: 10px; margin: 0; }
    dt { font-size: 12px; color: var(--ds-text-muted); }
    dd { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.4; color: var(--ds-text); overflow-wrap: anywhere; }
    .pj-muted { margin: 0 0 12px; font-size: 14px; line-height: 1.5; color: var(--ds-text-muted); }
  `],
})
export class DossierProjectComponent {
  readonly dossierId = input.required<number>();
  /** Type du dossier : le préciser change les critères et les biens, donc le projet est relu. */
  readonly caseType = input<string | null>(null);
  /** Critères lus ou enregistrés (null : aucun) : la colonne des biens s'en sert. */
  readonly criteriaChange = output<DossierSearchCriteria | null>();

  private readonly api = inject(DossierMatchingApiService);
  private readonly dialogs = inject(DsDialogService);

  readonly criteria = signal<DossierSearchCriteria | null>(null);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly lines = computed(() => { const c = this.criteria(); return c ? projectSummary(c) : []; });

  constructor() {
    effect(() => {
      const id = this.dossierId();
      this.caseType();
      this.loading.set(true);
      this.api.getCriteria(id).subscribe({
        next: c => { this.loading.set(false); this.failed.set(false); this.set(c); },
        error: () => { this.loading.set(false); this.failed.set(true); },
      });
    });
  }

  edit(): void {
    this.dialogs
      .open<DossierSearchCriteria>(DossierCriteriaDialogComponent, { width: '760px', data: { dossierId: this.dossierId() } })
      .closed.subscribe(saved => { if (saved) this.set(saved); });
  }

  private set(c: DossierSearchCriteria | null): void {
    this.criteria.set(c);
    this.criteriaChange.emit(c);
  }
}
