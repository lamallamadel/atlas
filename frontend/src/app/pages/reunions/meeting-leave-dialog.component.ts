import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';

export type MeetingLeaving = 'leave' | 'end';

/** Quitter ne fait sortir que soi ; terminer pour tous se confirme. */
@Component({
  selector: 'app-meeting-leave-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, WriteActionDirective],
  template: `
    <ds-dialog-header (close)="ref.close()"><span>{{ ending() ? 'Terminer la réunion pour tous\u00a0?' : 'Quitter la réunion\u00a0?' }}</span></ds-dialog-header>
    <ds-dialog-content>
      <p class="mq">{{ ending() ? 'Chacun sort de la salle et ne pourra plus y entrer. Le compte rendu s’ouvre ensuite.' : 'Les autres participants continuent sans vous. Vous pourrez revenir tant que la réunion est en cours.' }}</p>
    </ds-dialog-content>
    <ds-dialog-actions align="end">
      @if (ending()) {
        <ds-button variant="ghost" (dsClick)="ending.set(false)">Retour</ds-button>
        <ds-button appWriteAction variant="danger" (dsClick)="ref.close('end')">Terminer pour tous</ds-button>
      } @else {
        <ds-button variant="ghost" (dsClick)="ref.close()">Rester</ds-button>
        @if (data.canEnd) { <ds-button appWriteAction variant="ghost" (dsClick)="ending.set(true)">Terminer pour tous</ds-button> }
        <ds-button variant="danger" (dsClick)="ref.close('leave')">Quitter</ds-button>
      }
    </ds-dialog-actions>
  `,
  styles: [`.mq { margin: 0; }`],
})
export class MeetingLeaveDialogComponent {
  readonly ref = inject<DialogRef<MeetingLeaving>>(DialogRef);
  readonly data = inject<{ canEnd: boolean }>(DIALOG_DATA);
  readonly ending = signal(false);
}
