import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { DossierPieceApiService, PieceTypeRules } from '../../services/dossier-piece-api.service';
import { serverText } from '../../utils/server-text';

export const MAX_PIECES = 20;
export const MAX_PIECE_LABEL = 120;

interface Row { key: number; code: string | null; label: string; }

/**
 * Pièces attendues d'un type de dossier, réglées par l'agence (SF-03 EX-CRM-063) : renommer,
 * ajouter, retirer, ordonner, ou revenir au modèle d'Atlas. La liste vaut pour tous les dossiers
 * du type, déjà ouverts compris ; retirer une pièce n'efface ni document ni mention.
 */
@Component({
  selector: 'app-piece-rules',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true">
        <h2 class="pr-h2">Pièces attendues</h2>
        <p class="pr-muted" role="alert">Les pièces attendues n’ont pas pu être chargées.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
      </ds-card>
    } @else if (!all()) {
      <ds-skeleton variant="rect" height="120px"></ds-skeleton>
    } @else if (current(); as r) {
      <ds-card [pad]="true">
        <h2 class="pr-h2">Pièces attendues</h2>
        <p class="pr-muted">Ce que l’agence demande pour un dossier de ce type. La fiche montre ce qui est reçu ; une pièce manquante ne bloque aucune étape.</p>
        @if (rows(); as list) {
          <ol class="pr-edit">
            @for (row of list; track row.key; let i = $index) {
              <li class="pr-row">
                <input class="ds-field__input pr-input" type="text" [value]="row.label" [attr.maxlength]="maxLabel"
                  [attr.aria-label]="'Nom de la pièce ' + (i + 1)" (input)="rename(row.key, $any($event.target).value)" />
                <ds-button variant="icon" size="sm" [disabled]="i === 0" [ariaLabel]="'Monter : ' + name(row, i)" (dsClick)="move(i, -1)"><ds-icon name="chevron-up" [size]="16"></ds-icon></ds-button>
                <ds-button variant="icon" size="sm" [disabled]="i === list.length - 1" [ariaLabel]="'Descendre : ' + name(row, i)" (dsClick)="move(i, 1)"><ds-icon name="chevron-down" [size]="16"></ds-icon></ds-button>
                <ds-button variant="icon" size="sm" [disabled]="list.length === 1" [ariaLabel]="'Retirer de la liste : ' + name(row, i)" (dsClick)="remove(row.key)"><ds-icon name="trash" [size]="16"></ds-icon></ds-button>
              </li>
            }
          </ol>
          <div class="pr-actions">
            <ds-button variant="ghost" size="sm" prefixIcon="plus" [disabled]="list.length >= maxPieces" (dsClick)="add()">Ajouter une pièce</ds-button>
          </div>
          <p class="pr-muted">Retirer une pièce de la liste n’efface aucun document. La liste s’applique à tous les dossiers de ce type, y compris ceux déjà ouverts.</p>
          @if (error()) { <p class="pr-error" role="alert">{{ error() }}</p> }
          <div class="pr-actions">
            <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="save(r)">Enregistrer la liste</ds-button>
            <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="cancel()">Annuler</ds-button>
          </div>
        } @else {
          <p class="pr-state">
            @if (r.custom) { <ds-badge status="success" size="sm">Liste de l’agence</ds-badge> } @else { <ds-badge status="neutral" size="sm">Modèle d’Atlas</ds-badge> }
            {{ r.pieces.length }} {{ r.pieces.length > 1 ? 'pièces attendues' : 'pièce attendue' }}
          </p>
          <ol class="pr-list">
            @for (p of r.pieces; track p.code) { <li>{{ p.label }}</li> }
          </ol>
          @if (error()) { <p class="pr-error" role="alert">{{ error() }}</p> }
          @if (confirmReset()) {
            <div class="pr-actions" role="group" aria-label="Confirmer le retour au modèle d’Atlas">
              <span>Les dossiers de ce type attendront de nouveau les pièces du modèle d’Atlas. Aucun document n’est effacé.</span>
              <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="reset(r)">Oui, revenir au modèle</ds-button>
              <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="confirmReset.set(false)">Non</ds-button>
            </div>
          } @else {
            <div class="pr-actions">
              <ds-button appWriteAction variant="marine" size="sm" (dsClick)="edit(r)">Modifier la liste</ds-button>
              @if (r.custom) { <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirmReset.set(true)">Revenir au modèle d’Atlas</ds-button> }
            </div>
          }
        }
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; }
    .pr-h2 { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-lg); }
    .pr-muted { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); font-size: var(--ds-text-sm); line-height: 1.5; }
    .pr-state { margin: 0 0 var(--ds-space-2); display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .pr-list { margin: 0 0 var(--ds-space-3); padding-inline-start: var(--ds-space-5); display: grid; gap: var(--ds-space-1); }
    .pr-edit { list-style: none; margin: 0 0 var(--ds-space-2); padding: 0; display: grid; gap: var(--ds-space-2); }
    /* Écran étroit : le nom garde toute la largeur, ses boutons passent dessous. */
    .pr-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-1); min-width: 0; }
    .pr-input { flex: 1 1 220px; min-width: 0; max-width: 420px; }
    .pr-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin-bottom: var(--ds-space-2); }
    .pr-error { margin: 0 0 var(--ds-space-2); color: var(--ds-error); }
  `],
})
export class PieceRulesComponent {
  private readonly api = inject(DossierPieceApiService);
  private readonly toast = inject(DsToastService);
  private nextKey = 0;

  /** Type choisi sur l'écran des règles. Un type sans pièce attendue (Prospect) n'affiche rien. */
  readonly caseType = input.required<string>();

  readonly maxPieces = MAX_PIECES;
  readonly maxLabel = MAX_PIECE_LABEL;
  /** Absent pendant la lecture. */
  readonly all = signal<PieceTypeRules[] | null>(null);
  readonly failed = signal(false);
  readonly current = computed(() => this.all()?.find(r => r.caseType === this.caseType()) ?? null);
  /** Liste en cours de modification ; absente en lecture. */
  readonly rows = signal<Row[] | null>(null);
  readonly confirmReset = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');

  constructor() {
    this.load();
    // Changer de type referme une modification en cours : elle portait sur l'autre type.
    effect(() => {
      this.caseType();
      this.rows.set(null);
      this.confirmReset.set(false);
      this.error.set('');
    });
  }

  load(): void {
    this.failed.set(false);
    this.api.rules().subscribe({
      next: list => this.all.set(list),
      error: () => this.failed.set(true),
    });
  }

  /** Nom lu par les boutons d'une ligne : le libellé, ou son rang tant qu'il est vide. */
  name(row: Row, index: number): string {
    return row.label.trim() || `pièce ${index + 1}`;
  }

  edit(r: PieceTypeRules): void {
    this.error.set('');
    this.rows.set(r.pieces.map(p => ({ key: ++this.nextKey, code: p.code, label: p.label })));
  }

  cancel(): void {
    this.rows.set(null);
    this.error.set('');
  }

  rename(key: number, label: string): void {
    this.rows.update(list => list?.map(r => r.key === key ? { ...r, label } : r) ?? null);
  }

  add(): void {
    this.rows.update(list => list && list.length < MAX_PIECES ? [...list, { key: ++this.nextKey, code: null, label: '' }] : list);
  }

  remove(key: number): void {
    this.rows.update(list => list && list.length > 1 ? list.filter(r => r.key !== key) : list);
  }

  move(index: number, step: -1 | 1): void {
    this.rows.update(list => {
      const to = index + step;
      if (!list || to < 0 || to >= list.length) return list;
      const next = [...list];
      [next[index], next[to]] = [next[to], next[index]];
      return next;
    });
  }

  save(r: PieceTypeRules): void {
    const list = this.rows();
    if (!list || this.busy()) return;
    const labels = list.map(row => row.label.trim());
    if (labels.some(l => !l)) { this.error.set('Chaque pièce doit avoir un nom.'); return; }
    if (new Set(labels.map(l => l.toLocaleLowerCase('fr'))).size !== labels.length) { this.error.set('Deux pièces portent le même nom.'); return; }
    this.run(this.api.replaceRules(r.caseType, list.map((row, i) => ({ code: row.code, label: labels[i] }))),
      'Liste des pièces enregistrée.', 'La liste n’a pas pu être enregistrée.');
  }

  reset(r: PieceTypeRules): void {
    if (this.busy()) return;
    this.run(this.api.resetRules(r.caseType), 'Le modèle d’Atlas s’applique de nouveau.', 'Le retour au modèle n’a pas pu être enregistré.');
  }

  private run(call: ReturnType<DossierPieceApiService['resetRules']>, done: string, fallback: string): void {
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: saved => {
        this.busy.set(false);
        this.all.update(list => list?.map(r => r.caseType === saved.caseType ? saved : r) ?? null);
        this.rows.set(null);
        this.confirmReset.set(false);
        this.toast.success(done);
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(err.status === 403 ? 'Seul l’administrateur de l’agence règle les pièces attendues.' : serverText(err.error?.detail, fallback));
      },
    });
  }
}
