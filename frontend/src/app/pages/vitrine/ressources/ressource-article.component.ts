import { ChangeDetectionStrategy, Component, computed, effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Meta, Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { COLLECTIONS } from './collections';
import { Article, Collection, CollectionKey, articlesOf } from './ressources.model';

/** Un article d'une collection (/biz/aide/:slug…), avec précédent / suivant. */
@Component({
  selector: 'app-ressource-article',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  styleUrls: ['./ressources.scss'],
  template: `
    <section class="at-section">
      <div class="at-container rs-article-wrap">
        <nav class="rs-crumbs" aria-label="Fil d’Ariane">
          <a routerLink="/biz">Accueil</a> <span aria-hidden="true">›</span>
          <a [routerLink]="c.basePath">{{ c.eyebrow }}</a>
        </nav>

        @if (article(); as a) {
          <article class="rs-article">
            <h1 class="rs-article-title">{{ a.title }}</h1>
            <p class="rs-article-meta">{{ a.minutes }} {{ c.minutesLabel }}</p>
            <p class="rs-article-lead">{{ a.summary }}</p>
            @for (b of a.blocks; track $index) {
              @switch (b.kind) {
                @case ('h2') { <h2>{{ b.text }}</h2> }
                @case ('p') { <p>{{ b.text }}</p> }
                @case ('ul') { <ul>@for (i of b.items; track $index) { <li>{{ i }}</li> }</ul> }
                @case ('ol') { <ol>@for (i of b.items; track $index) { <li>{{ i }}</li> }</ol> }
                @case ('tip') { <aside class="rs-tip"><strong>Conseil</strong> {{ b.text }}</aside> }
              }
            }
          </article>

          <nav class="rs-pager" aria-label="Articles voisins">
            @if (prev(); as pv) {
              <a [routerLink]="[c.basePath, pv.slug]" class="rs-pager-link"><span>Précédent</span>{{ pv.title }}</a>
            } @else { <span></span> }
            @if (next(); as nx) {
              <a [routerLink]="[c.basePath, nx.slug]" class="rs-pager-link rs-pager-link--next"><span>Suivant</span>{{ nx.title }}</a>
            }
          </nav>
        } @else {
          <div class="rs-article" data-testid="not-found">
            <h1 class="rs-article-title">Page introuvable</h1>
            <p>Cette page n’existe pas ou a changé d’adresse.</p>
            <a [routerLink]="c.basePath" class="at-btn at-btn-secondary at-btn-sm">Retour à : {{ c.eyebrow }}</a>
          </div>
        }

        <div class="rs-help">
          <p>Une question sur cette page ?</p>
          <a routerLink="/biz/contact" class="at-btn at-btn-secondary at-btn-sm">Écrire à l’équipe Atlas Immobilier</a>
        </div>
      </div>
    </section>
  `,
})
export class RessourceArticleComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly title = inject(Title);
  private readonly meta = inject(Meta);

  readonly c: Collection = COLLECTIONS[this.route.snapshot.data['collection'] as CollectionKey];
  private readonly all: Article[] = articlesOf(this.c);
  private readonly slug = toSignal(this.route.paramMap.pipe(map(m => m.get('slug'))), { initialValue: this.route.snapshot.paramMap.get('slug') });

  private readonly index = computed(() => this.all.findIndex(a => a.slug === this.slug()));
  readonly article = computed<Article | null>(() => this.all[this.index()] ?? null);
  readonly prev = computed<Article | null>(() => (this.index() > 0 ? this.all[this.index() - 1] : null));
  readonly next = computed<Article | null>(() => (this.index() >= 0 ? this.all[this.index() + 1] ?? null : null));

  constructor() {
    effect(() => {
      const a = this.article();
      this.title.setTitle(`${a ? a.title : 'Page introuvable'} — ${this.c.eyebrow} — Atlas Immobilier`);
      this.meta.updateTag({ name: 'description', content: a ? a.summary : this.c.metaDescription });
    });
  }
}
