import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { DsDialogContentComponent, DsDialogHeaderComponent } from '../design-system';
import { WhatsAppReplyResponse } from '../services/dossier-whatsapp-api.service';
import { WhatsappTemplateSenderComponent } from './whatsapp-template-sender.component';

/** « Envoyer un modèle » de la conversation WhatsApp du dossier. */
@Component({
  selector: 'app-whatsapp-template-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsDialogHeaderComponent, DsDialogContentComponent, WhatsappTemplateSenderComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">Envoyer un modèle WhatsApp</ds-dialog-header>
    <ds-dialog-content>
      <app-whatsapp-template-sender [dossierId]="data.dossierId" [names]="names" (sent)="ref.close($event)"></app-whatsapp-template-sender>
    </ds-dialog-content>
  `,
})
export class WhatsappTemplateDialogComponent {
  readonly data = inject<{ dossierId: number }>(DIALOG_DATA);
  readonly ref = inject<DialogRef<WhatsAppReplyResponse>>(DialogRef);
  readonly names = ['client_follow_up', 'visit_feedback'] as ('client_follow_up' | 'visit_feedback')[];
}
