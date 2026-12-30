import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { DsDialogContentComponent, DsDialogHeaderComponent } from '../design-system';
import { WhatsAppReplyResponse } from '../services/dossier-whatsapp-api.service';
import { WhatsappTemplateSenderComponent } from './whatsapp-template-sender.component';

/** « Modèle » de la conversation WhatsApp : les modèles de l'agence, complétés pour ce client. */
@Component({
  selector: 'app-whatsapp-template-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsDialogHeaderComponent, DsDialogContentComponent, WhatsappTemplateSenderComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">Choisir un modèle</ds-dialog-header>
    <ds-dialog-content>
      <app-whatsapp-template-sender [dossierId]="data.dossierId" (sent)="ref.close($event)" (leave)="ref.close()"></app-whatsapp-template-sender>
    </ds-dialog-content>
  `,
})
export class WhatsappTemplateDialogComponent {
  readonly data = inject<{ dossierId: number }>(DIALOG_DATA);
  readonly ref = inject<DialogRef<WhatsAppReplyResponse>>(DialogRef);
}
