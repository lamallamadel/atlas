import { DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent } from '../../design-system';
import { MeetingsApiService } from '../../services/meetings-api.service';
import { meetingMessage } from '../../utils/meeting-view';

/** Mène à l'entrée d'une réunion où l'on est invité ; ferme avec son numéro. */
@Component({
  selector: 'app-meeting-code-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent],
  template: `
    <ds-dialog-header (close)="ref.close()"><span>Rejoindre avec un code</span></ds-dialog-header>
    <ds-dialog-content>
      <form class="mc" (ngSubmit)="join()">
        <ds-input label="Code de la réunion" name="mc-code" autocomplete="off" placeholder="K7PM-4XQD" [ngModel]="code()" (ngModelChange)="code.set($event); refusal.set(null)"></ds-input>
        <p class="mc-hint">Le code figure sur la page de la réunion. Il marche seulement pour les membres invités.</p>
        @if (refusal(); as why) { <p class="mc-alert" role="alert">{{ why }}</p> }
        <button type="submit" hidden></button>
      </form>
    </ds-dialog-content>
    <ds-dialog-actions align="end">
      <ds-button variant="ghost" (dsClick)="ref.close()">Annuler</ds-button>
      <ds-button variant="marine" [loading]="busy()" [disabled]="busy()" (dsClick)="join()">Continuer</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .mc { display: grid; gap: var(--ds-space-3); }
    .mc [hidden] { display: none; }
    .mc-hint, .mc-alert { margin: 0; }
    .mc-hint { font-size: 13px; color: var(--ds-text-muted); }
    .mc-alert { padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-error-hl); color: var(--ds-error); }
  `],
})
export class MeetingCodeDialogComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly destroyed = inject(DestroyRef);
  readonly ref = inject<DialogRef<number>>(DialogRef);
  readonly code = signal('');
  readonly busy = signal(false);
  readonly refusal = signal<string | null>(null);

  join(): void {
    if (this.busy()) return;
    const code = this.code().trim();
    if (!code) return this.refusal.set('Entrez le code de la réunion.');
    this.busy.set(true);
    this.api.join(code).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: ({ id }) => this.ref.close(id),
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.refusal.set(meetingMessage(e, 'Le code n’a pas pu être vérifié. Réessayez dans un instant.'));
      },
    });
  }
}
