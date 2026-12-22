import { Component, ElementRef, OnInit, inject, signal } from '@angular/core';
import { DsSwitchComponent, PageHeaderComponent } from '../../design-system';
import { DsIconComponent } from '../../design-system/icons/ds-icon.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AuthService } from '../../services/auth.service';
import { agencyRoleOf } from '../../services/agency-role';
import {
  AssistantAgencySettings,
  AssistantApiService,
  AssistantSkill,
  AssistantSuggestionMode,
} from '../../services/assistant-api.service';

/**
 * Compétences d'Atlas IA (`/pro/assistant/competences`). L'administrateur les active pour toute
 * l'agence ; une compétence coupée disparaît de l'accueil et retire son outil à l'assistant. Les
 * autres membres voient l'état, sans interrupteur.
 */
@Component({
  selector: 'app-assistant-skills',
  standalone: true,
  imports: [DsSwitchComponent, DsIconComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Atlas IA" [eyebrowLink]="'/pro/assistant'" titleAccent="Compétences"
        description="Ce qu’Atlas IA sait faire pour votre agence. L’administrateur les active pour toute l’équipe.">
      </ds-page-header>

      <p class="skills-rule">
        <ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon>
        <span>Chaque compétence garde les droits de votre rôle : un agent ne voit que ses dossiers si l’agence l’a choisi, et rien n’est envoyé sans confirmation.</span>
      </p>

      @if (error()) {
        <p class="skills-error" role="alert">{{ error() }}</p>
      }

      <ul class="skills-list">
        @for (s of skills(); track s.code) {
          <li class="skills-item">
            <span class="skills-icon" aria-hidden="true"><ds-icon [name]="$any(s.icon)" [size]="20"></ds-icon></span>
            <div class="skills-text">
              <h2 [id]="'skill-' + s.code">{{ s.label }}</h2>
              <p>{{ s.description }}@if (s.managersOnly) { <span> Managers et administrateur.</span> }</p>
            </div>
            @if (admin) {
              <ds-switch appWriteAction [checked]="s.enabled" [disabled]="busy() === s.code"
                [ariaLabel]="s.label" (checkedChange)="toggle(s, $event)"></ds-switch>
            } @else {
              <span class="skills-state" [class.skills-state--off]="!s.enabled">{{ s.enabled ? 'Active' : 'Coupée' }}</span>
            }
          </li>
        }
      </ul>

      @if (settings(); as st) {
        <fieldset class="tab-mode" [disabled]="!st.editable || savingMode()">
          <legend>Suggestion au Tab</legend>
          <p class="skills-muted">Pendant la saisie d’une question, Atlas IA propose la suite en gris ; Tab l’ajoute.</p>
          @for (o of modes; track o.value) {
            <label class="tab-mode__option">
              <input type="radio" name="tab-mode" [value]="o.value" [checked]="st.suggestions === o.value"
                appWriteAction (change)="setMode(o.value)" />
              <span><strong>{{ o.label }}</strong><span class="tab-mode__hint">{{ o.hint }}</span></span>
            </label>
          }
          @if (!st.editable) {
            <p class="skills-muted">Seul l’administrateur de l’agence choisit ce réglage.</p>
          }
        </fieldset>
      }

      @if (!admin) {
        <p class="skills-muted">Seul l’administrateur de l’agence active ou coupe une compétence.</p>
      }
      @if (usageText()) {
        <p class="skills-muted">{{ usageText() }}</p>
      }
    </div>
  `,
  styles: [`
    .skills-rule { margin: 0; display: flex; gap: 10px; align-items: flex-start; padding: 12px 14px; border-radius: var(--ds-radius-md, 8px);
      background: var(--ds-marine-hl); color: var(--ds-text); line-height: 1.5; font-size: var(--ds-text-sm, 14px); }
    .skills-error { margin: 0; padding: 10px 12px; border-radius: var(--ds-radius-md, 8px); background: var(--ds-error-hl); color: var(--ds-error); }
    .skills-list { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(340px, 1fr)); gap: var(--ds-space-3, 12px); }
    .skills-item { display: flex; align-items: center; gap: var(--ds-space-3, 12px); padding: var(--ds-space-4, 16px); border: 1px solid var(--ds-divider);
      border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); }
    .skills-icon { flex: none; width: 40px; height: 40px; border-radius: 50%; display: grid; place-items: center; background: var(--ds-marine-hl); color: var(--ds-marine); }
    .skills-text { flex: 1; min-width: 0; }
    .skills-text h2 { margin: 0 0 2px; font-size: var(--ds-text-base, 16px); color: var(--ds-text); }
    .skills-text p { margin: 0; font-size: var(--ds-text-sm, 14px); color: var(--ds-text-muted); line-height: 1.45; }
    .skills-state { font-size: var(--ds-text-sm, 14px); font-weight: 600; color: var(--ds-success); }
    .skills-state--off { color: var(--ds-text-muted); }
    .tab-mode { margin: 0; display: grid; gap: var(--ds-space-2, 8px); padding: var(--ds-space-4, 16px); border: 1px solid var(--ds-divider);
      border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); }
    .tab-mode legend { padding: 0 6px; font-weight: 700; font-size: var(--ds-text-base, 16px); color: var(--ds-text); }
    .tab-mode__option { display: flex; gap: 10px; align-items: flex-start; padding: 8px 4px; cursor: pointer; color: var(--ds-text); font-size: var(--ds-text-sm, 14px); }
    .tab-mode__option input { margin-top: 3px; accent-color: var(--ds-primary); }
    .tab-mode__hint { display: block; color: var(--ds-text-muted); }
    fieldset:disabled .tab-mode__option { cursor: default; }
    .skills-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm, 14px); }
  `],
})
export class AssistantSkillsComponent implements OnInit {
  private readonly api = inject(AssistantApiService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  readonly admin = agencyRoleOf(inject(AuthService)) === 'ADMIN';

  readonly skills = signal<AssistantSkill[]>([]);
  readonly busy = signal<string | null>(null);
  readonly error = signal('');
  readonly usageText = signal('');
  readonly settings = signal<AssistantAgencySettings | null>(null);
  readonly savingMode = signal(false);
  readonly modes: { value: AssistantSuggestionMode; label: string; hint: string }[] = [
    { value: 'SANS_IA', label: 'Sans IA', hint: 'Vos questions passées, les compétences et les noms de vos clients ; rien ne part au modèle.' },
    { value: 'CLAUDE', label: 'Par Claude', hint: 'Plus variée : la question en cours part au modèle après une courte pause, sans les données de vos clients.' },
    { value: 'COUPEE', label: 'Coupée', hint: 'Aucune suggestion.' },
  ];

  ngOnInit(): void {
    this.api.settings().subscribe({ next: (st) => this.settings.set(st), error: () => undefined });
    this.api.skills().subscribe({
      next: (list) => this.skills.set(list),
      error: () => this.error.set('Les compétences n’ont pas pu être lues. Réessayez.'),
    });
    this.api.usage().subscribe({
      next: (u) => this.usageText.set(
        u.limit == null ? `Messages de l’agence ce mois : ${u.used}.` : `Messages de l’agence ce mois : ${u.used} sur ${u.limit}.`,
      ),
      error: () => undefined,
    });
  }

  /** Après un refus, le bouton coché revient au choix enregistré. */
  private showMode(mode: AssistantSuggestionMode): void {
    this.host.nativeElement.querySelectorAll<HTMLInputElement>('input[name="tab-mode"]').forEach((r) => {
      r.checked = r.value === mode;
    });
  }

  setMode(mode: AssistantSuggestionMode): void {
    const before = this.settings();
    if (!before || before.suggestions === mode) return;
    this.savingMode.set(true);
    this.error.set('');
    this.api.setSuggestions(mode).subscribe({
      next: (st) => {
        this.savingMode.set(false);
        this.settings.set(st);
      },
      error: () => {
        this.savingMode.set(false);
        this.settings.set({ ...before });
        this.showMode(before.suggestions);
        this.error.set('Le réglage de la suggestion n’a pas pu être enregistré. Réessayez.');
      },
    });
  }

  toggle(skill: AssistantSkill, enabled: boolean): void {
    this.busy.set(skill.code);
    this.error.set('');
    this.api.setSkill(skill.code, enabled).subscribe({
      next: (saved) => {
        this.busy.set(null);
        this.skills.update((list) => list.map((s) => (s.code === saved.code ? { ...s, enabled: saved.enabled } : s)));
      },
      error: () => {
        this.busy.set(null);
        // L'interrupteur revient à l'état enregistré.
        this.skills.update((list) => list.map((s) => ({ ...s })));
        this.error.set(`« ${skill.label} » n’a pas pu être ${enabled ? 'activée' : 'coupée'}. Réessayez.`);
      },
    });
  }
}
