import {
  Component,
  OnInit,
  OnDestroy,
  ElementRef,
  AfterViewChecked,
  HostListener,
  viewChild
} from '@angular/core';
import { Subject } from 'rxjs';
import { takeUntil } from 'rxjs/operators';
import { AiAgentService, AgentMessage, AgentAction } from '../services/ai-agent.service';
import { DsIconComponent } from '../design-system/icons/ds-icon.component';
import { FormsModule } from '@angular/forms';
import { AsyncPipe } from '@angular/common';

/**
 * AiAgentPanelComponent — Atlas 2026 Phase 2
 *
 * Floating conversational AI panel (bottom-right).
 * Opens from CMD+K or the toolbar button.
 * Renders user/agent bubbles, typing indicator, and quick-action chips.
 *
 * Usage (in app-layout.component.html):
 *   <app-ai-agent-panel></app-ai-agent-panel>
 */
@Component({
    selector: 'app-ai-agent-panel',
    template: `
    @if ((panelOpen$ | async) === false) {
      <div
        class="ai-panel-fab"
        (click)="openPanel()"
        (keydown.enter)="openPanel()"
        (keydown.space)="$event.preventDefault(); openPanel()"
        tabindex="0"
        role="button"
        aria-label="Ouvrir l'assistant IA"
        title="Assistant IA (Alt+A)">
        <ds-icon name="sparkle" [size]="24" class="fab-icon"></ds-icon>
      </div>
    }
    
    @if (panelOpen$ | async) {
      <div
        class="ai-panel glass-card-elevated"
        role="dialog"
        aria-modal="false"
        aria-label="Assistant IA Atlas"
        aria-labelledby="ai-panel-title">
        <!-- Header -->
        <div class="ai-panel-header">
          <div class="ai-panel-title-group">
            <div class="ai-panel-avatar">
              <ds-icon name="sparkle" [size]="20"></ds-icon>
            </div>
            <div style="display: flex; align-items: center; gap: 8px;">
              <div>
                <div class="ai-panel-title" id="ai-panel-title">Atlas IA</div>
                <div class="ai-panel-status">
                  <span class="status-dot"></span>
                  En ligne
                </div>
              </div>
              <ds-icon
                name="help-circle"
                [size]="16"
                class="help-hint"
                title="Modèle de langage (LLM) spécialisé dans l'immobilier, capable d'exécuter des actions métier via le microservice agent-service.">
              </ds-icon>
            </div>
          </div>
          <div class="ai-panel-actions">
            <button
              type="button"
              class="ai-icon-btn"
              (click)="clearConversation()"
              title="Effacer la conversation"
              aria-label="Effacer la conversation">
              <ds-icon name="trash" [size]="20"></ds-icon>
            </button>
            <button
              type="button"
              class="ai-icon-btn"
              (click)="closePanel()"
              title="Fermer l'assistant (Esc)"
              aria-label="Fermer l'assistant IA">
              <ds-icon name="close" [size]="20"></ds-icon>
            </button>
          </div>
        </div>
        <!-- Welcome message if no messages -->
        @if ((messages$ | async)?.length === 0) {
          <div class="ai-panel-welcome">
            <div class="welcome-icon">
              <ds-icon name="sparkle" [size]="40"></ds-icon>
            </div>
            <h3 class="welcome-title">Bonjour ! Je suis Atlas IA</h3>
            <p class="welcome-text">
              Dites-moi ce que vous cherchez en langage naturel.<br>
              Je peux naviguer, rechercher, créer et envoyer des messages pour vous.
            </p>
            <div class="welcome-examples">
              @for (ex of examples; track ex) {
                <button
                  class="example-chip"
                  (click)="submitExample(ex)"
                  type="button">
                  {{ ex }}
                </button>
              }
            </div>
          </div>
        }
        <!-- Conversation -->
        @if ((messages$ | async)?.length! > 0) {
          <div
            class="ai-panel-conversation"
            #conversationEl
            aria-live="polite"
            aria-label="Conversation avec l'assistant">
            @for (msg of messages$ | async; track trackById($index, msg)) {
              <div
                class="message-row"
                [class.user-row]="msg.role === 'user'"
                [class.agent-row]="msg.role === 'agent'">
                <!-- Agent avatar -->
                @if (msg.role === 'agent' && !msg.isTyping) {
                  <div class="agent-avatar">
                    <ds-icon name="sparkle" [size]="16"></ds-icon>
                  </div>
                }
                <!-- Typing indicator -->
                @if (msg.isTyping) {
                  <div class="typing-bubble" aria-label="L'agent analyse votre demande">
                    <span></span><span></span><span></span>
                  </div>
                }
                <!-- Message bubble -->
                @if (!msg.isTyping) {
                  <div
                    class="message-bubble"
                    [class.user-bubble]="msg.role === 'user'"
                    [class.agent-bubble]="msg.role === 'agent'"
                    [innerHTML]="formatMessage(msg.content)">
                  </div>
                }
                <!-- Action chips -->
                @if (msg.role === 'agent' && msg.actions?.length && !msg.isTyping) {
                  <div class="action-chips">
                    @for (action of msg.actions; track action) {
                      <button
                        class="action-chip"
                        (click)="executeAction(action)"
                        type="button">
                        <ds-icon [name]="$any(action.icon)" [size]="16"></ds-icon>
                        {{ action.label }}
                      </button>
                    }
                  </div>
                }
              </div>
            }
          </div>
        }
        <!-- Input -->
        <div class="ai-panel-input">
          <textarea
            #inputEl
            class="ai-input"
            [(ngModel)]="inputValue"
            (keydown)="onKeyDown($event)"
            (input)="onInput()"
            placeholder="Ex: Trouve des T3 à Casablanca sous 2M MAD…"
            rows="1"
            aria-label="Message pour l'assistant IA"
            aria-multiline="true">
          </textarea>
          <button
            class="send-btn"
            [class.active]="inputValue.trim().length > 0"
            [disabled]="!inputValue.trim()"
            (click)="submit()"
            aria-label="Envoyer la demande à l'agent">
            <ds-icon name="send" [size]="20"></ds-icon>
          </button>
        </div>
        <div class="ai-panel-hint">
          <kbd>Enter</kbd> pour envoyer &nbsp;·&nbsp; <kbd>Shift+Enter</kbd> pour nouvelle ligne
        </div>
      </div>
    }
    `,
    styles: [`
    /* ── FAB button ───────────────────────────────────────── */
    .ai-panel-fab {
      position: fixed;
      bottom: 24px;
      right: 24px;
      width: 52px;
      height: 52px;
      border-radius: 50%;
      background: linear-gradient(135deg, var(--ds-marine), var(--ds-primary));
      color: var(--ds-text-inverse);
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: pointer;
      z-index: 8000;
      box-shadow: 0 4px 20px color-mix(in srgb, var(--ds-marine) 40%, transparent);
      transition: transform 0.2s cubic-bezier(0.34, 1.56, 0.64, 1),
                  box-shadow 0.2s ease;
      animation: fabIn 0.4s cubic-bezier(0.34, 1.56, 0.64, 1);
    }
    .ai-panel-fab:hover {
      transform: scale(1.1);
      box-shadow: 0 6px 28px color-mix(in srgb, var(--ds-marine) 55%, transparent);
    }
    .ai-panel-fab .fab-icon {
      animation: rotateStar 8s linear infinite;
    }
    @keyframes fabIn {
      from { transform: scale(0) rotate(-90deg); opacity: 0; }
      to   { transform: scale(1) rotate(0deg);   opacity: 1; }
    }
    @keyframes rotateStar {
      0%   { transform: rotate(0deg); }
      100% { transform: rotate(360deg); }
    }

    /* ── Panel ────────────────────────────────────────────── */
    .ai-panel {
      position: fixed;
      bottom: 24px;
      right: 24px;
      width: 380px;
      max-width: calc(100vw - 32px);
      max-height: 560px;
      border-radius: 16px;
      display: flex;
      flex-direction: column;
      z-index: 8001;
      overflow: hidden;
      animation: panelIn 0.25s cubic-bezier(0.16, 1, 0.3, 1);
      border: 1px solid rgba(255,255,255,0.15);
    }
    @keyframes panelIn {
      from { transform: translateY(20px) scale(0.95); opacity: 0; }
      to   { transform: translateY(0)    scale(1);    opacity: 1; }
    }

    /* ── Header ───────────────────────────────────────────── */
    .ai-panel-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 12px 8px 12px 16px;
      background: linear-gradient(135deg, var(--ds-marine-hl), var(--ds-primary-hl));
      border-bottom: 1px solid rgba(255,255,255,0.1);
      flex-shrink: 0;
    }
    .ai-panel-title-group {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .ai-panel-avatar {
      width: 36px;
      height: 36px;
      border-radius: 50%;
      background: linear-gradient(135deg, var(--ds-marine), var(--ds-primary));
      display: flex;
      align-items: center;
      justify-content: center;
      color: var(--ds-text-inverse);
      flex-shrink: 0;
    }
    .help-hint {
      color: rgba(255, 255, 255, 0.7);
      cursor: help;
    }
    .ai-icon-btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 32px;
      height: 32px;
      padding: 0;
      border: none;
      background: transparent;
      color: var(--ds-text-muted);
      border-radius: 50%;
      cursor: pointer;
      transition: background 0.15s ease, color 0.15s ease;
    }
    .ai-icon-btn:hover {
      background: rgba(0, 0, 0, 0.06);
      color: var(--ds-text);
    }
    .ai-icon-btn:focus-visible {
      outline: 2px solid var(--ds-marine);
      outline-offset: 2px;
    }
    .ai-panel-title {
      font-family: 'Urbanist', sans-serif;
      font-size: 0.9375rem;
      font-weight: 700;
      color: var(--ds-text);
      line-height: 1.2;
    }
    .ai-panel-status {
      display: flex;
      align-items: center;
      gap: 5px;
      font-size: 0.6875rem;
      color: var(--ds-text-muted);
    }
    .status-dot {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: var(--ds-success);
      animation: pulse 2s ease-in-out infinite;
    }
    @keyframes pulse {
      0%, 100% { opacity: 1; }
      50% { opacity: 0.4; }
    }
    .ai-panel-actions {
      display: flex;
      gap: 2px;
    }

    /* ── Welcome ──────────────────────────────────────────── */
    .ai-panel-welcome {
      flex: 1;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      padding: 24px 20px;
      text-align: center;
      gap: 8px;
    }
    .welcome-icon {
      color: var(--ds-primary);
      opacity: 0.85;
    }
    .welcome-title {
      font-family: 'Urbanist', sans-serif;
      font-size: 1rem;
      font-weight: 700;
      color: var(--ds-text);
      margin: 4px 0 0;
    }
    .welcome-text {
      font-size: 0.8125rem;
      color: var(--ds-text-muted);
      line-height: 1.5;
      margin: 0 0 8px;
    }
    .welcome-examples {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      justify-content: center;
    }
    .example-chip {
      border: 1px solid color-mix(in srgb, var(--ds-primary) 25%, transparent);
      background: color-mix(in srgb, var(--ds-primary) 6%, transparent);
      color: var(--ds-primary);
      padding: 5px 12px;
      border-radius: 999px;
      font-size: 0.75rem;
      cursor: pointer;
      font-family: 'Urbanist', sans-serif;
      transition: all 0.15s ease;
    }
    .example-chip:hover {
      background: color-mix(in srgb, var(--ds-primary) 14%, transparent);
      transform: translateY(-1px);
    }

    /* ── Conversation ─────────────────────────────────────── */
    .ai-panel-conversation {
      flex: 1;
      overflow-y: auto;
      padding: 16px 14px;
      display: flex;
      flex-direction: column;
      gap: 12px;
      scroll-behavior: smooth;
    }
    .ai-panel-conversation::-webkit-scrollbar {
      width: 4px;
    }
    .ai-panel-conversation::-webkit-scrollbar-thumb {
      background: rgba(0,0,0,0.12);
      border-radius: 4px;
    }
    .message-row {
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .user-row {
      align-items: flex-end;
    }
    .agent-row {
      align-items: flex-start;
    }
    .agent-avatar {
      width: 26px;
      height: 26px;
      border-radius: 50%;
      background: linear-gradient(135deg, var(--ds-marine), var(--ds-primary));
      display: flex;
      align-items: center;
      justify-content: center;
      color: var(--ds-text-inverse);
      flex-shrink: 0;
      margin-bottom: 2px;
    }
    .message-bubble {
      max-width: 85%;
      padding: 10px 14px;
      border-radius: 14px;
      font-size: 0.8125rem;
      line-height: 1.5;
      word-break: break-word;
    }
    .user-bubble {
      background: linear-gradient(135deg, var(--ds-marine), var(--ds-primary));
      color: var(--ds-text-inverse);
      border-bottom-right-radius: 4px;
    }
    .agent-bubble {
      background: var(--ds-surface-dynamic);
      color: var(--ds-text);
      border-bottom-left-radius: 4px;
    }

    /* ── Typing indicator ─────────────────────────────────── */
    .typing-bubble {
      display: flex;
      align-items: center;
      gap: 4px;
      padding: 10px 14px;
      background: var(--ds-surface-dynamic);
      border-radius: 14px;
      border-bottom-left-radius: 4px;
    }
    .typing-bubble span {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: var(--ds-text-faint);
      animation: typingBounce 1.2s ease-in-out infinite;
    }
    .typing-bubble span:nth-child(2) { animation-delay: 0.2s; }
    .typing-bubble span:nth-child(3) { animation-delay: 0.4s; }
    @keyframes typingBounce {
      0%, 60%, 100% { transform: translateY(0); }
      30% { transform: translateY(-6px); }
    }

    /* ── Action chips ─────────────────────────────────────── */
    .action-chips {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      max-width: 90%;
    }
    .action-chip {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 4px 10px 4px 7px;
      border: 1px solid color-mix(in srgb, var(--ds-marine) 20%, transparent);
      background: color-mix(in srgb, var(--ds-marine) 6%, transparent);
      color: var(--ds-marine);
      border-radius: 999px;
      font-size: 0.7rem;
      cursor: pointer;
      font-family: 'Urbanist', sans-serif;
      font-weight: 500;
      transition: all 0.15s ease;
    }
    .action-chip:hover {
      background: color-mix(in srgb, var(--ds-marine) 14%, transparent);
      transform: translateY(-1px);
    }

    /* ── Input ────────────────────────────────────────────── */
    .ai-panel-input {
      display: flex;
      align-items: flex-end;
      gap: 8px;
      padding: 10px 12px;
      border-top: 1px solid var(--ds-divider);
      flex-shrink: 0;
    }
    .ai-input {
      flex: 1;
      border: none;
      outline: none;
      resize: none;
      background: transparent;
      font-family: 'Urbanist', sans-serif;
      font-size: 0.875rem;
      color: var(--ds-text);
      line-height: 1.4;
      max-height: 96px;
      overflow-y: auto;
    }
    .ai-input::placeholder {
      color: var(--ds-text-faint);
      font-size: 0.8125rem;
    }
    .send-btn {
      width: 36px;
      height: 36px;
      border-radius: 50%;
      border: none;
      background: var(--ds-divider);
      color: var(--ds-text-faint);
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: not-allowed;
      transition: all 0.2s ease;
      flex-shrink: 0;
    }
    .send-btn.active {
      background: linear-gradient(135deg, var(--ds-marine), var(--ds-primary));
      color: var(--ds-text-inverse);
      cursor: pointer;
      box-shadow: 0 2px 10px color-mix(in srgb, var(--ds-primary) 30%, transparent);
    }
    .send-btn.active:hover {
      transform: scale(1.08);
    }

    /* ── Hint ─────────────────────────────────────────────── */
    .ai-panel-hint {
      text-align: center;
      font-size: 0.6875rem;
      color: var(--ds-text-faint);
      padding: 4px 0 8px;
      flex-shrink: 0;
    }
    .ai-panel-hint kbd {
      background: var(--ds-divider);
      padding: 1px 4px;
      border-radius: 3px;
      font-size: 0.625rem;
    }

    /* ── Dark theme ───────────────────────────────────────── */
    :host-context(.dark-theme) .ai-panel-title { color: #f0f0f0; }
    :host-context(.dark-theme) .ai-panel-header {
      border-bottom-color: rgba(255,255,255,0.06);
    }
    :host-context(.dark-theme) .agent-bubble {
      background: rgba(255,255,255,0.07);
      color: #e0e0e0;
    }
    :host-context(.dark-theme) .typing-bubble {
      background: rgba(255,255,255,0.07);
    }
    :host-context(.dark-theme) .ai-input { color: #e0e0e0; }
    :host-context(.dark-theme) .ai-panel-input {
      border-top-color: rgba(255,255,255,0.08);
    }
    :host-context(.dark-theme) .welcome-title { color: #f0f0f0; }

    /* ── Mobile ───────────────────────────────────────────── */
    /* La barre de navigation du bas (64 px) est affichée jusqu'à 767 px : le bouton passe au-dessus. */
    @media (max-width: 767px) {
      .ai-panel-fab {
        bottom: calc(64px + 16px + env(safe-area-inset-bottom));
        right: 16px;
      }
    }
    @media (max-width: 480px) {
      .ai-panel {
        bottom: 0;
        right: 0;
        width: 100vw;
        max-width: 100vw;
        border-radius: 16px 16px 0 0;
        max-height: 70vh;
      }
    }
  `],
    imports: [DsIconComponent, FormsModule, AsyncPipe]
})
export class AiAgentPanelComponent implements OnInit, OnDestroy, AfterViewChecked {
  readonly conversationEl = viewChild<ElementRef<HTMLDivElement>>('conversationEl');
  readonly inputEl = viewChild<ElementRef<HTMLTextAreaElement>>('inputEl');

  panelOpen$ = this.agentService.panelOpen$;
  messages$ = this.agentService.messages$;
  inputValue = '';
  private shouldScroll = false;
  private destroy$ = new Subject<void>();

  examples = [
    'Trouve des T3 à Casablanca',
    'Crée un dossier pour Ahmed',
    'Envoie un message à M. Alami',
    'Montre les dossiers en cours'
  ];

  constructor(private agentService: AiAgentService) { }

  ngOnInit(): void {
    // Auto-fill query from CMD+K
    this.agentService.pendingQuery$
      .pipe(takeUntil(this.destroy$))
      .subscribe(q => {
        if (q) {
          this.inputValue = q;
          setTimeout(() => {
            this.adjustHeight();
            this.inputEl()?.nativeElement?.focus();
          }, 150);
        }
      });

    // Scroll on new messages
    this.agentService.messages$
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => { this.shouldScroll = true; });
  }

  ngAfterViewChecked(): void {
    if (this.shouldScroll) {
      this.scrollToBottom();
      this.shouldScroll = false;
    }
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.agentService['_panelOpen$']?.value) {
      this.closePanel();
    }
  }

  @HostListener('document:keydown.alt.a', ['$event'])
  onAltA(e: Event): void {
    e.preventDefault();
    this.agentService.togglePanel();
  }

  openPanel(): void { this.agentService.openPanel(); }
  closePanel(): void { this.agentService.closePanel(); }
  clearConversation(): void { this.agentService.clearConversation(); }

  submit(): void {
    const query = this.inputValue.trim();
    if (!query) return;
    this.inputValue = '';
    this.agentService.processQuery(query)
      .pipe(takeUntil(this.destroy$))
      .subscribe();
    setTimeout(() => this.adjustHeight(), 0);
  }

  submitExample(ex: string): void {
    this.inputValue = ex;
    this.submit();
  }

  onKeyDown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.submit();
    }
  }

  onInput(): void {
    this.adjustHeight();
  }

  executeAction(action: AgentAction): void {
    action.handler();
    this.closePanel();
  }

  formatMessage(content: string): string {
    // Markdown-lite: ** → bold, * → italic, newlines → <br>
    return content
      .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
      .replace(/\*(.+?)\*/g, '<em>$1</em>')
      .replace(/\n/g, '<br>');
  }

  trackById(_: number, msg: AgentMessage): string {
    return msg.id;
  }

  private adjustHeight(): void {
    const ta = this.inputEl()?.nativeElement;
    if (!ta) return;
    ta.style.height = 'auto';
    ta.style.height = Math.min(ta.scrollHeight, 96) + 'px';
  }

  private scrollToBottom(): void {
    const el = this.conversationEl()?.nativeElement;
    if (el) el.scrollTop = el.scrollHeight;
  }
}
