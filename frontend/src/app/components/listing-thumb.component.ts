import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { DsIconComponent } from '../design-system';
import { AnnonceMediaApiService } from '../services/annonce-media-api.service';

/**
 * Photo d'une annonce : le premier lien, sinon la photo importée (lue avec le jeton de l'agent),
 * sinon une icône. Remplit la place que lui donne l'écran.
 */
@Component({
  selector: 'app-listing-thumb',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsIconComponent],
  template: `
    @if (src(); as s) { <img [src]="s" [alt]="alt()" loading="lazy" (error)="src.set(null)" /> }
    @else { <ds-icon name="home" [size]="24" aria-hidden="true"></ds-icon> }
  `,
  styles: [`
    :host { display: grid; place-items: center; overflow: hidden; border-radius: var(--ds-radius-md); background: var(--ds-marine-hl); color: var(--ds-marine); }
    img { width: 100%; height: 100%; object-fit: cover; }
  `],
})
export class ListingThumbComponent {
  readonly url = input<string | null | undefined>(null);
  /** Chemin d'une photo importée (`ListingWork.photo`). */
  readonly media = input<string | null | undefined>(null);
  readonly alt = input('');

  readonly src = signal<string | null>(null);
  private readonly api = inject(AnnonceMediaApiService);
  private blobUrl: string | null = null;
  private asked: string | null = null;

  constructor() {
    effect(() => {
      const url = this.url();
      const media = this.media() ?? null;
      if (url) {
        this.release();
        this.src.set(url);
        return;
      }
      if (media === this.asked && media) return;
      this.release();
      this.src.set(null);
      this.asked = media;
      if (!media) return;
      this.api.content(media).subscribe({
        next: blob => {
          if (this.asked !== media) return;
          this.blobUrl = URL.createObjectURL(blob);
          this.src.set(this.blobUrl);
        },
        error: () => undefined,
      });
    });
    inject(DestroyRef).onDestroy(() => this.release());
  }

  private release(): void {
    this.asked = null;
    if (this.blobUrl) URL.revokeObjectURL(this.blobUrl);
    this.blobUrl = null;
  }
}
