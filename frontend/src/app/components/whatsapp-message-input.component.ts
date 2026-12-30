import { ChangeDetectionStrategy, Component, ElementRef, computed, input, model, output, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsIconComponent } from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { WhatsAppWindow } from '../services/dossier-whatsapp-api.service';

/**
 * Écrire au client sur WhatsApp. Une réponse libre n'est possible que dans les 24 h après son
 * dernier message : sinon la zone de saisie laisse place à la raison et au choix d'un modèle.
 */
@Component({
  selector: 'app-whatsapp-message-input',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsIconComponent, WriteActionDirective],
  template: `
    @if (refused()) {
      <p class="mi-why" role="status"><ds-icon name="alert-circle" [size]="16"></ds-icon> Le client a refusé d’être contacté sur WhatsApp.</p>
    } @else if (window(); as w) {
      @if (w.state === 'OPEN') {
        @if (untilText(); as t) { <p class="mi-note">Réponse libre possible jusqu’à {{ t }}.</p> }
        <div class="mi-row">
          <ds-button appWriteAction variant="ghost" size="md" prefixIcon="folder" (dsClick)="chooseTemplate.emit()">Modèle</ds-button>
          <textarea #box class="ds-field__input mi-text" aria-label="Message WhatsApp" placeholder="Écrivez votre message" rows="1" maxlength="4096"
                    [(ngModel)]="text" [disabled]="sending()" (input)="grow()" (keydown.enter)="onEnter($any($event))"></textarea>
          <ds-button appWriteAction variant="marine" size="md" prefixIcon="send" ariaLabel="Envoyer le message WhatsApp"
                     [loading]="sending()" [disabled]="!canSend()" (dsClick)="send()">Envoyer</ds-button>
        </div>
      } @else {
        <div class="mi-closed" data-testid="wa-closed">
          <p class="mi-why"><ds-icon name="alert-circle" [size]="16"></ds-icon> {{ reason() }}</p>
          @if (w.state !== 'NO_PHONE') {
            <ds-button appWriteAction variant="marine" size="sm" prefixIcon="folder" (dsClick)="chooseTemplate.emit()">Choisir un modèle</ds-button>
          }
        </div>
      }
    }
  `,
  styles: [`
    :host { display: block; padding: var(--ds-space-3); border-top: 1px solid var(--ds-divider); background: var(--ds-surface); }
    .mi-row { display: flex; align-items: flex-end; gap: var(--ds-space-2); }
    .mi-text { flex: 1; min-width: 0; min-height: 40px; max-height: 200px; padding: 9px 12px; resize: none; }
    .mi-note { margin: 0 0 var(--ds-space-2); font-size: 13px; color: var(--ds-text-muted); }
    .mi-why { margin: 0; display: flex; align-items: flex-start; gap: var(--ds-space-2); font-size: 14px; line-height: 1.45; color: var(--ds-text); }
    .mi-why ds-icon { flex: 0 0 auto; margin-top: 2px; color: var(--ds-warning); }
    .mi-closed { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-3); }
    @media (max-width: 480px) {
      .mi-row { flex-wrap: wrap; justify-content: space-between; }
      .mi-text { order: -1; flex: 1 1 100%; font-size: 16px; }
    }
  `],
})
export class WhatsappMessageInputComponent {
  readonly window = input<WhatsAppWindow | null>(null);
  /** Le client a refusé ou retiré son accord. */
  readonly refused = input(false);
  readonly sending = input(false);
  readonly text = model('');
  readonly sendMessage = output<string>();
  readonly chooseTemplate = output<void>();

  private readonly box = viewChild<ElementRef<HTMLTextAreaElement>>('box');

  readonly canSend = computed(() => !!this.text().trim() && !this.sending());
  readonly untilText = computed(() => {
    const until = this.window()?.until;
    if (!until) return null;
    const d = new Date(until);
    const hour = d.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    return d.toDateString() === new Date().toDateString() ? hour : `demain ${hour}`;
  });
  readonly reason = computed(() => {
    switch (this.window()?.state) {
      case 'NOT_LINKED': return 'L’agence n’a pas encore relié son numéro WhatsApp : aucun message ne peut partir d’Atlas.';
      case 'NO_PHONE': return 'Ce dossier n’a pas de numéro de téléphone.';
      default: return 'Le client ne vous a pas écrit sur WhatsApp dans les dernières 24 h : WhatsApp n’accepte qu’un modèle.';
    }
  });

  grow(): void {
    const el = this.box()?.nativeElement;
    if (!el) return;
    el.style.height = 'auto';
    el.style.height = `${el.scrollHeight}px`;
  }

  onEnter(event: KeyboardEvent): void {
    if (event.shiftKey) return;
    event.preventDefault();
    this.send();
  }

  send(): void {
    if (this.canSend()) this.sendMessage.emit(this.text().trim());
  }
}
