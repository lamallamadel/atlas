import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsCardComponent } from '../design-system';
import { AnnonceResponse, ListingWork } from '../services/annonce-api.service';
import { AnnonceBuyerMatchesApiService, BuyerMatch } from '../services/annonce-buyer-matches-api.service';
import { annonceStatusLabel, formatAnnoncePrice } from '../utils/annonce-format';
import { buyersLabel, listingTodo } from '../utils/listing-todo';
import { ListingThumbComponent } from './listing-thumb.component';
import { ListingTrustComponent } from './listing-trust.component';
import { sortMatches } from './annonce-buyer-matches.component';

/** Aperçu d'une annonce à côté de la liste : ce qu'il reste à faire, vérifications, premiers acheteurs. */
@Component({
  selector: 'app-listing-preview',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsCardComponent, ListingThumbComponent, ListingTrustComponent, RouterLink],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="lp" aria-label="Aperçu de l’annonce" aria-live="polite">
        <app-listing-thumb class="lp-photo" [url]="annonce().photos?.[0]" [media]="work()?.photo"></app-listing-thumb>
        <div>
          <div class="lp-head">
            <h2 class="lp-title">{{ annonce().title }}</h2>
            <ds-badge [status]="badge()" size="sm" [showDot]="false">{{ statusLabel() }}</ds-badge>
          </div>
          <strong class="lp-price">{{ price() || 'Prix à remplir' }}</strong>
          <p class="lp-muted">{{ place() }}</p>
        </div>
        @if (todo(); as t) { <p class="lp-todo"><strong>À faire</strong>{{ t }}</p> }
        <div>
          <h3 class="lp-sub">Vérifications</h3>
          <app-listing-trust [annonce]="annonce()"></app-listing-trust>
        </div>
        <div>
          <h3 class="lp-sub">{{ buyersTitle() }}</h3>
          <ul class="lp-buyers">
            @for (m of top(); track m.id) {
              <li>
                <span><strong>{{ m.leadName || 'Dossier n° ' + m.dossierId }}</strong><span class="lp-muted">{{ m.reasons[0] || '' }}</span></span>
                <ds-badge status="info" size="sm" [showDot]="false"><span class="lp-sr">Score </span>{{ m.score }}</ds-badge>
              </li>
            } @empty {
              <li class="lp-muted">{{ loading() ? 'Chargement…' : failed() ? 'Les acheteurs n’ont pas pu être chargés.' : 'Les acheteurs s’affichent quand leur recherche correspond au prix, à la ville et au type du bien.' }}</li>
            }
          </ul>
        </div>
        @if (annonce().toCheck) {
          <a class="lp-btn lp-btn--check" [routerLink]="['/pro/annonces/a-verifier']" [queryParams]="{ id: annonce().id }">Vérifier l’annonce</a>
        }
        <a class="lp-btn" [routerLink]="['/pro/annonces', annonce().id]">Ouvrir la fiche</a>
      </section>
    </ds-card>
  `,
  styles: [`
    .lp { display: flex; flex-direction: column; gap: 16px; }
    .lp-photo { width: 100%; height: 150px; }
    .lp-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; }
    .lp-head ds-badge { flex: none; white-space: nowrap; }
    .lp-title { margin: 0; font-size: 17px; font-weight: 700; line-height: 1.35; color: var(--ds-marine); overflow-wrap: anywhere; }
    .lp-price { display: block; margin-top: 4px; font-size: 16px; color: var(--ds-text); }
    .lp-muted { display: block; margin: 0; font-size: 13px; line-height: 1.45; color: var(--ds-text-muted); }
    .lp-todo { margin: 0; padding: 12px 14px; border-radius: var(--ds-radius-md); background: var(--ds-primary-hl); font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .lp-todo strong { display: block; }
    .lp-sub { margin: 0 0 8px; font-size: 14px; font-weight: 700; color: var(--ds-marine); }
    .lp-buyers { margin: 0; padding: 0; list-style: none; }
    .lp-buyers li { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 8px 0; border-top: 1px solid var(--ds-divider); font-size: 14px; }
    .lp-btn { display: flex; align-items: center; justify-content: center; min-height: 44px; border-radius: var(--ds-radius-md); background: var(--ds-marine); color: var(--ds-text-inverse); font-size: 14px; font-weight: 600; text-decoration: none; }
    .lp-btn:hover { background: var(--ds-marine-hover); color: var(--ds-text-inverse); }
    .lp-btn:focus-visible { outline: 2px solid var(--ds-primary); outline-offset: 2px; }
    .lp-btn--check { background: transparent; border: 1px solid var(--ds-error); color: var(--ds-error); }
    .lp-btn--check:hover { background: var(--ds-error-hl); color: var(--ds-error); }
    .lp-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
  `],
})
export class ListingPreviewComponent {
  readonly annonce = input.required<AnnonceResponse>();
  readonly work = input<ListingWork | undefined>();

  private readonly api = inject(AnnonceBuyerMatchesApiService);
  private readonly buyers = signal<BuyerMatch[]>([]);
  readonly loading = signal(false);
  readonly failed = signal(false);

  readonly top = computed(() => this.buyers().slice(0, 3));
  readonly buyersTitle = computed(() => buyersLabel(this.work()?.buyers ?? this.buyers().length));
  readonly todo = computed(() => listingTodo(this.annonce(), this.work()));
  readonly statusLabel = computed(() => annonceStatusLabel(this.annonce().status));
  readonly price = computed(() => formatAnnoncePrice(this.annonce()));
  readonly place = computed(() => {
    const a = this.annonce();
    return [a.district, a.city, a.surface ? `${a.surface} m²` : '', `n° ${a.id}`].filter(Boolean).join(' · ');
  });
  readonly badge = computed(() => {
    const s = this.annonce().status;
    return s === 'PUBLISHED' ? 'active' : s === 'SUSPENDED' ? 'paused' : s === 'ARCHIVED' ? 'archived' : 'draft';
  });
  private readonly id = computed(() => this.annonce().id);

  constructor() {
    effect(() => {
      const id = this.id();
      this.buyers.set([]);
      this.failed.set(false);
      this.loading.set(true);
      this.api.list(id, false).subscribe({
        next: list => {
          if (this.id() !== id) return;
          this.buyers.set(sortMatches(list.filter(m => m.status !== 'DISMISSED')));
          this.loading.set(false);
        },
        error: () => {
          if (this.id() !== id) return;
          this.failed.set(true);
          this.loading.set(false);
        },
      });
    });
  }
}
