import { Component, computed, inject, input } from '@angular/core';
import { SHOW_CAPTURE_PLACEHOLDERS } from './product-captures.component';
import { VideoKey, videosFor } from './videos';
import { TranslatePipe } from '../../../i18n/t.pipe';

/**
 * Section « Le produit en vidéo ». En production, seules les vidéos prêtes (fichiers déposés,
 * `ready: true`) sont montrées ; s'il n'y en a aucune, la section n'apparaît pas du tout.
 * Même réglage que les captures pour les cadres « à venir » en développement.
 */
@Component({
  selector: 'app-product-videos',
  imports: [TranslatePipe],
  template: `
    @if (shown().length) {
      <section class="at-section vz-videos" aria-labelledby="vz-videos-title">
        <div class="at-container">
          <div class="at-section-header--centered">
            <p class="at-section-eyebrow">{{ 'Le produit en vidéo' | t }}</p>
            <h2 class="at-section-title" id="vz-videos-title">{{ heading() | t }}</h2>
          </div>
          <div class="vz-videos-grid">
            @for (v of shown(); track v.key) {
              <figure class="vz-video">
                @if (v.ready) {
                  <video controls preload="none" playsinline
                    [attr.lang]="v.lang"
                    [poster]="'assets/vitrine/videos/' + v.poster"
                    [attr.aria-label]="v.title | t">
                    <source [src]="'assets/vitrine/videos/' + v.file" type="video/mp4" />
                    <track kind="captions" srclang="fr" label="Français" default
                      [src]="'assets/vitrine/videos/' + v.captions" />
                  </video>
                } @else {
                  <div class="vz-video-placeholder" role="img" [attr.aria-label]="'Vidéo à venir : {titre}' | t: { titre: (v.title | t) }">
                    <span>{{ 'Vidéo à venir' | t }}</span>
                    <code>{{ v.file }}</code>
                  </div>
                }
                <figcaption>
                  <strong>{{ v.title | t }}</strong>
                  <span>{{ v.caption | t }}</span>
                  <span class="vz-video-duration">{{ v.duration | t }}</span>
                </figcaption>
              </figure>
            }
          </div>
        </div>
      </section>
    }
  `,
  styles: [`
    .vz-videos-grid {
      display: grid; gap: var(--ds-space-8); margin-top: var(--ds-space-8);
      grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
    }
    .vz-video { margin: 0; display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .vz-video video, .vz-video-placeholder {
      width: 100%; aspect-ratio: 16 / 9; border-radius: var(--ds-radius-lg);
      border: 1px solid var(--ds-border); background: var(--ds-surface-2);
    }
    .vz-video-placeholder {
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      gap: var(--ds-space-2); border-style: dashed; color: var(--ds-text-faint); font-size: var(--ds-text-sm);
    }
    .vz-video figcaption { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .vz-video figcaption strong { color: var(--ds-text); }
    .vz-video figcaption span { color: var(--ds-text-muted); font-size: var(--ds-text-sm); line-height: 1.6; }
    .vz-video-duration { font-size: var(--ds-text-xs) !important; color: var(--ds-text-faint) !important; }
  `],
})
export class ProductVideosComponent {
  readonly keys = input.required<VideoKey[]>();
  readonly heading = input('Voyez Atlas Immobilier en action');

  private readonly showPlaceholders = inject(SHOW_CAPTURE_PLACEHOLDERS);

  readonly shown = computed(() =>
    videosFor(this.keys()).filter(v => v.ready || this.showPlaceholders),
  );
}
