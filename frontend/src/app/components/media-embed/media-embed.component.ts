import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { AbstractControl, ValidationErrors } from '@angular/forms';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { embeddableTour, embeddableVideo } from '../../utils/embeds';

/**
 * Lecteur intégré d'une vidéo (YouTube, Vimeo) ou d'une visite 3D. Rien n'est affiché si le lien
 * n'est pas en https sur un hôte accepté : l'adresse n'est approuvée pour l'iframe qu'après ce
 * contrôle.
 */
@Component({
  selector: 'app-media-embed',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (src(); as s) {
      <iframe
        [src]="s"
        [title]="title()"
        loading="lazy"
        allow="fullscreen; xr-spatial-tracking; gyroscope; accelerometer; picture-in-picture"
        allowfullscreen
        referrerpolicy="strict-origin-when-cross-origin"></iframe>
    }
  `,
  styles: [
    `
      :host { display: block; }
      iframe {
        display: block;
        width: 100%;
        aspect-ratio: 16 / 9;
        border: 0;
        border-radius: var(--ds-radius-lg);
        background: var(--ds-surface-offset);
      }
    `,
  ],
})
export class MediaEmbedComponent {
  private readonly sanitizer = inject(DomSanitizer);

  readonly url = input<string | null | undefined>(null);
  readonly kind = input<'video' | 'tour'>('video');
  readonly title = input('Lecteur intégré');

  /** Adresse vérifiée, ou null : seule une telle adresse est intégrée. */
  readonly checked = computed(() =>
    this.kind() === 'video' ? embeddableVideo(this.url()) : embeddableTour(this.url()),
  );
  readonly src = computed<SafeResourceUrl | null>(() => {
    const c = this.checked();
    return c ? this.sanitizer.bypassSecurityTrustResourceUrl(c) : null;
  });
}

/** Vrai si le lien peut être intégré (pour valider un champ avant l'aperçu). */
export const canEmbed = (kind: 'video' | 'tour', url: string | null | undefined): boolean =>
  !!(kind === 'video' ? embeddableVideo(url) : embeddableTour(url));

/** Validateur de champ : vide accepté, sinon le lien doit pouvoir être intégré. */
export const mediaLinkValidator =
  (kind: 'video' | 'tour') =>
  (c: AbstractControl): ValidationErrors | null => {
    const v = String(c.value ?? '').trim();
    return !v || canEmbed(kind, v) ? null : { mediaLink: true };
  };
