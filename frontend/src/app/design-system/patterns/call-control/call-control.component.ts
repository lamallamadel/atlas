import { Component, EventEmitter, Input, Output } from '@angular/core';
import { DsIconComponent, DsIconName } from '../../icons/ds-icon.component';

export type DsCallControlTone = 'default' | 'on' | 'off' | 'leave';

/**
 * Bouton de commande d'une réunion : icône et libellé toujours visible. `pressed` en fait une
 * bascule (micro, caméra, main) ; le libellé ne change alors pas, seul l'état change.
 */
@Component({
  selector: 'ds-call-control',
  standalone: true,
  imports: [DsIconComponent],
  template: `
    <button type="button" [class]="'ds-call-control ds-call-control--' + tone" [disabled]="disabled"
            [attr.aria-pressed]="pressed" (click)="dsClick.emit($event)">
      <ds-icon [name]="icon" [size]="20"></ds-icon>
      <span>{{ label }}</span>
    </button>
  `,
  styleUrls: ['./call-control.component.scss'],
  host: { '[class.desktop-only]': 'desktopOnly' },
})
export class CallControlComponent {
  @Input({ required: true }) icon!: DsIconName;
  @Input({ required: true }) label!: string;
  /** `null` : simple action (quitter), sans état. */
  @Input() pressed: boolean | null = null;
  @Input() tone: DsCallControlTone = 'default';
  @Input() disabled = false;
  /** Masqué sur mobile (partage d'écran, absent des navigateurs mobiles). */
  @Input() desktopOnly = false;
  @Output() dsClick = new EventEmitter<MouseEvent>();
}
