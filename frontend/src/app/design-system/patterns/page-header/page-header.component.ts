import { Component, Input } from '@angular/core';
import { RouterLink } from '@angular/router';

/**
 * En-tête de page, le même partout : surtitre, grand titre avec un mot en cuivre italique, une
 * ligne d'explication (avec le nombre d'éléments si besoin), les actions à droite.
 */
@Component({
  selector: 'ds-page-header',
  standalone: true,
  imports: [RouterLink],
  template: `
    <header class="ds-page-header" [class.ds-page-header--compact]="compact">
      <div class="ds-page-header__main">
        @if (eyebrow && eyebrowLink) {
          <a class="ds-page-header__eyebrow ds-page-header__back" [routerLink]="eyebrowLink"><span aria-hidden="true">‹ </span>{{ eyebrow }}</a>
        } @else if (eyebrow) {
          <div class="ds-page-header__eyebrow">{{ eyebrow }}</div>
        }
        <h1 class="ds-page-header__title">
          {{ titleBefore }}
          @if (titleAccent) {
            <em class="ds-page-header__accent">{{ titleAccent }}</em>
          }
          {{ titleAfter }}
        </h1>
        @if (description || count !== null) {
          <p class="ds-page-header__desc">
            @if (count !== null) { <span role="status">{{ count }}</span>{{ count && description ? ' · ' : '' }} }{{ description }}
          </p>
        }
      </div>
      <div class="ds-page-header__actions">
        <ng-content select="[slot=actions]"></ng-content>
      </div>
    </header>
  `,
  styleUrls: ['./page-header.component.scss'],
})
export class PageHeaderComponent {
  @Input() eyebrow: string | null = null;
  /** Le surtitre ramène à la page parente (« ‹ Annonces »). */
  @Input() eyebrowLink: unknown[] | string | null = null;
  @Input() titleBefore = '';
  @Input() titleAccent: string | null = null;
  @Input() titleAfter: string | null = null;
  @Input() description: string | null = null;
  /** Nombre d'éléments affichés (« 39 annonces »), annoncé quand il change. */
  @Input() count: string | null = null;
  @Input() compact = false;
}
