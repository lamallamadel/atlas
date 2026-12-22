import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { DsButtonComponent, DsSwitchComponent, PageHeaderComponent } from '../../design-system';
import { DsIconComponent } from '../../design-system/icons/ds-icon.component';
import { AssistantApiService, AssistantSchedule } from '../../services/assistant-api.service';
import { AssistantService } from '../../services/assistant.service';
import { assistantHtml } from '../../utils/assistant-text';
import { AssistantWhatsAppCardComponent } from './assistant-whatsapp-card.component';

const ICONS: Record<AssistantSchedule['kind'], string> = {
  BRIEF: 'sun',
  VISITES: 'calendar',
  RELANCES: 'clock',
  SEMAINE: 'chart',
};

/**
 * Tâches programmées d'Atlas IA (`/pro/assistant/programmees`) : chacun active les siennes. La page
 * arrive à l'heure dite dans ses conversations, avec une notification et, s'il le veut, un e-mail.
 * « Recevoir maintenant » la prépare tout de suite pour voir à quoi elle ressemble.
 */
@Component({
  selector: 'app-assistant-schedules',
  standalone: true,
  imports: [DsButtonComponent, DsSwitchComponent, DsIconComponent, PageHeaderComponent, AssistantWhatsAppCardComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Atlas IA" [eyebrowLink]="'/pro/assistant'" titleBefore="Tâches" titleAccent="programmées"
        description="Atlas prépare ces pages à heure fixe, à partir de vos dossiers. Elles arrivent dans vos conversations et vos notifications.">
      </ds-page-header>

      @if (error()) {
        <p class="sched-error" role="alert">{{ error() }}</p>
      }
      @if (notice()) {
        <p class="sched-notice" role="status">{{ notice() }}</p>
      }

      <div class="sched-columns">
        <ul class="sched-list" aria-label="Tâches programmées">
          @for (s of schedules(); track s.kind) {
            <li class="sched-item">
              <span class="sched-icon" aria-hidden="true"><ds-icon [name]="$any(icon(s))" [size]="20"></ds-icon></span>
              <div class="sched-text">
                <h2>{{ s.label }}</h2>
                <p>{{ s.description }}</p>
                <p class="sched-when"><ds-icon name="clock" [size]="12" aria-hidden="true"></ds-icon>{{ s.when }}</p>
                @if (!s.available) {
                  <p class="sched-off">Compétence coupée par l’administrateur de l’agence : rien n’est envoyé.</p>
                }
                @if (s.enabled && s.available) {
                  <label class="sched-email">
                    <input type="checkbox" [checked]="s.email" (change)="save(s, true, $any($event.target).checked)" />
                    Recevoir aussi par e-mail
                  </label>
                  <label class="sched-email" [class.sched-email--off]="!whatsappLinked() && !s.whatsapp">
                    <input type="checkbox" [checked]="s.whatsapp" [disabled]="!whatsappLinked() && !s.whatsapp"
                      (change)="save(s, true, s.email, $any($event.target).checked)" />
                    Recevoir aussi par WhatsApp
                    @if (!whatsappLinked() && !s.whatsapp) { <span class="sched-hint">(reliez d’abord votre WhatsApp)</span> }
                  </label>
                }
                <div class="sched-actions">
                  <ds-button variant="ghost" size="sm" prefixIcon="sparkle" [disabled]="!s.available || busy() === s.kind"
                    (dsClick)="runNow(s)">Recevoir maintenant</ds-button>
                  @if (s.lastConversationId) {
                    <ds-button variant="ghost" size="sm" (dsClick)="open(s.lastConversationId)">Dernière page</ds-button>
                  }
                </div>
              </div>
              <ds-switch [checked]="s.enabled" [disabled]="!s.available || busy() === s.kind" [ariaLabel]="s.label"
                (checkedChange)="save(s, $event, s.email)"></ds-switch>
            </li>
          }
        </ul>

        <div class="sched-side">
        <app-assistant-whatsapp-card (linkedChange)="whatsappLinked.set($event)"></app-assistant-whatsapp-card>
        <section class="sched-preview" aria-labelledby="sched-last">
          <h2 id="sched-last">Dernier brief</h2>
          @if (lastBrief(); as b) {
            <p class="sched-preview__title">{{ b.title }}</p>
            <div class="sched-preview__text" [innerHTML]="b.html"></div>
            <ds-button variant="ghost" size="sm" (dsClick)="open(b.id)">Ouvrir la conversation</ds-button>
          } @else {
            <p class="sched-muted">Pas encore de brief. Activez le brief du matin, ou cliquez sur « Recevoir maintenant » pour en voir un.</p>
          }
        </section>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .sched-error { margin: 0; padding: 10px 12px; border-radius: var(--ds-radius-md, 8px); background: var(--ds-error-hl); color: var(--ds-error); }
    .sched-notice { margin: 0; padding: 10px 12px; border-radius: var(--ds-radius-md, 8px); background: var(--ds-marine-hl); color: var(--ds-text); }
    .sched-columns { display: grid; grid-template-columns: minmax(0, 3fr) minmax(0, 2fr); gap: var(--ds-space-6, 24px); align-items: start; }
    .sched-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3, 12px); }
    .sched-item { display: flex; gap: var(--ds-space-3, 12px); align-items: flex-start; padding: var(--ds-space-4, 16px);
      border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); }
    .sched-icon { flex: none; width: 40px; height: 40px; border-radius: 10px; display: grid; place-items: center; background: var(--ds-marine-hl); color: var(--ds-marine); }
    .sched-text { flex: 1; min-width: 0; display: grid; gap: 4px; }
    .sched-text h2 { margin: 0; font-size: var(--ds-text-base, 16px); color: var(--ds-text); }
    .sched-text p { margin: 0; font-size: var(--ds-text-sm, 14px); color: var(--ds-text-muted); line-height: 1.45; }
    .sched-when { display: inline-flex; align-items: center; gap: 6px; }
    .sched-off { color: var(--ds-text) !important; }
    .sched-email { display: inline-flex; align-items: center; gap: 8px; font-size: var(--ds-text-sm, 14px); color: var(--ds-text); cursor: pointer; }
    /* Sur téléphone, toute l'étiquette fait 48 px de haut (zone de toucher) : la case garde sa taille,
       malgré la règle générale de mobile-pwa.css qui agrandit chaque case à 48 px. */
    .sched-email { min-height: 32px; }
    .sched-email input { flex: none; width: 18px; height: 18px; min-width: 18px !important; min-height: 18px !important; margin: 0; accent-color: var(--ds-primary); }
    @media (max-width: 767px) { .sched-email { min-height: 48px; } }
    .sched-side { display: grid; gap: var(--ds-space-4, 16px); align-content: start; }
    .sched-email--off { color: var(--ds-text-muted); cursor: default; }
    .sched-hint { color: var(--ds-text-muted); font-size: var(--ds-text-xs, 12px); }
    .sched-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2, 8px); margin-top: 4px; }
    .sched-preview { display: grid; gap: var(--ds-space-2, 8px); padding: var(--ds-space-4, 16px); border: 1px solid var(--ds-divider);
      border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); }
    .sched-preview h2 { margin: 0; font-size: var(--ds-text-xs, 12px); letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-primary); }
    .sched-preview__title { margin: 0; font-size: var(--ds-text-lg, 18px); font-weight: 700; color: var(--ds-text); }
    .sched-preview__text { font-size: var(--ds-text-sm, 14px); line-height: 1.55; color: var(--ds-text); }
    :host ::ng-deep .sched-preview__text :is(p, ul) { margin: 0 0 var(--ds-space-2, 8px); }
    :host ::ng-deep .sched-preview__text ul { padding-left: 20px; }
    :host ::ng-deep .sched-preview__text li { display: list-item; margin: 0 0 2px; }
    :host ::ng-deep .sched-preview__text a { display: inline; padding: 0; min-width: 0; color: var(--ds-primary); font-weight: 600; text-decoration: underline; text-underline-offset: 2px; }
    .sched-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm, 14px); line-height: 1.5; }
    @media (max-width: 959px) { .sched-columns { grid-template-columns: 1fr; } }
  `],
})
export class AssistantSchedulesComponent implements OnInit {
  private readonly api = inject(AssistantApiService);
  private readonly assistant = inject(AssistantService);
  private readonly sanitizer = inject(DomSanitizer);

  readonly schedules = signal<AssistantSchedule[]>([]);
  readonly busy = signal<string | null>(null);
  readonly error = signal('');
  readonly notice = signal('');
  readonly whatsappLinked = signal(false);
  readonly brief = signal<{ id: number; title: string; html: SafeHtml } | null>(null);
  readonly lastBrief = computed(() => this.brief());

  ngOnInit(): void {
    this.load();
  }

  icon(s: AssistantSchedule): string {
    return ICONS[s.kind];
  }

  save(s: AssistantSchedule, enabled: boolean, email: boolean, whatsapp?: boolean): void {
    this.busy.set(s.kind);
    this.error.set('');
    this.notice.set('');
    this.api.setSchedule(s.kind, enabled, email, whatsapp).subscribe({
      next: (saved) => {
        this.busy.set(null);
        this.schedules.update((list) => list.map((x) => (x.kind === saved.kind ? saved : x)));
      },
      error: () => {
        this.busy.set(null);
        this.schedules.update((list) => list.map((x) => ({ ...x })));
        this.error.set(`« ${s.label} » n’a pas pu être enregistrée. Réessayez.`);
      },
    });
  }

  runNow(s: AssistantSchedule): void {
    this.busy.set(s.kind);
    this.error.set('');
    this.notice.set('');
    this.api.runSchedule(s.kind).subscribe({
      next: (r) => {
        this.busy.set(null);
        this.notice.set(r.message);
        if (r.conversationId) {
          this.assistant.openConversation(r.conversationId);
          this.load();
        }
      },
      error: () => {
        this.busy.set(null);
        this.error.set('La page n’a pas pu être préparée. Réessayez.');
      },
    });
  }

  open(id: number): void {
    this.assistant.openConversation(id);
  }

  private load(): void {
    this.api.schedules().subscribe({
      next: (list) => {
        this.schedules.set(list);
        const brief = list.find((s) => s.kind === 'BRIEF');
        if (brief?.lastConversationId) this.loadBrief(brief.lastConversationId);
      },
      error: () => this.error.set('Les tâches programmées n’ont pas pu être lues. Réessayez.'),
    });
  }

  private loadBrief(id: number): void {
    this.api.get(id).subscribe({
      next: (c) => {
        const text = c.messages.find((m) => m.role === 'ASSISTANT')?.content ?? '';
        // assistantHtml échappe tout le texte avant de rendre gras, listes et liens /pro/.
        this.brief.set({ id: c.id, title: c.title, html: this.sanitizer.bypassSecurityTrustHtml(assistantHtml(text)) });
      },
      error: () => this.brief.set(null),
    });
  }
}
