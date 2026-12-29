import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DialogRef } from '@angular/cdk/dialog';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent,
  DsDialogActionsComponent,
  DsDialogContentComponent,
  DsDialogHeaderComponent,
  DsInputComponent,
} from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { OwnerApiService } from '../../services/owner-api.service';

/**
 * Suppression de son compte par le propriétaire (R-PROP-14) : ce qui part et ce qui reste, puis un
 * code reçu par téléphone. Se ferme avec `true` une fois le compte supprimé.
 */
@Component({
  selector: 'app-owner-delete-account-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">Supprimer mon compte</ds-dialog-header>
    <ds-dialog-content>
      <div class="ds-form-stack">
        <p class="da-text"><strong>Effacé tout de suite, sans retour possible :</strong> votre nom et votre numéro,
          vos annonces et leurs photos, vos contacts et vos messages. Vos demandes aux agences sont annulées et vos
          visiteurs prévenus que leur visite n'aura pas lieu.</p>
        <p class="da-text"><strong>Conservé :</strong> vos mandats terminés avec la fiche du bien, et ce que vous avez
          transmis à une agence sous mandat.</p>
        @if (phone(); as p) {
          <p class="da-text" role="status">Un code vient d'être envoyé au {{ p }}.</p>
          <ds-input label="Code reçu" name="code" autocomplete="one-time-code" [(ngModel)]="code"></ds-input>
          <div><ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="sendCode()">Recevoir un nouveau code</ds-button></div>
        }
        @if (error(); as e) { <p class="da-error" role="alert">{{ e }}</p> }
      </div>
    </ds-dialog-content>
    <ds-dialog-actions>
      <ds-button variant="ghost" (dsClick)="ref.close()">Garder mon compte</ds-button>
      @if (phone()) {
        <ds-button variant="danger" [loading]="busy()" [disabled]="busy() || !code().trim()" (dsClick)="confirm()">Supprimer définitivement</ds-button>
      } @else {
        <ds-button variant="marine" [loading]="busy()" [disabled]="busy()" (dsClick)="sendCode()">Recevoir un code</ds-button>
      }
    </ds-dialog-actions>
  `,
  styles: [`
    .da-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .da-error { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-error); }
  `],
})
export class OwnerDeleteAccountDialogComponent {
  readonly ref = inject<DialogRef<boolean>>(DialogRef);
  private readonly api = inject(OwnerApiService);

  /** Numéro masqué où le code est parti ; vide avant l'envoi. */
  readonly phone = signal<string | null>(null);
  readonly code = signal('');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  sendCode(): void {
    if (this.busy()) return;
    this.start();
    this.api.startAccountDeletion().subscribe({
      next: r => { this.busy.set(false); this.code.set(''); this.phone.set(r.phone); },
      error: err => this.fail(err, 'Envoi du code impossible, réessayez.'),
    });
  }

  confirm(): void {
    if (this.busy() || !this.code().trim()) return;
    this.start();
    this.api.deleteAccount(this.code().trim()).subscribe({
      next: () => this.ref.close(true),
      error: err => this.fail(err, "La suppression n'a pas abouti, réessayez."),
    });
  }

  private start(): void {
    this.busy.set(true);
    this.error.set(null);
  }

  private fail(err: unknown, fallback: string): void {
    this.busy.set(false);
    this.error.set(serverMessage(err, fallback));
  }
}
