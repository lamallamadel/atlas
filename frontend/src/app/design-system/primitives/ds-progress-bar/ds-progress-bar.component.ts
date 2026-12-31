import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';

export type DsProgressBarMode = 'determinate' | 'indeterminate' | 'buffer';
export type DsProgressBarVariant = 'primary' | 'success' | 'warning' | 'error' | 'neutral';

@Component({
  selector: 'ds-progress-bar',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div 
      class="ds-progress" 
      [class]="variantClass()" 
      role="progressbar" 
      [attr.aria-valuenow]="mode === 'determinate' ? value : null" 
      [attr.aria-valuemin]="mode === 'determinate' ? 0 : null" 
      [attr.aria-valuemax]="mode === 'determinate' ? 100 : null"
      [attr.aria-label]="label">
      
      @if (mode === 'indeterminate') {
        <div class="ds-progress__indeterminate"></div>
      } @else {
        <div 
          class="ds-progress__bar" 
          [style.width.%]="value">
        </div>
        @if (mode === 'buffer') {
          <div 
            class="ds-progress__buffer" 
            [style.width.%]="bufferValue">
          </div>
        }
      }
    </div>
  `,
  styleUrls: ['./ds-progress-bar.component.scss']
})
export class DsProgressBarComponent {
  /** Nom de la barre pour les lecteurs d'écran (obligatoire en pratique : WCAG 4.1.2). */
  @Input() label = 'Progression';
  @Input() value = 0;
  @Input() bufferValue = 0;
  @Input() mode: DsProgressBarMode = 'determinate';
  @Input() variant: DsProgressBarVariant = 'primary';

  /** Relue à chaque rendu : la teinte suit la variante quand elle change (une barre qui se termine). */
  variantClass(): string {
    return `ds-progress--${this.variant}`;
  }
}
