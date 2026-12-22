import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsButtonComponent, PageHeaderComponent } from '../../design-system';
import { DsIconComponent } from '../../design-system/icons/ds-icon.component';
import { AccountApiService } from '../../services/account-api.service';
import {
  AssistantApiService,
  AssistantConversation,
  AssistantSkill,
  AssistantTodayCard,
} from '../../services/assistant-api.service';
import { AssistantService } from '../../services/assistant.service';
import { AssistantSuggestionState, ghostStyle } from '../../services/assistant-suggestion';

/**
 * Accueil d'Atlas IA (`/pro/assistant`) : saisie, compétences de l'agence, « À traiter
 * aujourd'hui » tiré des données de l'utilisateur, conversations récentes. Une question part dans
 * le panneau de l'assistant, qui reste ouvert quand on change de page.
 */
@Component({
  selector: 'app-assistant-home',
  standalone: true,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsIconComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Atlas IA" titleBefore="Bonjour" [titleAccent]="firstName()"
        description="Posez une question sur vos dossiers, ou laissez Atlas préparer vos relances et vos visites.">
        <ng-container slot="actions">
          <a class="home-link" routerLink="/pro/assistant/programmees">
            <ds-icon name="clock" [size]="16" aria-hidden="true"></ds-icon>Programmées
          </a>
          <a class="home-link" routerLink="/pro/assistant/competences">
            <ds-icon name="settings" [size]="16" aria-hidden="true"></ds-icon>Compétences
          </a>
        </ng-container>
      </ds-page-header>

      <form class="home-ask" (ngSubmit)="ask(question)">
        <label class="sr-only" for="home-question">Votre question à Atlas IA</label>
        <div class="ghost-field">
          <textarea #q id="home-question" name="question" rows="3" maxlength="4000" [(ngModel)]="question"
            (ngModelChange)="suggestion.update(question)" (blur)="suggestion.clear()" (scroll)="ghostScroll($event)"
            [attr.aria-describedby]="suggestion.completion() ? 'home-suggestion' : null"
            placeholder="Par exemple : quels clients relancer aujourd’hui ?" (keydown)="onKeydown($event)"></textarea>
          @if (suggestion.completion()) {
            <div class="ghost" aria-hidden="true" [style]="ghostStyle(q)"><span class="ghost-typed">{{ question }}</span><wbr><span class="ghost-rest">{{ suggestion.completion() }}</span><kbd class="ghost-key">Tab</kbd></div>
            <span class="sr-only" id="home-suggestion">Suggestion : {{ question }}{{ suggestion.completion() }}. Tab pour l’ajouter.</span>
          }
        </div>
        <div class="home-ask__bar">
          <span class="home-hint">Entrée pour envoyer · Tab pour accepter la suggestion · @ dans le panneau pour citer un dossier</span>
          <ds-button nativeType="submit" variant="copper" prefixIcon="send" [disabled]="!question.trim()">Demander</ds-button>
        </div>
      </form>

      @if (skills().length) {
        <section aria-labelledby="home-skills">
          <h2 id="home-skills" class="home-h2">Compétences</h2>
          <ul class="home-skills">
            @for (s of skills(); track s.code) {
              <li>
                <button type="button" class="home-skill" (click)="ask(s.prompt)" [title]="s.description">
                  <span class="home-skill__icon" aria-hidden="true"><ds-icon [name]="$any(s.icon)" [size]="24"></ds-icon></span>
                  <span>{{ s.label }}</span>
                </button>
              </li>
            }
          </ul>
        </section>
      }

      <div class="home-columns">
        <section aria-labelledby="home-today" class="home-today">
          <h2 id="home-today" class="home-h2">À traiter aujourd’hui</h2>
          @if (todayError()) {
            <p class="home-muted" role="status">Impossible de lire vos dossiers pour le moment.</p>
          } @else if (today() === null) {
            <p class="home-muted" role="status">Lecture de vos dossiers…</p>
          } @else if (today()!.length === 0) {
            <p class="home-muted">Rien en retard : pas de relance en attente, de visite ni de tâche en retard aujourd’hui.</p>
          } @else {
            <ul class="home-cards">
              @for (c of today(); track c.kind) {
                <li class="home-card">
                  <span class="home-card__icon" aria-hidden="true"><ds-icon [name]="$any(c.icon)" [size]="20"></ds-icon></span>
                  <h3>{{ c.title }}</h3>
                  <p>{{ c.detail }}</p>
                  <ds-button variant="ghost" size="sm" prefixIcon="sparkle" (dsClick)="ask(c.prompt)">{{ c.action }}</ds-button>
                </li>
              }
            </ul>
          }
        </section>

        <section aria-labelledby="home-recent" class="home-recent">
          <h2 id="home-recent" class="home-h2">Conversations récentes</h2>
          @if (recent().length === 0) {
            <p class="home-muted">Vos conversations avec Atlas IA apparaîtront ici.</p>
          } @else {
            <ul class="home-recent__list">
              @for (c of recent(); track c.id) {
                <li><button type="button" (click)="reopen(c.id)">{{ c.title }}</button></li>
              }
            </ul>
          }
        </section>
      </div>

      <p class="home-muted home-note">
        Atlas IA ne voit que les dossiers que vous pouvez ouvrir. Il ne fait rien sans votre confirmation.
        @if (usageText()) { <br />{{ usageText() }} }
      </p>
    </div>
  `,
  styles: [`
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .home-link + .home-link { margin-left: var(--ds-space-2, 8px); }
    .home-link { display: inline-flex; align-items: center; gap: 6px; color: var(--ds-text); font-weight: 600; text-decoration: none;
      padding: 8px 12px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md, 8px); background: var(--ds-surface); }
    .home-link:hover { border-color: var(--ds-primary); }
    .home-ask { display: grid; gap: var(--ds-space-2, 8px); padding: var(--ds-space-4, 16px); border: 1px solid var(--ds-divider);
      border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); box-shadow: var(--ds-shadow-sm); }
    .home-ask textarea { resize: vertical; border: 0; background: transparent; color: var(--ds-text); font: inherit; font-size: var(--ds-text-base, 16px); }
    .home-ask textarea:focus { outline: none; }
    .ghost-field { position: relative; display: grid; }
    .ghost { position: absolute; inset: 0; pointer-events: none; overflow: hidden;
      white-space: pre-wrap; overflow-wrap: break-word; }
    .ghost-typed { color: transparent; }
    .ghost-rest { color: var(--ds-text-muted); }
    .ghost-key { margin-left: 6px; padding: 0 5px; border: 1px solid var(--ds-divider); border-radius: 4px;
      font: inherit; font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .home-ask:focus-within { border-color: var(--ds-primary); }
    .home-ask__bar { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3, 12px); flex-wrap: wrap; }
    .home-hint { font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .home-h2 { margin: 0 0 var(--ds-space-3, 12px); font-size: var(--ds-text-lg, 18px); font-weight: 700; color: var(--ds-text); }
    .home-skills { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2, 8px); }
    .home-skill { display: flex; flex-direction: column; align-items: center; gap: 8px; width: 128px; padding: 8px 4px; border: 0;
      border-radius: var(--ds-radius-md, 8px); background: transparent; color: var(--ds-text); font: inherit; font-size: var(--ds-text-sm, 14px);
      font-weight: 600; line-height: 1.3; cursor: pointer; text-align: center; }
    .home-skill:hover .home-skill__icon { background: var(--ds-primary-subtle); color: var(--ds-primary); }
    .home-skill:focus-visible { outline: 2px solid var(--ds-primary); outline-offset: 2px; }
    .home-skill__icon { width: 56px; height: 56px; border-radius: 50%; display: grid; place-items: center; background: var(--ds-marine-hl); color: var(--ds-marine); }
    .home-columns { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 1fr); gap: var(--ds-space-6, 24px); align-items: start; }
    .home-cards { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-4, 16px); }
    .home-card { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-2, 8px); padding: var(--ds-space-4, 16px);
      border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); }
    .home-card h3 { margin: 0; font-size: var(--ds-text-base, 16px); color: var(--ds-text); }
    .home-card p { margin: 0; flex: 1; color: var(--ds-text-muted); font-size: var(--ds-text-sm, 14px); line-height: 1.5; }
    .home-card__icon { width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; background: var(--ds-primary-subtle); color: var(--ds-primary); }
    .home-today, .home-recent, .home-recent__list li { min-width: 0; }
    .home-recent__list { list-style: none; margin: 0; padding: 0; display: grid; gap: 2px; }
    .home-recent__list button { display: block; width: 100%; text-align: left; padding: 8px 10px; border: 0; border-radius: var(--ds-radius-md, 8px); background: transparent;
      color: var(--ds-text); font: inherit; font-size: var(--ds-text-sm, 14px); cursor: pointer; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .home-recent__list button:hover { background: var(--ds-surface); }
    .home-recent__list button:focus-visible { outline: 2px solid var(--ds-primary); }
    .home-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm, 14px); line-height: 1.5; }
    .home-note { text-align: center; }
    @media (max-width: 959px) { .home-columns { grid-template-columns: 1fr; } }
  `],
})
export class AssistantHomeComponent implements OnInit, OnDestroy {
  private readonly api = inject(AssistantApiService);
  private readonly accounts = inject(AccountApiService);
  private readonly assistant = inject(AssistantService);
  private readonly route = inject(ActivatedRoute);

  readonly firstName = signal<string | null>(null);
  readonly skills = signal<AssistantSkill[]>([]);
  readonly today = signal<AssistantTodayCard[] | null>(null);
  readonly todayError = signal(false);
  readonly recent = signal<AssistantConversation[]>([]);
  readonly usageText = signal('');

  question = '';
  readonly suggestion = new AssistantSuggestionState(this.api);
  readonly ghostStyle = ghostStyle;

  ngOnInit(): void {
    // Lien d'une notification ou d'un e-mail de tâche programmée : la page s'ouvre dans le panneau.
    const conversation = Number(this.route.snapshot.queryParamMap?.get('conversation'));
    if (conversation > 0) this.assistant.openConversation(conversation);
    this.accounts.me().subscribe({
      next: (a) => this.firstName.set(a.firstName || a.name?.trim().split(/\s+/)[0] || null),
      error: () => undefined,
    });
    this.api.skills().subscribe({ next: (list) => this.skills.set(list.filter((s) => s.enabled)), error: () => undefined });
    this.api.today().subscribe({ next: (cards) => this.today.set(cards), error: () => this.todayError.set(true) });
    this.api.list().subscribe({ next: (list) => this.recent.set(list.slice(0, 6)), error: () => undefined });
    this.api.usage().subscribe({
      next: (u) => this.usageText.set(
        u.limit == null
          ? `Messages de l’agence ce mois : ${u.used}.`
          : `Messages de l’agence ce mois : ${u.used} sur ${u.limit}.`,
      ),
      error: () => undefined,
    });
  }

  ngOnDestroy(): void {
    this.suggestion.destroy();
  }

  onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Tab' && !event.shiftKey) {
      const done = this.suggestion.accept(this.question);
      if (done !== null) {
        event.preventDefault();
        this.question = done;
        this.suggestion.update(done);
      }
      return;
    }
    if (event.key === 'Escape' && this.suggestion.completion()) {
      event.preventDefault();
      this.suggestion.clear();
      return;
    }
    if (event.key !== 'Enter' || event.shiftKey) return;
    event.preventDefault();
    this.ask(this.question);
  }

  ghostScroll(event: Event): void {
    const ghost = (event.target as HTMLElement).parentElement?.querySelector('.ghost');
    if (ghost) ghost.scrollTop = (event.target as HTMLElement).scrollTop;
  }

  ask(text: string): void {
    if (!text.trim()) return;
    this.assistant.openPanel(text.trim(), true);
    this.question = '';
    this.suggestion.clear();
  }

  reopen(id: number): void {
    this.assistant.openConversation(id);
  }
}
