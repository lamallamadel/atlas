import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** Message WhatsApp tel que le client le lira. */
@Component({
  selector: 'app-whatsapp-template-bubble',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<p class="tb" [attr.lang]="language()" [attr.dir]="language() === 'ar' ? 'rtl' : 'ltr'" data-testid="wa-template-text">{{ text() }}</p>`,
  styles: [`
    :host { display: block; }
    .tb {
      margin: 0; padding: var(--ds-space-3) var(--ds-space-4); max-width: 60ch; white-space: pre-line; overflow-wrap: anywhere;
      line-height: 1.5; font-size: 14px; color: var(--ds-text); background: var(--ds-success-hl);
      border-radius: var(--ds-radius-lg); border-end-start-radius: var(--ds-radius-sm);
    }
  `],
})
export class WhatsappTemplateBubbleComponent {
  readonly text = input.required<string>();
  readonly language = input<string>('fr');
}
