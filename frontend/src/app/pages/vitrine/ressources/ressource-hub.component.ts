import { ChangeDetectionStrategy, Component, OnInit, inject } from '@angular/core';
import { Meta, Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { COLLECTIONS } from './collections';
import { Collection, CollectionKey } from './ressources.model';

/** Page d'accueil d'une collection (/biz/aide, /biz/formation, /biz/cours-crm). */
@Component({
  selector: 'app-ressource-hub',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  styleUrls: ['./ressources.scss'],
  template: `
    <section class="at-page-hero">
      <div class="at-container at-page-hero-content">
        <p class="at-page-hero-eyebrow">{{ c.eyebrow }}</p>
        <h1 class="at-page-hero-title">{{ c.title }}</h1>
        <p class="at-page-hero-lead">{{ c.lead }}</p>
      </div>
    </section>

    <section class="at-section">
      <div class="at-container rs-wrap">
        <nav class="rs-switch" aria-label="Ressources">
          @for (o of others; track o.key) {
            <a [routerLink]="o.basePath" class="rs-switch-link">{{ o.eyebrow }} →</a>
          }
        </nav>
        @for (s of c.sections; track s.title) {
          <h2 class="rs-section-title">{{ s.title }}</h2>
          <ul class="rs-grid" role="list">
            @for (a of s.articles; track a.slug) {
              <li>
                <a class="rs-card" [routerLink]="[c.basePath, a.slug]" [attr.data-testid]="'card-' + a.slug">
                  <span class="rs-card-title">{{ a.title }}</span>
                  <span class="rs-card-summary">{{ a.summary }}</span>
                  <span class="rs-card-meta">{{ a.minutes }} {{ c.minutesLabel }}</span>
                </a>
              </li>
            }
          </ul>
        }
        <div class="rs-help">
          <p>Vous ne trouvez pas votre réponse ?</p>
          <a routerLink="/biz/contact" class="at-btn at-btn-secondary at-btn-sm">Écrire à l’équipe Atlas Immobilier</a>
        </div>
      </div>
    </section>
  `,
})
export class RessourceHubComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly title = inject(Title);
  private readonly meta = inject(Meta);

  readonly c: Collection = COLLECTIONS[this.route.snapshot.data['collection'] as CollectionKey];
  readonly others: Collection[] = Object.values(COLLECTIONS).filter(o => o.key !== this.c.key);

  ngOnInit(): void {
    this.title.setTitle(`${this.c.eyebrow} — Atlas Immobilier`);
    this.meta.updateTag({ name: 'description', content: this.c.metaDescription });
  }
}
