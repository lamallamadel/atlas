import { Component, Input } from '@angular/core';

/** Titre de page, le même partout : titre, une ligne d'explication ou un nombre, puis les actions. */
@Component({
  selector: 'ds-page-header',
  standalone: true,
  template: `
    <header class="ds-page-header">
      <h1 class="ds-page-header__title">{{ title }}</h1>
      @if (count !== null) { <p class="ds-page-header__desc ds-page-header__desc--count" role="status">{{ count }}</p> }
      @else { <p class="ds-page-header__desc">{{ description }}</p> }
      <div class="ds-page-header__actions">
        <ng-content select="[slot=actions]"></ng-content>
      </div>
    </header>
  `,
  styleUrls: ['./page-header.component.scss'],
})
export class PageHeaderComponent {
  @Input() titleBefore: string | null = '';
  @Input() titleAccent: string | null = null;
  @Input() titleAfter: string | null = null;
  @Input() description: string | null = null;
  /** Nombre d'éléments affichés (« 39 annonces »), annoncé quand il change ; remplace la description. */
  @Input() count: string | null = null;

  get title(): string {
    return [this.titleBefore, this.titleAccent, this.titleAfter].filter(Boolean).join(' ');
  }
}
