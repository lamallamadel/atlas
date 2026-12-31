import { Component, Input } from '@angular/core';
import { DsProgressBarComponent, DsProgressBarVariant } from '../../primitives/ds-progress-bar/ds-progress-bar.component';

/**
 * Jauge légendée : ce qu'on mesure, où l'on en est, la barre, puis une ligne d'aide. Sert à un
 * objectif, à une part (accords confirmés) ou à un quota (messages inclus).
 */
@Component({
  selector: 'ds-gauge',
  standalone: true,
  imports: [DsProgressBarComponent],
  template: `
    <div class="ds-gauge">
      <div class="ds-gauge__top"><span>{{ label }}</span><strong>{{ value }}</strong></div>
      <ds-progress-bar [label]="label" [value]="bounded" [variant]="variant"></ds-progress-bar>
      @if (hint) { <p class="ds-gauge__hint">{{ hint }}</p> }
    </div>
  `,
  styleUrls: ['./gauge.component.scss'],
})
export class DsGaugeComponent {
  /** Ce qu'on mesure ; c'est aussi le nom de la barre pour les lecteurs d'écran. */
  @Input({ required: true }) label = '';
  /** Où l'on en est, en clair : « 24 sur 40 · 60 % ». */
  @Input() value = '';
  @Input() percent = 0;
  @Input() variant: DsProgressBarVariant = 'primary';
  @Input() hint: string | null = null;

  get bounded(): number {
    return Math.max(0, Math.min(100, Math.round(this.percent)));
  }
}
