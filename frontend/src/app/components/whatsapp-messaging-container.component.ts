import { ChangeDetectorRef, Component, OnInit, OnDestroy, inject, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Subject, interval } from 'rxjs';
import { takeUntil } from 'rxjs/operators';
import { MessageApiService, MessageResponse, MessageChannel } from '../services/message-api.service';
import { WhatsappThreadComponent } from './whatsapp-thread.component';
import { WhatsappMessageInputComponent } from './whatsapp-message-input.component';
import { DsDialogService, DsProgressBarComponent, DsToastService } from '../design-system';
import { DossierWhatsAppApiService, WhatsAppReplyResponse, WhatsAppWindow } from '../services/dossier-whatsapp-api.service';
import { serverMessage } from './annonce-publication-panel.component';
import { WhatsappTemplateDialogComponent } from './whatsapp-template-dialog.component';

@Component({
  selector: 'app-whatsapp-messaging-container',
  standalone: true,
  templateUrl: './whatsapp-messaging-container.component.html',
  styleUrls: ['./whatsapp-messaging-container.component.css'],
  imports: [
    CommonModule, 
    WhatsappThreadComponent,
    WhatsappMessageInputComponent,
    DsProgressBarComponent
  ]
})
export class WhatsappMessagingContainerComponent implements OnInit, OnDestroy {
  private messageApiService = inject(MessageApiService);
  private toastService = inject(DsToastService);
  private whatsAppApi = inject(DossierWhatsAppApiService);
  private dialogs = inject(DsDialogService);
  private cdr = inject(ChangeDetectorRef);

  readonly dossierId = input.required<number>();
  readonly consentGranted = input<boolean>(false);
  /** Un message est parti : le dossier relit ses échanges. */
  readonly sent = output<void>();

  messages: MessageResponse[] = [];
  isSyncing = false;
  loading = false;
  sending = false;
  isOnline = true;
  window: WhatsAppWindow | null = null;
  draft = '';

  private destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.loadMessages();
    this.loadWindow();

    // Poll for new messages every 10 seconds
    interval(10000)
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => {
        this.syncMessages();
      });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadMessages(): void {
    this.loading = true;
    this.messageApiService.list({ 
      dossierId: this.dossierId(), 
      channel: MessageChannel.WHATSAPP, 
      size: 50, 
      sort: 'timestamp,desc' 
    })
    .subscribe({
      next: (response) => {
        this.cdr.markForCheck();
        this.messages = response.content;
        this.loading = false;
      },
      error: (err) => {
        this.cdr.markForCheck();
        console.error('Error loading WhatsApp messages:', err);
        this.loading = false;
        this.toastService.error('Erreur lors du chargement des messages');
      }
    });
  }

  syncMessages(): void {
    if (this.isSyncing) return;
    
    this.isSyncing = true;
    this.messageApiService.list({ 
      dossierId: this.dossierId(), 
      channel: MessageChannel.WHATSAPP, 
      size: 20, 
      sort: 'timestamp,desc' 
    })
    .subscribe({
      next: (response) => {
        this.cdr.markForCheck();
        const existingIds = new Set(this.messages.map(m => m.id));
        const newMessages = response.content.filter(m => !existingIds.has(m.id));
        
        if (newMessages.length > 0) {
          this.messages = [...newMessages, ...this.messages];
          // Le client vient peut-être d'écrire : la réponse libre s'ouvre.
          this.loadWindow();
        }
        this.isSyncing = false;
      },
      error: () => {
        this.cdr.markForCheck();
        this.cdr.markForCheck();
        this.isSyncing = false;
      }
    });
  }

  onMessageAction(event: any): void {
    // Basic implementation for message actions
    if (event.action === 'retry') {
      this.onSendMessage(event.message?.content ?? '');
    }
  }

  /** Fil de discussion dans l'ordre de lecture : le plus ancien en haut. */
  get threadMessages(): MessageResponse[] {
    if (this.sortedFor !== this.messages) {
      const at = (m: MessageResponse) => new Date(m.timestamp || m.createdAt).getTime();
      this.sorted = [...this.messages].sort((a, b) => at(a) - at(b));
      this.sortedFor = this.messages;
    }
    return this.sorted;
  }
  private sorted: MessageResponse[] = [];
  private sortedFor: MessageResponse[] | null = null;

  private loadWindow(): void {
    this.whatsAppApi.window(this.dossierId()).subscribe({
      next: (w) => { this.window = w; this.cdr.markForCheck(); },
      error: () => undefined,
    });
  }

  /** Modèles de l'agence, complétés pour ce client. */
  openTemplates(): void {
    this.dialogs
      .open<WhatsAppReplyResponse>(WhatsappTemplateDialogComponent, { width: '620px', data: { dossierId: this.dossierId() } })
      .closed.subscribe((r) => {
        if (!r) return;
        this.loadMessages();
        this.sent.emit();
      });
  }

  /** Envoi réel au client : file des messages sortants, puis rechargement du fil. */
  onSendMessage(content: string): void {
    if (!content.trim() || this.sending) return;
    this.sending = true;
    this.whatsAppApi.reply(this.dossierId(), content.trim()).subscribe({
      next: () => {
        this.cdr.markForCheck();
        this.sending = false;
        this.draft = '';
        this.toastService.success('Message envoyé à WhatsApp');
        this.loadMessages();
        this.sent.emit();
      },
      error: (err: unknown) => {
        this.cdr.markForCheck();
        this.sending = false;
        this.toastService.error(serverMessage(err, 'Le message n’est pas parti.'));
        this.loadWindow();
      }
    });
  }

}
