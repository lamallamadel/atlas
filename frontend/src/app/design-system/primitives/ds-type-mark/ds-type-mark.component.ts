import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DsIconComponent, DsIconName, DsIconSize } from '../../icons/ds-icon.component';

export type DsTypeMarkTone = 'marine' | 'copper' | 'neutral';
export type DsTypeMarkSize = 'xs' | 'md' | 'lg';

const ICON_SIZE: Record<DsTypeMarkSize, DsIconSize> = { xs: 12, md: 20, lg: 24 };

/**
 * Repère de type : une icône sur une tuile teintée, qui dit d'un coup d'œil à quelle famille
 * appartient une ligne, une carte ou un titre.
 *
 * Décoratif : la tuile est cachée aux lecteurs d'écran et se pose toujours à côté du libellé écrit.
 * La couleur ne porte donc jamais seule l'information (WCAG 1.4.1).
 */
@Component({
  selector: 'ds-type-mark',
  standalone: true,
  imports: [DsIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span [class]="classes()" aria-hidden="true"><ds-icon [name]="icon()" [size]="iconSize()"></ds-icon></span>`,
  styleUrls: ['./ds-type-mark.component.scss'],
})
export class DsTypeMarkComponent {
  readonly icon = input.required<DsIconName>();
  readonly tone = input<DsTypeMarkTone>('neutral');
  readonly size = input<DsTypeMarkSize>('md');

  readonly iconSize = computed(() => ICON_SIZE[this.size()]);
  readonly classes = computed(() => `ds-type-mark ds-type-mark--${this.tone()} ds-type-mark--${this.size()}`);
}
