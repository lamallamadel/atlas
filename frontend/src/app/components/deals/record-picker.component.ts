import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, Subject, catchError, debounceTime, map, of, switchMap } from 'rxjs';
import { DsButtonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';

export interface PickerOption { id: number; label: string; detail?: string }

/** Recherche puis choix d'une fiche (contact, société) parmi celles de l'agence. */
@Component({
  selector: 'app-record-picker',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, WriteActionDirective],
  template: `
    <label class="ds-field"><span class="ds-field__label">{{ label() }}</span>
      <input class="ds-field__input" type="search" maxlength="255" autocomplete="off" placeholder="Au moins 2 lettres" [value]="q()" (input)="type($event)" />
    </label>
    <div aria-live="polite">
      @if (failed()) { <p class="pro-muted">La recherche a échoué. Réessayez.</p> }
      @else if (options(); as list) {
        @if (list.length) {
          <ul class="rp-list" aria-label="Résultats">
            @for (o of list; track o.id) {
              <li><span>{{ o.label }}@if (o.detail) { <span class="pro-muted"> · {{ o.detail }}</span> }</span>
                <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="action() + ' ' + o.label" (dsClick)="choose(o)">{{ action() }}</ds-button></li>
            }
          </ul>
        } @else { <p class="pro-muted">Aucun résultat.</p> }
      }
    </div>
  `,
  styles: [`
    .rp-list { list-style: none; margin: var(--ds-space-2) 0 0; padding: 0; }
    .rp-list li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); padding: var(--ds-space-2) 0; border-top: 1px solid var(--ds-divider); overflow-wrap: anywhere; }
  `],
})
export class RecordPickerComponent implements OnInit {
  readonly label = input.required<string>();
  readonly action = input('Ajouter');
  /** Montre les premières fiches sans attendre une recherche. */
  readonly suggest = input(false);
  readonly busy = input(false);
  readonly search = input.required<(q: string) => Observable<PickerOption[]>>();
  readonly picked = output<PickerOption>();
  readonly q = signal('');
  readonly options = signal<PickerOption[] | null>(null);
  readonly failed = signal(false);
  private readonly typed = new Subject<string>();

  constructor() {
    this.typed.pipe(
      debounceTime(300),
      switchMap((q) => q.length < 2 && !(this.suggest() && !q) ? of({ list: null, failed: false }) : this.search()(q).pipe(
        map((list) => ({ list, failed: false })),
        catchError(() => of({ list: null, failed: true })),
      )),
      takeUntilDestroyed(inject(DestroyRef)),
    ).subscribe((r) => { this.options.set(r.list); this.failed.set(r.failed); });
  }

  ngOnInit(): void {
    if (this.suggest()) this.typed.next('');
  }

  type(e: Event): void {
    this.q.set((e.target as HTMLInputElement).value);
    this.typed.next(this.q().trim());
  }

  choose(o: PickerOption): void {
    this.picked.emit(o);
    this.q.set('');
    this.typed.next('');
    this.options.set(null);
  }
}
