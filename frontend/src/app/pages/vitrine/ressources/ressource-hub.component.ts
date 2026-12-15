import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { COLLECTIONS } from './collections';
import { Collection, CollectionKey } from './ressources.model';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';

/** Page d'accueil d'une collection (/biz/aide, /biz/formation, /biz/cours-crm). */
@Component({
  selector: 'app-ressource-hub',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, TranslatePipe],
  styleUrls: ['./ressources.scss'],
  template: `
    <section class="at-page-hero">
      <div class="at-container at-page-hero-content">
        <p class="at-page-hero-eyebrow">{{ c.eyebrow | t }}</p>
        <h1 class="at-page-hero-title">{{ c.title | t }}</h1>
        <p class="at-page-hero-lead">{{ c.lead | t }}</p>
      </div>
    </section>

    <section class="at-section">
      <div class="at-container rs-wrap">
        <nav class="rs-switch" [attr.aria-label]="'Ressources' | t">
          @for (o of others; track o.key) {
            <a [routerLink]="o.basePath" class="rs-switch-link">{{ o.eyebrow | t }} {{ '→' | t }}</a>
          }
        </nav>
        @for (s of c.sections; track s.title) {
          <h2 class="rs-section-title">{{ s.title | t }}</h2>
          <ul class="rs-grid" role="list">
            @for (a of s.articles; track a.slug) {
              <li>
                <a class="rs-card" [routerLink]="[c.basePath, a.slug]" [attr.data-testid]="'card-' + a.slug">
                  <span class="rs-card-title">{{ a.title | t }}</span>
                  <span class="rs-card-summary">{{ a.summary | t }}</span>
                  <span class="rs-card-meta">{{ a.minutes }} {{ c.minutesLabel | t }}</span>
                </a>
              </li>
            }
          </ul>
        }
        <div class="rs-help">
          <p>{{ 'Vous ne trouvez pas votre réponse ?' | t }}</p>
          <a routerLink="/biz/contact" class="at-btn at-btn-secondary at-btn-sm">{{ 'Écrire à l’équipe Atlas Immobilier' | t }}</a>
        </div>
      </div>
    </section>
  `,
})
export class RessourceHubComponent {
  private readonly route = inject(ActivatedRoute);

  readonly c: Collection = COLLECTIONS[this.route.snapshot.data['collection'] as CollectionKey];
  readonly others: Collection[] = Object.values(COLLECTIONS).filter(o => o.key !== this.c.key);

  constructor() {
    vitrinePageMeta(() => ({ title: this.c.eyebrow, description: this.c.metaDescription }));
  }
}
