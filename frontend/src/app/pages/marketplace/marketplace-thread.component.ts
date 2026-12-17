import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import type { MarketplaceThread } from '../../services/mandate-api.service';
import { MarketplaceApiService } from '../../services/marketplace-api.service';
import { ConversationThreadComponent, ThreadItem } from '../owner/conversation-thread.component';

/** Échanges avec le propriétaire au sujet d'une proposition. L'ouvrir marque les messages comme lus. */
@Component({
  selector: 'app-marketplace-thread',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, ConversationThreadComponent],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="mk-box" aria-labelledby="mk-thread">
        <h2 class="mk-title" id="mk-thread">Échanges avec le propriétaire</h2>
        @if (thread(); as t) {
          @if (t.masked && !t.closed) {
            <p class="mk-note"><ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon><span>Téléphones et e-mails restent masqués jusqu’à son choix.</span></p>
          }
          @for (id of [t.proposalId]; track id) {
            <app-conversation-thread me="AGENCY" otherName="Propriétaire" [messages]="items()" [closed]="t.closed" [sending]="sending()"
              replyLabel="Écrire au propriétaire" [emptyText]="t.closed ? 'Aucun échange.' : 'Présentez-vous et répondez à ses questions.'" (send)="send($event)"></app-conversation-thread>
          }
        } @else if (failed()) {
          <p role="alert">Les échanges n’ont pas pu être chargés.</p>
          <div><ds-button variant="ghost" size="sm" (dsClick)="load(proposalId())">Réessayer</ds-button></div>
        } @else {
          <ds-skeleton variant="rect" width="100%" height="180px"></ds-skeleton>
        }
      </section>
    </ds-card>
  `,
  styleUrls: ['./marketplace-panels.scss'],
})
export class MarketplaceThreadComponent {
  readonly proposalId = input.required<number>();
  readonly read = output<number>();

  private readonly api = inject(MarketplaceApiService);
  private readonly toast = inject(DsToastService);
  private readonly conversation = viewChild(ConversationThreadComponent);
  readonly thread = signal<MarketplaceThread | null>(null);
  readonly failed = signal(false);
  readonly sending = signal(false);
  readonly items = computed<ThreadItem[]>(() =>
    (this.thread()?.messages ?? []).map(m => ({ id: m.id, author: m.side, body: m.body, at: m.createdAt })));

  constructor() {
    effect(() => {
      const id = this.proposalId();
      untracked(() => this.load(id));
    });
  }

  load(id: number): void {
    this.thread.set(null);
    this.failed.set(false);
    this.api.thread(id).subscribe({
      next: t => {
        if (this.proposalId() !== id) return;
        this.thread.set(t);
        this.read.emit(id);
      },
      error: () => { if (this.proposalId() === id) this.failed.set(true); },
    });
  }

  send(body: string): void {
    const id = this.proposalId();
    this.sending.set(true);
    this.api.send(id, body).subscribe({
      next: t => {
        this.sending.set(false);
        if (this.proposalId() !== id) return;
        this.thread.set(t);
        this.conversation()?.clear();
      },
      error: err => { this.sending.set(false); this.toast.error(serverMessage(err, 'Envoi impossible')); },
    });
  }
}
