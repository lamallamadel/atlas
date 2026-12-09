import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnChanges, Output, SimpleChanges, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsTextareaComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { ClauseSuggestion, ClosingApiService, CompromisClause } from '../../services/closing-api.service';

/** Une clause en cours d'édition (l'identifiant sert au suivi de la liste). */
interface Row extends CompromisClause {
  key: number;
  /** Nombres de la proposition IA absents des points (avertissement tant qu'elle n'est pas relue). */
  unsupported: string[];
}

/**
 * Conditions particulières du compromis : l'agent écrit les points convenus, l'IA les met en forme
 * en clauses sans rien ajouter (tout nombre qui n'était pas dans les points est signalé), l'agent
 * relit, corrige et enregistre. Le projet de compromis reprend les clauses enregistrées.
 */
@Component({
  selector: 'app-compromis-clauses',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsTextareaComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <h2 class="cc-title" id="cc-title">Conditions particulières</h2>
      <p class="cc-hint">Ce que les parties ont convenu en plus des conditions suspensives : équipements laissés, date de libération des lieux, travaux à la charge du vendeur… Les clauses enregistrées entrent dans le projet de compromis.</p>

      @if (loading()) {
        <p class="cc-muted">Chargement…</p>
      } @else {
        <div class="cc-ai">
          <ds-textarea
            label="Points convenus entre les parties"
            placeholder="Un point par ligne, par exemple : cuisine équipée laissée ; départ du vendeur sous 2 mois"
            [rows]="4"
            [maxLength]="4000"
            [(ngModel)]="points"
            name="points"
          ></ds-textarea>
          @if (aiAvailable()) {
            <div class="cc-actions">
              <ds-button appWriteAction variant="marine" [loading]="suggesting()" [disabled]="!points.trim()" (dsClick)="suggest()">Rédiger les clauses avec l’IA</ds-button>
              <span class="cc-muted">L’IA met vos points en forme. Elle ne doit rien ajouter : tout nombre absent de vos points est signalé.</span>
            </div>
          } @else {
            <p class="cc-muted" role="note">La rédaction par l’IA n’est pas configurée pour cette plateforme : écrivez les clauses vous-même ci-dessous.</p>
          }
          @if (aiError()) { <p class="cc-issue" role="alert">{{ aiError() }}</p> }
        </div>

        @if (suggestions().length) {
          <section class="cc-suggest" aria-labelledby="cc-suggest-title">
            <h3 class="cc-subtitle" id="cc-suggest-title">Propositions de l’IA ({{ suggestions().length }})</h3>
            <p class="cc-muted">Relisez chaque proposition avant de la garder.</p>
            <ul class="cc-list">
              @for (s of suggestions(); track $index) {
                <li class="cc-item">
                  <p class="cc-text">{{ s.text }}</p>
                  @if (s.unsupportedNumbers.length) {
                    <p class="cc-warning" role="note">À vérifier : {{ s.unsupportedNumbers.join(', ') }} ne figure pas dans vos points.</p>
                  }
                  <div class="cc-actions">
                    <ds-button size="sm" variant="ghost" (dsClick)="keep(s, $index)">Garder</ds-button>
                    <ds-button size="sm" variant="ghost" (dsClick)="dismiss($index)">Écarter</ds-button>
                  </div>
                </li>
              }
            </ul>
          </section>
        }

        <section aria-labelledby="cc-list-title">
          <h3 class="cc-subtitle" id="cc-list-title">Clauses du compromis</h3>
          @if (!rows().length) {
            <p class="cc-muted">Aucune clause particulière pour l’instant.</p>
          }
          <ol class="cc-list">
            @for (r of rows(); track r.key; let i = $index) {
              <li class="cc-item">
                <div class="cc-row-head">
                  <span class="cc-num">Clause {{ i + 1 }}</span>
                  @if (r.aiDrafted) { <ds-badge status="info">Rédigée par l’IA, relue</ds-badge> }
                </div>
                <ds-textarea
                  [label]="'Texte de la clause ' + (i + 1)"
                  [rows]="3"
                  [maxLength]="1500"
                  [ngModel]="r.text"
                  (ngModelChange)="edit(r, $event)"
                  [name]="'clause-' + r.key"
                ></ds-textarea>
                @if (r.unsupported.length) {
                  <p class="cc-warning" role="note">À vérifier : {{ r.unsupported.join(', ') }} ne figure pas dans vos points.</p>
                }
                <div class="cc-actions">
                  <ds-button size="sm" variant="ghost" [disabled]="i === 0" (dsClick)="move(i, -1)">Monter</ds-button>
                  <ds-button size="sm" variant="ghost" [disabled]="i === rows().length - 1" (dsClick)="move(i, 1)">Descendre</ds-button>
                  <ds-button size="sm" variant="ghost" (dsClick)="remove(i)">Retirer</ds-button>
                </div>
              </li>
            }
          </ol>
          <div class="cc-actions">
            <ds-button variant="ghost" [disabled]="rows().length >= 20" (dsClick)="addEmpty()">Ajouter une clause</ds-button>
            <ds-button appWriteAction variant="marine" [loading]="saving()" [disabled]="!dirty()" (dsClick)="save()">Enregistrer les clauses</ds-button>
            @if (dirty()) { <span class="cc-muted" role="status">Modifications non enregistrées.</span> }
          </div>
        </section>
      }
    </ds-card>
  `,
  styles: [`
    :host { display: block; }
    .cc-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .cc-subtitle { margin: var(--ds-space-4) 0 var(--ds-space-2); font-size: var(--ds-text-base); color: var(--ds-text); }
    .cc-hint { margin: var(--ds-space-1) 0 var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); line-height: 1.5; }
    .cc-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cc-issue { margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-sm); color: var(--ds-error); }
    .cc-ai { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .cc-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .cc-list { list-style: none; margin: 0 0 var(--ds-space-3); padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .cc-item { padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .cc-suggest .cc-item { background: var(--ds-surface); }
    .cc-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); line-height: 1.6; }
    .cc-warning { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .cc-row-head { display: flex; gap: var(--ds-space-2); align-items: center; }
    .cc-num { font-weight: 600; font-size: var(--ds-text-sm); color: var(--ds-text); }
  `],
})
export class CompromisClausesComponent implements OnChanges {
  @Input({ required: true }) dossierId!: number;
  /** Clauses enregistrées : la fiche rafraîchit l'aperçu du projet. */
  @Output() saved = new EventEmitter<void>();

  private readonly api = inject(ClosingApiService);
  private readonly toast = inject(DsToastService);
  private nextKey = 1;

  readonly loading = signal(true);
  readonly aiAvailable = signal(false);
  readonly suggesting = signal(false);
  readonly saving = signal(false);
  readonly dirty = signal(false);
  readonly aiError = signal<string | null>(null);
  readonly suggestions = signal<ClauseSuggestion[]>([]);
  readonly rows = signal<Row[]>([]);
  points = '';

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['dossierId'] && this.dossierId) this.load();
  }

  suggest(): void {
    this.suggesting.set(true);
    this.aiError.set(null);
    this.api.suggestClauses(this.dossierId, this.points.trim()).subscribe({
      next: r => { this.suggestions.set(r.suggestions); this.suggesting.set(false); },
      error: (e: HttpErrorResponse) => {
        this.suggesting.set(false);
        this.aiError.set(e.status === 503
          ? 'L’IA n’a pas pu rédiger les clauses. Réessayez dans un instant ou écrivez-les vous-même.'
          : e.status === 400 ? 'Écrivez d’abord les points convenus (4 000 caractères au plus).'
          : 'Rédaction impossible pour le moment.');
      },
    });
  }

  keep(s: ClauseSuggestion, index: number): void {
    this.rows.update(list => [...list, { key: this.nextKey++, text: s.text, aiDrafted: true, unsupported: s.unsupportedNumbers }]);
    this.dismiss(index);
    this.dirty.set(true);
  }

  dismiss(index: number): void {
    this.suggestions.update(list => list.filter((_, i) => i !== index));
  }

  edit(r: Row, text: string): void {
    this.rows.update(list => list.map(x => x.key === r.key ? { ...x, text } : x));
    this.dirty.set(true);
  }

  move(index: number, delta: number): void {
    this.rows.update(list => {
      const next = [...list];
      const [r] = next.splice(index, 1);
      next.splice(index + delta, 0, r);
      return next;
    });
    this.dirty.set(true);
  }

  remove(index: number): void {
    this.rows.update(list => list.filter((_, i) => i !== index));
    this.dirty.set(true);
  }

  addEmpty(): void {
    this.rows.update(list => [...list, { key: this.nextKey++, text: '', aiDrafted: false, unsupported: [] }]);
    this.dirty.set(true);
  }

  save(): void {
    const clauses = this.rows().filter(r => r.text.trim()).map(r => ({ text: r.text.trim(), aiDrafted: r.aiDrafted }));
    this.saving.set(true);
    this.api.saveClauses(this.dossierId, clauses).subscribe({
      next: r => {
        this.apply(r.clauses);
        this.saving.set(false);
        this.dirty.set(false);
        this.toast.success(r.clauses.length ? 'Clauses enregistrées : elles entrent dans le projet de compromis.' : 'Conditions particulières retirées du projet.');
        this.saved.emit();
      },
      error: () => this.saving.set(false),
    });
  }

  private load(): void {
    this.loading.set(true);
    this.api.clauses(this.dossierId).subscribe({
      next: r => { this.apply(r.clauses); this.aiAvailable.set(r.aiAvailable); this.loading.set(false); },
      error: () => { this.loading.set(false); },
    });
  }

  private apply(clauses: CompromisClause[]): void {
    this.rows.set(clauses.map(c => ({ ...c, key: this.nextKey++, unsupported: [] })));
  }
}
