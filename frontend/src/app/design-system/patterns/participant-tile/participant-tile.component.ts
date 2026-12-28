import { Component, Input } from '@angular/core';
import { DsAvatarComponent } from '../../primitives/ds-avatar/ds-avatar.component';
import { DsIconComponent } from '../../icons/ds-icon.component';

/**
 * Vignette d'un participant. La vidéo se projette dans le composant ; sans vidéo (`video` faux),
 * les initiales la remplacent. À placer dans `ds-call-stage`, qui porte la liste.
 */
@Component({
  selector: 'ds-participant-tile',
  standalone: true,
  imports: [DsAvatarComponent, DsIconComponent],
  template: `
    <div class="ds-participant-tile" [class.ds-participant-tile--speaking]="speaking"
         [class.ds-participant-tile--compact]="compact">
      <div class="ds-participant-tile__video" [hidden]="!video"><ng-content></ng-content></div>
      @if (!video) {
        <ds-avatar [name]="name" [size]="compact ? 'md' : 'xl'" aria-hidden="true"></ds-avatar>
      }
      <span class="ds-participant-tile__name">
        @if (muted) {
          <ds-icon class="ds-participant-tile__muted" name="mic-off" [size]="16" ariaLabel="Micro coupé"></ds-icon>
        } @else if (speaking) {
          <ds-icon name="mic" [size]="16" ariaLabel="Parle"></ds-icon>
        }
        <span class="ds-participant-tile__label">{{ label || name }}</span>
      </span>
      @if (handRaised) {
        <span class="ds-participant-tile__hand"><ds-icon name="hand" [size]="16" ariaLabel="Main levée"></ds-icon></span>
      }
    </div>
  `,
  styleUrls: ['./participant-tile.component.scss'],
  host: { role: 'listitem' },
})
export class ParticipantTileComponent {
  /** Nom complet : donne les initiales. */
  @Input({ required: true }) name!: string;
  /** Texte affiché à la place du nom (« Vous », prénom). */
  @Input() label: string | null = null;
  @Input() video = false;
  @Input() speaking = false;
  @Input() muted = false;
  @Input() handRaised = false;
  /** Petite vignette, à côté d'un partage. */
  @Input() compact = false;
}
