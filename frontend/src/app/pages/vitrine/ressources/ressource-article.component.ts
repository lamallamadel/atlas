import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { COLLECTIONS } from './collections';
import { Article, Collection, CollectionKey, articlesOf } from './ressources.model';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';

/** Un article d'une collection (/biz/aide/:slug…), avec précédent / suivant. */
@Component({
  selector: 'app-ressource-article',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, TranslatePipe],
  styleUrls: ['./ressources.scss'],
  template: `
    <section class="at-section">
      <div class="at-container rs-article-wrap">
        <nav class="rs-crumbs" [attr.aria-label]="'Fil d’Ariane' | t">
          <a routerLink="/biz">{{ 'Accueil' | t }}</a> <span aria-hidden="true">›</span>
          <a [routerLink]="c.basePath">{{ c.eyebrow | t }}</a>
        </nav>

        @if (article(); as a) {
          <article class="rs-article">
            <h1 class="rs-article-title">{{ a.title | t }}</h1>
            <p class="rs-article-meta">{{ a.minutes }} {{ c.minutesLabel | t }}</p>
            <p class="rs-article-lead">{{ a.summary | t }}</p>
            @for (b of a.blocks; track $index) {
              @switch (b.kind) {
                @case ('h2') { <h2>{{ b.text | t }}</h2> }
                @case ('p') { <p>{{ b.text | t }}</p> }
                @case ('ul') { <ul>@for (i of b.items; track $index) { <li>{{ i | t }}</li> }</ul> }
                @case ('ol') { <ol>@for (i of b.items; track $index) { <li>{{ i | t }}</li> }</ol> }
                @case ('tip') { <aside class="rs-tip"><strong>{{ 'Conseil' | t }}</strong> {{ b.text | t }}</aside> }
              }
            }
          </article>

          <nav class="rs-pager" [attr.aria-label]="'Articles voisins' | t">
            @if (prev(); as pv) {
              <a [routerLink]="[c.basePath, pv.slug]" class="rs-pager-link"><span>{{ 'Précédent' | t }}</span>{{ pv.title | t }}</a>
            } @else { <span></span> }
            @if (next(); as nx) {
              <a [routerLink]="[c.basePath, nx.slug]" class="rs-pager-link rs-pager-link--next"><span>{{ 'Suivant' | t }}</span>{{ nx.title | t }}</a>
            }
          </nav>
        } @else {
          <div class="rs-article" data-testid="not-found">
            <h1 class="rs-article-title">{{ 'Page introuvable' | t }}</h1>
            <p>{{ 'Cette page n’existe pas ou a changé d’adresse.' | t }}</p>
            <a [routerLink]="c.basePath" class="at-btn at-btn-secondary at-btn-sm">{{ 'Retour à : {page}' | t: { page: (c.eyebrow | t) } }}</a>
          </div>
        }

        <div class="rs-help">
          <p>{{ 'Une question sur cette page ?' | t }}</p>
          <a routerLink="/biz/contact" class="at-btn at-btn-secondary at-btn-sm">{{ 'Écrire à l’équipe Atlas Immobilier' | t }}</a>
        </div>
      </div>
    </section>
  `,
})
export class RessourceArticleComponent {
  private readonly route = inject(ActivatedRoute);

  readonly c: Collection = COLLECTIONS[this.route.snapshot.data['collection'] as CollectionKey];
  private readonly all: Article[] = articlesOf(this.c);
  private readonly slug = toSignal(this.route.paramMap.pipe(map(m => m.get('slug'))), { initialValue: this.route.snapshot.paramMap.get('slug') });

  private readonly index = computed(() => this.all.findIndex(a => a.slug === this.slug()));
  readonly article = computed<Article | null>(() => this.all[this.index()] ?? null);
  readonly prev = computed<Article | null>(() => (this.index() > 0 ? this.all[this.index() - 1] : null));
  readonly next = computed<Article | null>(() => (this.index() >= 0 ? this.all[this.index() + 1] ?? null : null));

  constructor() {
    vitrinePageMeta(() => {
      const a = this.article();
      return {
        title: `${a ? a.title : 'Page introuvable'} — ${this.c.eyebrow}`,
        description: a ? a.summary : this.c.metaDescription,
      };
    });
  }
}
