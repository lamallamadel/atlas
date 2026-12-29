import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsIconComponent } from '../../design-system';
import {
  AUDIENCE_LABELS, CatalogAudience, CatalogItem, categoriesOf, filterItems,
} from '../../utils/integration-catalog';

/**
 * Catalogue des intégrations (Paramètres → Intégrations, onglet « Mes connexions ») : recherche et
 * filtres sur une ligne au-dessus des tuiles, puis les tuiles rangées en « Reliées » et
 * « Disponibles ». Une tuile ouvre la fiche de l'intégration (`?integration=`).
 */
@Component({
  selector: 'app-integration-catalog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsIconComponent],
  template: `
    <div class="ic-tools">
      <div class="ic-row">
        <label class="ic-search">
          <ds-icon name="search" [size]="16" aria-hidden="true"></ds-icon>
          <input type="search" placeholder="Rechercher une intégration" aria-label="Rechercher une intégration"
            [value]="query()" (input)="query.set($any($event.target).value)">
        </label>
        <select class="ic-select" aria-label="Pour qui" [value]="audience() ?? ''" (change)="setAudience($any($event.target).value)">
          <option value="">Pour vous et l’agence</option>
          <option value="moi">Pour vous</option>
          <option value="agence">Pour l’agence</option>
        </select>
        <select class="ic-select" aria-label="État" [value]="state() ?? ''" (change)="setState($any($event.target).value)">
          <option value="">Tous les états</option>
          <option value="reliees">Reliées</option>
          <option value="disponibles">Disponibles</option>
        </select>
      </div>
      <div class="ic-pills" role="group" aria-label="Catégories">
        <button type="button" class="ic-pill" [class.ic-pill--on]="!category()" [attr.aria-pressed]="!category()" (click)="category.set(null)">
          Toutes <span class="ic-pill__n">{{ items().length }}</span>
        </button>
        @for (c of categories(); track c.label) {
          <button type="button" class="ic-pill" [class.ic-pill--on]="category() === c.label" [attr.aria-pressed]="category() === c.label" (click)="category.set(c.label)">
            {{ c.label }} <span class="ic-pill__n">{{ c.count }}</span>
          </button>
        }
      </div>
    </div>

    @if (shown().length === 0) {
      <p class="ic-empty" role="status">Aucune intégration ne correspond à ces filtres.</p>
    }
    @for (s of sections(); track s.title) {
      @if (s.items.length > 0) {
        <section class="ic-section" [attr.aria-labelledby]="'ic-' + s.id">
          <div class="ic-section__head">
            <h3 [id]="'ic-' + s.id">{{ s.title }} <span class="ic-section__n">{{ s.items.length }}</span></h3>
            <p class="ic-muted">{{ s.hint }}</p>
          </div>
          <ul class="ic-grid">
            @for (i of s.items; track i.key) {
              <li>
                <a class="ic-tile" [routerLink]="[]" [queryParams]="{ integration: i.key, onglet: null, connexion: null, app: null }"
                  [attr.aria-label]="i.name + ' : ' + i.status.label">
                  <span class="ic-mono" [attr.data-tone]="i.category" aria-hidden="true">{{ i.monogram }}</span>
                  <span class="ic-tile__name">{{ i.name }}</span>
                  <span class="ic-muted ic-tile__cat">{{ i.category }} · {{ audienceLabels[i.audience] }}</span>
                  <span class="ic-tile__desc">{{ i.description }}</span>
                  <span class="ic-tile__foot">
                    <span class="ic-dot" [attr.data-tone]="i.status.tone">{{ i.status.label }}</span>
                    @if (i.meta) { <span class="ic-muted">{{ i.meta }}</span> }
                  </span>
                </a>
              </li>
            }
          </ul>
        </section>
      }
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-5); }
    .ic-tools { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ic-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .ic-search { flex: 1 1 280px; max-width: 520px; display: flex; align-items: center; gap: var(--ds-space-2); height: 42px;
      padding: 0 var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); color: var(--ds-text-muted); }
    .ic-search:focus-within { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ic-search input { flex: 1; min-width: 0; border: 0; background: transparent; font: inherit; font-size: var(--ds-text-sm); color: var(--ds-text); outline: none; }
    .ic-select { height: 40px; padding: 0 var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md);
      background: var(--ds-surface); color: var(--ds-text); font: inherit; font-size: var(--ds-text-sm); }
    .ic-select:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ic-pills { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .ic-pill { padding: var(--ds-space-1) var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: 999px; background: var(--ds-surface);
      font: inherit; font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); cursor: pointer; }
    .ic-pill--on { border-color: var(--ds-marine); background: var(--ds-marine-hl); color: var(--ds-marine); }
    .ic-pill:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ic-pill__n { font-weight: 500; color: var(--ds-text-muted); }
    .ic-section { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ic-section__head h3 { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .ic-section__n { font-family: var(--ds-font-body); font-size: var(--ds-text-sm); font-weight: 500; color: var(--ds-text-muted); }
    .ic-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ic-empty { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ic-grid { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: var(--ds-space-3); }
    .ic-grid li { display: flex; }
    .ic-tile { flex: 1; display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-4); border: 1px solid var(--ds-border);
      border-radius: var(--ds-radius-lg); background: var(--ds-surface); color: var(--ds-text); text-decoration: none; }
    .ic-tile:hover { border-color: var(--ds-marine); }
    .ic-tile:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ic-mono { display: inline-flex; align-items: center; justify-content: center; width: 40px; height: 40px; border-radius: var(--ds-radius-md);
      background: var(--ds-marine-hl); color: var(--ds-marine); font-family: var(--ds-font-display); font-weight: 700; font-size: var(--ds-text-base); }
    .ic-mono[data-tone='Annonces'] { background: var(--ds-primary-subtle); color: var(--ds-primary); }
    .ic-mono[data-tone='Messages aux clients'] { background: var(--ds-success-hl); color: var(--ds-success); }
    .ic-mono[data-tone='Comptabilité'] { background: var(--ds-surface-offset); color: var(--ds-text-muted); }
    .ic-tile__name { font-size: var(--ds-text-base); font-weight: 700; }
    .ic-tile__cat { margin-top: calc(-1 * var(--ds-space-2)); font-size: var(--ds-text-xs); }
    .ic-tile__desc { font-size: var(--ds-text-sm); color: var(--ds-text-muted); line-height: 1.45; }
    .ic-tile__foot { margin-top: auto; padding-top: var(--ds-space-2); border-top: 1px solid var(--ds-divider);
      display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .ic-dot { display: inline-flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text-muted); }
    .ic-dot::before { content: ''; width: 8px; height: 8px; border-radius: 50%; background: currentColor; }
    .ic-dot[data-tone='ok'] { color: var(--ds-success); }
    .ic-dot[data-tone='warn'] { color: var(--ds-warning); }
    .ic-dot[data-tone='err'] { color: var(--ds-error); }
    :host-context([data-theme='dark']) .ic-mono:not([data-tone='Annonces']):not([data-tone='Messages aux clients']):not([data-tone='Comptabilité']), :host-context(.dark-theme) .ic-mono:not([data-tone='Annonces']):not([data-tone='Messages aux clients']):not([data-tone='Comptabilité']),
    :host-context([data-theme='dark']) .ic-pill--on, :host-context(.dark-theme) .ic-pill--on { color: var(--ds-marine-light); }
    @media (max-width: 600px) { .ic-search { max-width: none; } .ic-select { flex: 1 1 45%; } }
  `],
})
export class IntegrationCatalogComponent {
  readonly items = input.required<CatalogItem[]>();

  readonly audienceLabels = AUDIENCE_LABELS;
  readonly query = signal('');
  readonly category = signal<string | null>(null);
  readonly audience = signal<CatalogAudience | null>(null);
  readonly state = signal<'reliees' | 'disponibles' | null>(null);

  readonly categories = computed(() => categoriesOf(this.items()));
  readonly shown = computed(() => filterItems(this.items(), {
    query: this.query(), category: this.category(), audience: this.audience(), state: this.state(),
  }));
  readonly sections = computed(() => [
    { id: 'reliees', title: 'Reliées', hint: 'Ce qui fonctionne déjà pour vous ou pour l’agence.', items: this.shown().filter((i) => i.linked) },
    { id: 'disponibles', title: 'Disponibles', hint: 'Ce que vous pouvez relier à Atlas.', items: this.shown().filter((i) => !i.linked) },
  ]);

  setAudience(v: string): void {
    this.audience.set(v === 'moi' || v === 'agence' ? v : null);
  }

  setState(v: string): void {
    this.state.set(v === 'reliees' || v === 'disponibles' ? v : null);
  }
}
