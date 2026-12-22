import { Component, ElementRef, HostListener, OnDestroy, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { NavigationEnd, Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { filter } from 'rxjs/operators';
import { DsButtonComponent } from '../design-system';
import { DsIconComponent } from '../design-system/icons/ds-icon.component';
import {
  AssistantApiService,
  AssistantConversation,
  AssistantAction,
  AssistantMention,
  AssistantMessage,
  AssistantPage,
} from '../services/assistant-api.service';
import { AssistantService } from '../services/assistant.service';
import { AssistantSuggestionState, ghostStyle } from '../services/assistant-suggestion';
import {
  ACCEPTED,
  AttachmentError,
  MAX_FILES,
  PreparedFile,
  listProblem,
  prepareFile,
  sizeText,
} from '../utils/assistant-attachments';
import { AssistantActionCardComponent } from './assistant-action-card.component';
import { assistantHtml, assistantPageOf } from '../utils/assistant-text';

interface ShownMessage extends AssistantMessage {
  html: SafeHtml | null;
}

/** Questions proposées sur un panneau vide : ce que l'assistant sait lire à l'étape 1. */
const SUGGESTIONS = [
  'Quels dossiers n’ont pas eu de contact depuis une semaine ?',
  'Qu’ai-je à l’agenda demain ?',
  'Crée-moi une tâche pour rappeler mes nouveaux clients demain',
];
const SUGGESTIONS_PAGE: Record<AssistantPage['type'], string[]> = {
  dossier: ['Résume ce dossier', 'Prépare une relance WhatsApp', 'Planifie une visite demain à 10 h'],
  annonce: ['Résume cette annonce', 'Combien de dossiers sont liés à ce bien ?'],
};

/**
 * Atlas IA : la pastille « Demander à Atlas » et le panneau à droite (plein écran sur téléphone).
 * L'assistant lit les données de l'agence avec les droits de la personne connectée ; il n'envoie
 * et ne modifie rien à cette étape.
 */
@Component({
  selector: 'app-assistant-panel',
  standalone: true,
  imports: [FormsModule, DsButtonComponent, DsIconComponent, AssistantActionCardComponent],
  template: `
    @if (!service.open()) {
      @if (!onAssistantPage()) {
      <button type="button" class="assistant-pill" (click)="service.openPanel()" aria-keyshortcuts="Alt+A"
        title="Demander à Atlas (Alt+A)">
        <ds-icon name="sparkle" [size]="20" aria-hidden="true"></ds-icon>
        <span>Demander à Atlas</span>
      </button>
      }
    } @else {
      <section class="assistant-panel" role="dialog" aria-modal="false" aria-labelledby="assistant-title">
        <header class="assistant-head">
          <span class="assistant-mark" aria-hidden="true"><ds-icon name="sparkle" [size]="20"></ds-icon></span>
          <h2 id="assistant-title" class="assistant-title">Atlas IA</h2>
          <ds-button variant="icon" size="sm" ariaLabel="Nouvelle conversation" title="Nouvelle conversation"
            (dsClick)="newConversation()">
            <ds-icon name="plus" [size]="20"></ds-icon>
          </ds-button>
          <ds-button variant="icon" size="sm" [ariaLabel]="view() === 'history' ? 'Revenir à la conversation' : 'Historique'"
            [title]="view() === 'history' ? 'Revenir à la conversation' : 'Historique'" (dsClick)="toggleHistory()">
            <ds-icon [name]="view() === 'history' ? 'sparkle' : 'clock'" [size]="20"></ds-icon>
          </ds-button>
          <ds-button variant="icon" size="sm" ariaLabel="Fermer l’assistant" title="Fermer (Échap)" (dsClick)="service.closePanel()">
            <ds-icon name="close" [size]="20"></ds-icon>
          </ds-button>
        </header>

        @if (view() === 'history') {
          <div class="assistant-history">
            <label class="history-search">
              <ds-icon name="search" [size]="16" aria-hidden="true"></ds-icon>
              <span class="sr-only">Chercher dans l’historique</span>
              <input type="search" [ngModel]="historyQuery()" (ngModelChange)="searchHistory($event)"
                placeholder="Chercher dans vos conversations" />
            </label>
            @if (history().length === 0) {
              <p class="assistant-muted">{{ historyQuery() ? 'Aucune conversation ne correspond.' : 'Pas encore de conversation.' }}</p>
            }
            <ul class="history-list">
              @for (c of history(); track c.id) {
                <li class="history-item" [class.history-item--current]="c.id === conversationId()">
                  @if (renaming() === c.id) {
                    <form class="history-rename" (ngSubmit)="saveRename(c)">
                      <label class="sr-only" [for]="'rename-' + c.id">Nouveau titre</label>
                      <input [id]="'rename-' + c.id" [(ngModel)]="renameText" name="title" maxlength="200" />
                      <ds-button nativeType="submit" size="sm">Enregistrer</ds-button>
                      <ds-button variant="ghost" size="sm" (dsClick)="renaming.set(null)">Annuler</ds-button>
                    </form>
                  } @else {
                    <button type="button" class="history-open" (click)="openConversation(c.id)">
                      <span class="history-title">{{ c.title }}</span>
                      <span class="history-date">{{ dateOf(c.updatedAt) }}</span>
                    </button>
                    <ds-button variant="icon" size="sm" [ariaLabel]="'Renommer « ' + c.title + ' »'" (dsClick)="startRename(c)">
                      <ds-icon name="edit" [size]="16"></ds-icon>
                    </ds-button>
                    <ds-button variant="icon" size="sm" [ariaLabel]="'Supprimer « ' + c.title + ' »'" (dsClick)="remove(c)">
                      <ds-icon name="trash" [size]="16"></ds-icon>
                    </ds-button>
                  }
                </li>
              }
            </ul>
          </div>
        } @else {
          <div class="assistant-body" #scroller>
            @if (messages().length === 0) {
              <div class="assistant-empty">
                <p class="assistant-hello">Bonjour, que voulez-vous savoir ?</p>
                <p class="assistant-muted">Atlas IA lit vos dossiers, annonces, agenda et chiffres, avec vos droits. Il prépare messages, tâches et rendez-vous : rien n’est fait sans votre confirmation.</p>
                <ul class="assistant-suggestions" aria-label="Questions proposées">
                  @for (s of suggestions(); track s) {
                    <li><button type="button" class="suggestion" (click)="ask(s)">{{ s }}</button></li>
                  }
                </ul>
              </div>
            }
            @for (m of messages(); track m.id) {
              @if (m.role === 'USER') {
                <div class="msg msg--user">
                  @if (m.attachments?.length) {
                    <ul class="msg-files" aria-label="Pièces jointes">
                      @for (f of m.attachments; track $index) {
                        <li><ds-icon [name]="f.kind === 'PDF' ? 'file-pdf' : 'image'" [size]="12" aria-hidden="true"></ds-icon>{{ f.name }}</li>
                      }
                    </ul>
                  }
                  <p>{{ m.content }}</p>
                </div>
              } @else {
                <div class="msg msg--assistant">
                  <div class="msg-text" [innerHTML]="m.html"></div>
                  @if (m.consulted.length) {
                    <p class="msg-consulted">A consulté : {{ m.consulted.join(', ') }}</p>
                  }
                  @for (card of m.actions ?? []; track card.id) {
                    <app-assistant-action-card [action]="card" (changed)="updateCard($event)"></app-assistant-action-card>
                  }
                </div>
              }
            }
            @if (busy()) {
              <p class="msg msg--assistant msg--wait" role="status">Atlas IA cherche…</p>
            }
            @if (error()) {
              <p class="assistant-error" role="alert">{{ error() }}</p>
            }
          </div>

          <form class="assistant-input" (ngSubmit)="ask(text)" (dragover)="onDragOver($event)" (dragleave)="dragging.set(false)"
            (drop)="onDrop($event)" [class.assistant-input--drop]="dragging()">
            @if (files().length || preparing()) {
              <ul class="assistant-files" aria-label="Fichiers joints à la question">
                @for (f of files(); track $index) {
                  <li class="assistant-chip">
                    <ds-icon [name]="f.kind === 'PDF' ? 'file-pdf' : 'image'" [size]="12" aria-hidden="true"></ds-icon>
                    <span class="file-name">{{ f.name }}</span> <span class="file-size">{{ sizeText(f.size) }}</span>
                    <button type="button" class="chip-remove" (click)="removeFile($index)" [attr.aria-label]="'Retirer ' + f.name">
                      <ds-icon name="close" [size]="12" aria-hidden="true"></ds-icon>
                    </button>
                  </li>
                }
                @if (preparing()) {
                  <li class="assistant-chip" role="status">Préparation du fichier…</li>
                }
              </ul>
            }
            @if (page() || mentions().length) {
              <div class="assistant-chips">
                @if (page(); as p) {
                  <span class="assistant-chip">
                    {{ p.type === 'dossier' ? 'Dossier' : 'Annonce' }} n° {{ p.id }}
                    <button type="button" class="chip-remove" (click)="pageDismissed.set(true)"
                      aria-label="Ne pas utiliser cette page comme contexte">
                      <ds-icon name="close" [size]="12" aria-hidden="true"></ds-icon>
                    </button>
                  </span>
                }
                @for (m of mentions(); track m.type + m.id) {
                  <span class="assistant-chip">
                    &#64;{{ m.label }}
                    <button type="button" class="chip-remove" (click)="removeMention(m)" [attr.aria-label]="'Retirer ' + m.label">
                      <ds-icon name="close" [size]="12" aria-hidden="true"></ds-icon>
                    </button>
                  </span>
                }
              </div>
            }
            @if (mentionOptions().length) {
              <ul class="mention-list" role="listbox" id="assistant-mentions" aria-label="Citer un dossier ou une annonce">
                @for (o of mentionOptions(); track o.type + o.id; let i = $index) {
                  <li role="option" [attr.aria-selected]="i === mentionIndex()" [id]="'mention-' + i"
                    [class.mention--active]="i === mentionIndex()" tabindex="-1" (mousedown)="$event.preventDefault()"
                    (click)="pickMention(o)" (keydown.enter)="pickMention(o)">
                    <span class="mention-type">{{ o.type === 'dossier' ? 'Dossier' : 'Annonce' }}</span> {{ o.label }}
                  </li>
                }
              </ul>
            }
            <div class="assistant-row">
              <label class="sr-only" for="assistant-text">Votre question</label>
              <div class="ghost-field">
                <textarea id="assistant-text" #input [(ngModel)]="text" name="text" rows="2" maxlength="4000"
                  placeholder="Demander, préparer, analyser… @ pour citer un dossier" (ngModelChange)="onTextChange()"
                  (keydown)="onKeydown($event)" (blur)="suggestion.clear()" (scroll)="ghostScroll($event)" role="combobox" aria-autocomplete="list"
                  [attr.aria-expanded]="mentionOptions().length > 0" aria-controls="assistant-mentions"
                  [attr.aria-describedby]="suggestion.completion() ? 'assistant-suggestion' : null"
                  [attr.aria-activedescendant]="mentionOptions().length ? 'mention-' + mentionIndex() : null"></textarea>
                @if (suggestion.completion() && !mentionOptions().length) {
                  <div class="ghost" aria-hidden="true" [style]="ghostStyle(input)"><span class="ghost-typed">{{ text }}</span><wbr><span class="ghost-rest">{{ suggestion.completion() }}</span><kbd class="ghost-key">Tab</kbd></div>
                  <span class="sr-only" id="assistant-suggestion">Suggestion : {{ text }}{{ suggestion.completion() }}. Tab pour l’ajouter.</span>
                }
              </div>
              <input #fileInput type="file" class="sr-only" [accept]="accepted" multiple tabindex="-1" aria-hidden="true"
                (change)="onFilesPicked($event)" />
              <ds-button variant="icon" size="sm" ariaLabel="Joindre un PDF ou une photo" [disabled]="busy() || files().length >= maxFiles"
                (dsClick)="fileInput.click()">
                <ds-icon name="paperclip" [size]="16"></ds-icon>
              </ds-button>
              <ds-button nativeType="submit" variant="copper" size="sm" ariaLabel="Envoyer" [disabled]="busy() || preparing() || (!text.trim() && !files().length)">
                <ds-icon name="send" [size]="16"></ds-icon>
              </ds-button>
            </div>
          </form>
        }
      </section>
    }
  `,
  styles: [`
    :host { display: contents; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    /* Au centre en bas : les coins sont pris par les actions rapides du dossier et les guides. */
    .assistant-pill {
      position: fixed; z-index: 1003; bottom: var(--ds-space-6, 24px); left: 50%; transform: translateX(-50%);
      display: inline-flex; align-items: center; gap: var(--ds-space-2, 8px);
      padding: 10px 18px; border-radius: 999px; border: 1px solid var(--ds-marine);
      background: var(--ds-marine); color: var(--ds-text-inverse);
      font: 600 var(--ds-text-sm, 14px)/1.2 var(--ds-font-body, inherit); cursor: pointer;
      box-shadow: var(--ds-shadow-lg);
    }
    .assistant-pill:hover { background: var(--ds-marine-hover); }
    .assistant-pill:focus-visible { outline: 2px solid var(--ds-primary); outline-offset: 3px; }
    .assistant-pill ds-icon { color: var(--ds-primary-hl, var(--ds-primary)); }

    .assistant-panel {
      /* Sous la barre du haut (recherche, notifications restent accessibles), au-dessus des boutons flottants. */
      position: fixed; z-index: 9100; top: 64px; right: 0; bottom: 0; width: 420px; max-width: 100vw;
      display: flex; flex-direction: column; background: var(--ds-surface);
      border-left: 1px solid var(--ds-divider); box-shadow: var(--ds-shadow-lg);
    }
    .assistant-head {
      display: flex; align-items: center; gap: var(--ds-space-1, 4px);
      padding: var(--ds-space-3, 12px) var(--ds-space-4, 16px); border-bottom: 1px solid var(--ds-divider);
    }
    .assistant-mark {
      display: inline-grid; place-items: center; width: 30px; height: 30px; border-radius: 8px;
      background: var(--ds-primary-subtle); color: var(--ds-primary);
    }
    .assistant-title { flex: 1; margin: 0 0 0 var(--ds-space-2, 8px); font: 600 18px/1.2 var(--ds-font-display, serif); color: var(--ds-text); }

    .assistant-body { flex: 1; overflow-y: auto; padding: var(--ds-space-4, 16px); display: flex; flex-direction: column; gap: var(--ds-space-3, 12px); }
    .assistant-empty { margin-top: var(--ds-space-6, 24px); }
    .assistant-hello { margin: 0 0 var(--ds-space-2, 8px); font: 600 22px/1.3 var(--ds-font-display, serif); color: var(--ds-text); }
    .assistant-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm, 14px); line-height: 1.5; }
    .assistant-suggestions { list-style: none; margin: var(--ds-space-4, 16px) 0 0; padding: 0; display: grid; gap: var(--ds-space-2, 8px); }
    .suggestion {
      display: block; width: 100%; text-align: left; padding: 10px 12px; border-radius: var(--ds-radius-md, 8px);
      border: 1px solid var(--ds-divider); background: var(--ds-bg); color: var(--ds-text);
      font: inherit; font-size: var(--ds-text-sm, 14px); cursor: pointer;
    }
    .suggestion:hover { border-color: var(--ds-primary); }
    .suggestion:focus-visible, .history-open:focus-visible, .chip-remove:focus-visible {
      outline: 2px solid var(--ds-primary); outline-offset: 2px;
    }

    .msg { margin: 0; max-width: 92%; font-size: var(--ds-text-sm, 14px); line-height: 1.55; }
    .msg--user {
      align-self: flex-end; padding: 8px 12px; border-radius: 12px 12px 2px 12px;
      background: var(--ds-marine-hl); color: var(--ds-text); white-space: pre-wrap;
    }
    .msg--user p { margin: 0; }
    .msg-files { list-style: none; margin: 0 0 6px; padding: 0; display: flex; flex-wrap: wrap; gap: 4px 10px; font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .msg-files li { display: inline-flex; align-items: center; gap: 4px; }
    .assistant-files { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: 6px; }
    .file-name { max-width: 180px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .file-size { color: var(--ds-text-muted); font-weight: 400; }
    .assistant-input--drop { outline: 2px dashed var(--ds-primary); outline-offset: -4px; }
    .msg--assistant { align-self: flex-start; color: var(--ds-text); }
    /* Le texte de la réponse est inséré par [innerHTML] : ses balises n'ont pas l'attribut du composant. */
    :host ::ng-deep .msg-text :is(p, ul) { margin: 0 0 var(--ds-space-2, 8px); }
    :host ::ng-deep .msg-text ul { padding-left: 20px; }
    :host ::ng-deep .msg-text li { margin: 0 0 2px; }
    :host ::ng-deep .msg-text a { display: inline; padding: 0; color: var(--ds-primary); font-weight: 600; text-decoration: underline; text-underline-offset: 2px; }
    .msg-consulted { margin: var(--ds-space-1, 4px) 0 0; font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .msg--wait { color: var(--ds-text-muted); font-style: italic; }
    .assistant-error {
      margin: 0; padding: 10px 12px; border-radius: var(--ds-radius-md, 8px);
      background: var(--ds-error-hl); color: var(--ds-error); font-size: var(--ds-text-sm, 14px);
    }

    .assistant-input { border-top: 1px solid var(--ds-divider); padding: var(--ds-space-3, 12px) var(--ds-space-4, 16px); display: grid; gap: var(--ds-space-2, 8px); }
    .assistant-chips { display: flex; flex-wrap: wrap; gap: 6px; }
    .mention-list { list-style: none; margin: 0; padding: 4px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md, 8px);
      background: var(--ds-surface); box-shadow: var(--ds-shadow-lg); max-height: 220px; overflow-y: auto; }
    .mention-list li { padding: 8px 10px; border-radius: var(--ds-radius-sm, 6px); cursor: pointer; font-size: var(--ds-text-sm, 14px); color: var(--ds-text); }
    .mention-list li.mention--active, .mention-list li:hover { background: var(--ds-primary-subtle); }
    .mention-type { font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); margin-right: 6px; }
    .assistant-chip {
      justify-self: start; display: inline-flex; align-items: center; gap: 6px; padding: 3px 6px 3px 10px;
      border-radius: 999px; background: var(--ds-primary-subtle); color: var(--ds-text); font-size: var(--ds-text-xs, 12px); font-weight: 600;
    }
    .chip-remove { display: inline-grid; place-items: center; width: 20px; height: 20px; border: 0; border-radius: 50%; background: transparent; color: inherit; cursor: pointer; }
    .assistant-row { display: flex; align-items: flex-end; gap: var(--ds-space-2, 8px); }
    .assistant-row textarea {
      flex: 1; resize: none; padding: 10px 12px; border-radius: var(--ds-radius-md, 8px);
      border: 1px solid var(--ds-border, var(--ds-divider)); background: var(--ds-bg); color: var(--ds-text); font: inherit; font-size: var(--ds-text-sm, 14px);
    }
    .assistant-row textarea:focus { outline: 2px solid var(--ds-primary); outline-offset: 1px; }
    .ghost-field { position: relative; flex: 1; display: flex; min-width: 0; }
    .ghost {
      position: absolute; inset: 0; pointer-events: none; overflow: hidden;
      white-space: pre-wrap; overflow-wrap: break-word;
    }
    .ghost-typed { color: transparent; }
    .ghost-rest { color: var(--ds-text-muted); }
    .ghost-key {
      margin-left: 6px; padding: 0 5px; border: 1px solid var(--ds-divider); border-radius: 4px;
      font: inherit; font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); background: var(--ds-surface, var(--ds-bg));
    }

    .assistant-history { flex: 1; overflow-y: auto; padding: var(--ds-space-4, 16px); display: grid; align-content: start; gap: var(--ds-space-3, 12px); }
    .history-search {
      display: flex; align-items: center; gap: 8px; padding: 0 12px; border-radius: var(--ds-radius-md, 8px);
      border: 1px solid var(--ds-border, var(--ds-divider)); background: var(--ds-bg); color: var(--ds-text-muted);
    }
    .history-search input { flex: 1; border: 0; background: transparent; padding: 10px 0; color: var(--ds-text); font: inherit; font-size: var(--ds-text-sm, 14px); }
    .history-search input:focus { outline: none; }
    .history-search:focus-within { outline: 2px solid var(--ds-primary); outline-offset: 1px; }
    .history-list { list-style: none; margin: 0; padding: 0; display: grid; gap: 2px; }
    .history-item { display: flex; align-items: center; gap: 2px; border-radius: var(--ds-radius-md, 8px); }
    .history-item--current { background: var(--ds-primary-subtle); }
    .history-open { flex: 1; min-width: 0; display: grid; gap: 2px; text-align: left; padding: 8px 10px; border: 0; background: transparent; color: var(--ds-text); font: inherit; cursor: pointer; border-radius: var(--ds-radius-md, 8px); }
    .history-open:hover { background: var(--ds-bg); }
    .history-title { font-size: var(--ds-text-sm, 14px); font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .history-date { font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .history-rename { flex: 1; display: flex; gap: 6px; align-items: center; }
    .history-rename input { flex: 1; min-width: 0; padding: 6px 8px; border-radius: var(--ds-radius-sm, 6px); border: 1px solid var(--ds-border, var(--ds-divider)); background: var(--ds-bg); color: var(--ds-text); font: inherit; }

    @media (max-width: 959px) {
      .assistant-pill { bottom: calc(72px + var(--ds-space-3, 12px) + env(safe-area-inset-bottom)); }
      .assistant-panel { top: 0; width: 100vw; border-left: 0; z-index: 9700; }
    }
    @media (prefers-reduced-motion: no-preference) {
      .assistant-panel { animation: slideIn 0.18s ease-out; }
      @keyframes slideIn { from { transform: translateX(24px); opacity: 0; } to { transform: none; opacity: 1; } }
    }
  `],
})
export class AssistantPanelComponent implements OnDestroy {
  readonly service = inject(AssistantService);
  private readonly api = inject(AssistantApiService);
  private readonly router = inject(Router);
  private readonly sanitizer = inject(DomSanitizer);

  private readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');
  private readonly input = viewChild<ElementRef<HTMLTextAreaElement>>('input');

  readonly view = signal<'chat' | 'history'>('chat');
  readonly messages = signal<ShownMessage[]>([]);
  readonly conversationId = signal<number | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly history = signal<AssistantConversation[]>([]);
  readonly historyQuery = signal('');
  readonly renaming = signal<number | null>(null);
  readonly url = signal(this.router.url);
  readonly pageDismissed = signal(false);
  /** L'accueil d'Atlas IA a sa propre saisie : pas de pastille par-dessus. */
  readonly onAssistantPage = computed(() => this.url().split(/[?#]/)[0].startsWith('/pro/assistant'));
  readonly page = computed(() => (this.pageDismissed() ? null : assistantPageOf(this.url())));
  readonly suggestions = computed(() => {
    const p = this.page();
    return p ? SUGGESTIONS_PAGE[p.type] : SUGGESTIONS;
  });

  readonly suggestion = new AssistantSuggestionState(this.api);
  readonly ghostStyle = ghostStyle;
  readonly mentions = signal<AssistantMention[]>([]);
  /** Fichiers joints à la prochaine question ; lus par le modèle puis oubliés. */
  readonly files = signal<PreparedFile[]>([]);
  readonly preparing = signal(false);
  readonly dragging = signal(false);
  readonly accepted = ACCEPTED;
  readonly maxFiles = MAX_FILES;
  readonly sizeText = sizeText;
  readonly mentionOptions = signal<AssistantMention[]>([]);
  readonly mentionIndex = signal(0);
  private mentionQuery = '';
  private mentionTimer: ReturnType<typeof setTimeout> | null = null;

  text = '';
  renameText = '';
  private readonly subs = new Subscription();
  private searchTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    this.subs.add(
      this.router.events.pipe(filter((e) => e instanceof NavigationEnd)).subscribe(() => {
        this.url.set(this.router.url);
        this.pageDismissed.set(false);
      }),
    );
    effect(() => {
      if (!this.service.open()) return;
      const pending = this.service.pendingQuery();
      const send = this.service.pendingSend();
      const conversation = this.service.pendingConversation();
      if (conversation != null) {
        this.service.pendingConversation.set(null);
        untracked(() => this.openConversation(conversation));
      }
      if (pending) {
        this.service.pendingQuery.set('');
        this.service.pendingSend.set(false);
        if (send) {
          // Nouvelle conversation pour une question venue de l'accueil.
          untracked(() => {
            this.newConversation();
            this.ask(pending);
          });
        } else {
          this.text = pending;
        }
      }
      setTimeout(() => this.input()?.nativeElement.focus());
    });
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
    if (this.searchTimer) clearTimeout(this.searchTimer);
    if (this.mentionTimer) clearTimeout(this.mentionTimer);
    this.suggestion.destroy();
  }

  /** La suggestion suit le défilement de la zone de saisie. */
  ghostScroll(event: Event): void {
    const ghost = (event.target as HTMLElement).parentElement?.querySelector('.ghost');
    if (ghost) ghost.scrollTop = (event.target as HTMLElement).scrollTop;
  }

  @HostListener('document:keydown', ['$event'])
  onKey(event: KeyboardEvent): void {
    if (event.altKey && (event.key === 'a' || event.key === 'A')) {
      event.preventDefault();
      this.service.togglePanel();
    } else if (event.key === 'Escape' && this.service.open() && !event.defaultPrevented) {
      this.service.closePanel();
    }
  }

  onKeydown(event: KeyboardEvent): void {
    const options = this.mentionOptions();
    if (!options.length && this.suggestion.completion()) {
      if (event.key === 'Tab' && !event.shiftKey) {
        const done = this.suggestion.accept(this.text);
        if (done !== null) {
          event.preventDefault();
          this.text = done;
          this.onTextChange();
          return;
        }
      }
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        this.suggestion.clear();
        return;
      }
    }
    if (options.length) {
      if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        event.preventDefault();
        const step = event.key === 'ArrowDown' ? 1 : -1;
        this.mentionIndex.set((this.mentionIndex() + step + options.length) % options.length);
        return;
      }
      if (event.key === 'Enter' || event.key === 'Tab') {
        event.preventDefault();
        this.pickMention(options[this.mentionIndex()]);
        return;
      }
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        this.mentionOptions.set([]);
        return;
      }
    }
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.ask(this.text);
    }
  }

  /** « @mot » en fin de saisie : propose les dossiers et annonces qui correspondent. */
  onTextChange(): void {
    this.suggestion.update(this.text, this.page());
    const m = /(?:^|\s)@([^\s@]{2,40})$/.exec(this.text);
    if (this.mentionTimer) clearTimeout(this.mentionTimer);
    if (!m) {
      this.mentionQuery = '';
      this.mentionOptions.set([]);
      return;
    }
    const q = m[1];
    this.mentionQuery = q;
    this.mentionTimer = setTimeout(() => {
      this.api.mentionCandidates(q).subscribe((list) => {
        if (this.mentionQuery !== q) return;
        const taken = new Set(this.mentions().map((x) => x.type + x.id));
        this.mentionOptions.set(list.filter((x) => !taken.has(x.type + x.id)).slice(0, 8));
        this.mentionIndex.set(0);
      });
    }, 200);
  }

  pickMention(option: AssistantMention): void {
    this.text = this.text.replace(/@[^\s@]*$/, '@' + option.label + ' ');
    if (this.mentions().length < 5) this.mentions.update((list) => [...list, option]);
    this.mentionOptions.set([]);
    this.mentionQuery = '';
    setTimeout(() => this.input()?.nativeElement.focus());
  }

  onFilesPicked(event: Event): void {
    const input = event.target as HTMLInputElement;
    void this.addFiles(Array.from(input.files ?? []));
    input.value = '';
  }

  onDragOver(event: DragEvent): void {
    if (!event.dataTransfer?.types.includes('Files')) return;
    event.preventDefault();
    this.dragging.set(true);
  }

  onDrop(event: DragEvent): void {
    this.dragging.set(false);
    if (!event.dataTransfer?.files.length) return;
    event.preventDefault();
    void this.addFiles(Array.from(event.dataTransfer.files));
  }

  async addFiles(picked: File[]): Promise<void> {
    if (!picked.length) return;
    this.error.set('');
    if (this.files().length + picked.length > MAX_FILES) {
      this.error.set('Trois fichiers au plus par question.');
      return;
    }
    this.preparing.set(true);
    try {
      const ready: PreparedFile[] = [];
      for (const f of picked) ready.push(await prepareFile(f));
      const all = [...this.files(), ...ready];
      const problem = listProblem(all);
      if (problem) {
        this.error.set(problem);
      } else {
        this.files.set(all);
      }
    } catch (e) {
      this.error.set(e instanceof AttachmentError ? e.message : 'Le fichier n’a pas pu être lu.');
    } finally {
      this.preparing.set(false);
      setTimeout(() => this.input()?.nativeElement.focus());
    }
  }

  removeFile(index: number): void {
    this.files.update((list) => list.filter((_, i) => i !== index));
  }

  removeMention(option: AssistantMention): void {
    this.mentions.update((list) => list.filter((x) => !(x.type === option.type && x.id === option.id)));
  }

  /** Une carte confirmée ou annulée remplace l'ancienne dans la conversation. */
  updateCard(updated: AssistantAction): void {
    this.messages.update((list) =>
      list.map((m) => (m.actions?.some((a) => a.id === updated.id)
        ? { ...m, actions: m.actions.map((a) => (a.id === updated.id ? updated : a)) }
        : m)),
    );
  }

  ask(raw: string): void {
    const attached = this.files();
    const question = raw.trim() || (attached.length ? (attached.length > 1 ? 'Résume ces fichiers.' : 'Résume ce fichier.') : '');
    if (!question || this.busy() || this.preparing()) return;
    this.busy.set(true);
    this.error.set('');
    this.text = '';
    this.suggestion.clear();
    const pendingId = -Date.now();
    const shownFiles = attached.map(({ name, kind, size }) => ({ name, kind, size }));
    this.messages.update((list) => [...list, this.shown({ id: pendingId, role: 'USER', content: question, consulted: [], createdAt: '', attachments: shownFiles })]);
    this.scrollDown();
    const cited = this.mentions();
    this.mentions.set([]);
    this.files.set([]);
    this.api.ask(question, this.conversationId(), this.page(), cited, attached).subscribe({
      next: (reply) => {
        this.conversationId.set(reply.conversation.id);
        this.messages.update((list) => [...list.filter((m) => m.id !== pendingId), this.shown(reply.question), this.shown(reply.answer)]);
        this.busy.set(false);
        this.scrollDown();
      },
      error: (err: HttpErrorResponse) => {
        this.messages.update((list) => list.filter((m) => m.id !== pendingId));
        this.text = raw.trim();
        this.mentions.set(cited);
        this.files.set(attached);
        this.error.set(this.errorText(err));
        this.busy.set(false);
      },
    });
  }

  newConversation(): void {
    this.view.set('chat');
    this.conversationId.set(null);
    this.messages.set([]);
    this.error.set('');
    setTimeout(() => this.input()?.nativeElement.focus());
  }

  toggleHistory(): void {
    if (this.view() === 'history') {
      this.view.set('chat');
      return;
    }
    this.view.set('history');
    this.loadHistory();
  }

  searchHistory(q: string): void {
    this.historyQuery.set(q);
    if (this.searchTimer) clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.loadHistory(), 250);
  }

  openConversation(id: number): void {
    this.api.get(id).subscribe({
      next: (c) => {
        this.conversationId.set(c.id);
        this.messages.set(c.messages.map((m) => this.shown(m)));
        this.error.set('');
        this.view.set('chat');
        this.scrollDown();
      },
      error: () => this.loadHistory(),
    });
  }

  startRename(c: AssistantConversation): void {
    this.renameText = c.title;
    this.renaming.set(c.id);
  }

  saveRename(c: AssistantConversation): void {
    const title = this.renameText.trim();
    if (!title) return;
    this.api.rename(c.id, title).subscribe(() => {
      this.renaming.set(null);
      this.loadHistory();
    });
  }

  remove(c: AssistantConversation): void {
    if (!confirm(`Supprimer la conversation « ${c.title} » ?`)) return;
    this.api.remove(c.id).subscribe(() => {
      if (c.id === this.conversationId()) {
        this.conversationId.set(null);
        this.messages.set([]);
      }
      this.loadHistory();
    });
  }

  /** Les liens d'une réponse sont des pages Atlas : on les ouvre sans recharger l'application. */
  @HostListener('click', ['$event'])
  followLink(event: MouseEvent): void {
    const link = (event.target as HTMLElement | null)?.closest('.msg-text a');
    const href = link?.getAttribute('href');
    if (!href || !href.startsWith('/pro/')) return;
    event.preventDefault();
    this.router.navigateByUrl(href);
    if (window.matchMedia?.('(max-width: 959px)').matches) this.service.closePanel();
  }

  dateOf(iso: string): string {
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  }

  private loadHistory(): void {
    this.api.list(this.historyQuery()).subscribe({ next: (list) => this.history.set(list), error: () => this.history.set([]) });
  }

  private shown(m: AssistantMessage): ShownMessage {
    // assistantHtml échappe tout le texte avant de rendre gras, listes et liens /pro/.
    const html = m.role === 'ASSISTANT' ? this.sanitizer.bypassSecurityTrustHtml(assistantHtml(m.content)) : null;
    return { ...m, html };
  }

  private errorText(err: HttpErrorResponse): string {
    const code = (err.error && (err.error.code || err.error.error)) || '';
    if (err.status === 503 || code === 'ASSISTANT_UNAVAILABLE') {
      return 'L’assistant ne répond pas pour le moment. Réessayez dans un instant.';
    }
    const detail = (err.error && err.error.detail) || '';
    if (detail === 'ATTACHMENT_UNSUPPORTED') {
      return 'Le modèle d’Atlas IA ne lit pas encore ce fichier. Posez la question sans lui, ou collez le passage utile.';
    }
    if (err.status === 413 || detail === 'ATTACHMENT_TOO_LARGE') return 'Les fichiers dépassent 10 Mo en tout (5 Mo par photo).';
    if (err.status === 415 || detail === 'ATTACHMENT_TYPE') return 'Atlas IA lit les PDF et les photos JPEG, PNG ou WebP.';
    if (String(detail).startsWith('ATTACHMENT_')) return 'Un fichier joint n’a pas pu être lu. Retirez-le ou joignez-le de nouveau.';
    if (err.status === 403) return 'L’assistant n’est pas activé pour votre agence.';
    if (err.status === 429) return 'Votre agence a utilisé tous les messages d’Atlas IA de ce mois.';
    if (err.status === 400) return 'Question trop longue ou vide.';
    return 'La question n’a pas pu être envoyée. Réessayez.';
  }

  private scrollDown(): void {
    setTimeout(() => {
      const el = this.scroller()?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}
