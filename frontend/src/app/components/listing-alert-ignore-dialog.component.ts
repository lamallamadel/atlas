import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent,
  DsDialogActionsComponent,
  DsDialogContentComponent,
  DsDialogHeaderComponent,
  DsTextareaComponent,
} from '../design-system';
import { LISTING_ALERT_REASON_MAX } from '../services/listing-alert-api.service';

export interface ListingAlertIgnoreData {
  /** Phrase de l'alerte, rappelée au-dessus du motif. */
  title: string;
}

/** Ignorer une alerte de diffusion : le motif est obligatoire (SF-33, EX-AGT-104). Rend le motif saisi. */
@Component({
  selector: 'app-listing-alert-ignore-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsTextareaComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">Ignorer cette alerte ?</ds-dialog-header>
    <ds-dialog-content>
      <div class="ds-form-stack">
        <p class="lai-alert">{{ d.title }}</p>
        <ds-textarea label="Motif" name="reason" [rows]="3" [maxLength]="max" [showCount]="true"
          [ngModel]="reason()" (ngModelChange)="reason.set($event); error.set(null)" [error]="error()"></ds-textarea>
        <p class="lai-hint">Le motif est gardé avec l’alerte, avec votre nom. L’annonce n’est pas modifiée.</p>
      </div>
    </ds-dialog-content>
    <ds-dialog-actions>
      <ds-button variant="ghost" (dsClick)="ref.close()">Annuler</ds-button>
      <ds-button variant="marine" (dsClick)="confirm()">Ignorer l’alerte</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .lai-alert { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .lai-hint { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class ListingAlertIgnoreDialogComponent {
  readonly ref = inject<DialogRef<string>>(DialogRef);
  readonly d = inject<ListingAlertIgnoreData>(DIALOG_DATA);
  readonly max = LISTING_ALERT_REASON_MAX;
  readonly reason = signal('');
  readonly error = signal<string | null>(null);

  confirm(): void {
    const reason = this.reason().trim();
    if (!reason) {
      this.error.set('Indiquez un motif pour ignorer cette alerte.');
      return;
    }
    this.ref.close(reason);
  }
}
