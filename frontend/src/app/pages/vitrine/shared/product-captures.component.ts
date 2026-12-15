import { Component, computed, inject, input, InjectionToken } from '@angular/core';
import { environment } from '../../../../environments/environment';
import { CaptureKey, capturesFor } from './captures';
import { TranslatePipe } from '../../../i18n/t.pipe';

/** Montrer les cadres « capture à venir » (développement seulement ; remplaçable en test). */
export const SHOW_CAPTURE_PLACEHOLDERS = new InjectionToken<boolean>('SHOW_CAPTURE_PLACEHOLDERS', {
  providedIn: 'root',
  factory: () => !environment.production,
});

/**
 * Section « Le produit en images ». En production, seules les captures prêtes (fichier déposé,
 * `ready: true`) sont montrées ; s'il n'y en a aucune, la section n'apparaît pas du tout.
 */
@Component({
  selector: 'app-product-captures',
  imports: [TranslatePipe],
  template: `
    @if (shown().length) {
      <section class="at-section vz-captures" aria-labelledby="vz-captures-title">
        <div class="at-container">
          <div class="at-section-header--centered">
            <p class="at-section-eyebrow">{{ 'Le produit en images' | t }}</p>
            <h2 class="at-section-title" id="vz-captures-title">{{ heading() | t }}</h2>
          </div>
          <div class="vz-captures-grid">
            @for (c of shown(); track c.key) {
              <figure class="vz-capture">
                @if (c.ready) {
                  <img [src]="'assets/vitrine/captures/' + c.file" [alt]="c.alt | t" loading="lazy" decoding="async" />
                } @else {
                  <div class="vz-capture-placeholder" role="img" [attr.aria-label]="'Capture à venir : {titre}' | t: { titre: (c.title | t) }">
                    <span>{{ 'Capture à venir' | t }}</span>
                    <code>{{ c.file }}</code>
                  </div>
                }
                <figcaption>
                  <strong>{{ c.title | t }}</strong>
                  <span>{{ c.caption | t }}</span>
                  <ol class="vz-capture-points">
                    @for (p of c.points; track p) { <li>{{ p | t }}</li> }
                  </ol>
                </figcaption>
              </figure>
            }
          </div>
        </div>
      </section>
    }
  `,
  styles: [`
    .vz-captures-grid {
      display: grid; gap: var(--ds-space-8); margin-top: var(--ds-space-8);
      grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
    }
    .vz-capture { margin: 0; display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .vz-capture img, .vz-capture-placeholder {
      width: 100%; aspect-ratio: 16 / 10; object-fit: cover; object-position: top left;
      border-radius: var(--ds-radius-lg); border: 1px solid var(--ds-border);
      box-shadow: 0 12px 32px oklch(0 0 0 / 0.12);
      background: var(--ds-surface-2);
    }
    .vz-capture-placeholder {
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      gap: var(--ds-space-2); border-style: dashed; color: var(--ds-text-faint);
      font-size: var(--ds-text-sm); box-shadow: none;
    }
    .vz-capture figcaption { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .vz-capture figcaption strong { color: var(--ds-text); }
    .vz-capture figcaption span { color: var(--ds-text-muted); font-size: var(--ds-text-sm); line-height: 1.6; }
    .vz-capture-points {
      margin: 0; padding-inline-start: 1.25rem; color: var(--ds-text-muted); font-size: var(--ds-text-xs);
      display: flex; flex-direction: column; gap: var(--ds-space-1);
    }
    .vz-capture-points li::marker { color: var(--ds-primary); font-weight: 700; }
  `],
})
export class ProductCapturesComponent {
  readonly keys = input.required<CaptureKey[]>();
  readonly heading = input('Voyez Atlas Immobilier avant de l’essayer');

  private readonly showPlaceholders = inject(SHOW_CAPTURE_PLACEHOLDERS);

  readonly shown = computed(() =>
    capturesFor(this.keys()).filter(c => c.ready || this.showPlaceholders),
  );
}
