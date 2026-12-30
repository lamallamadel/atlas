import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsIconComponent, DsRadioGroupComponent, DsRadioOption, DsSkeletonComponent, DsToastService } from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { AuthService } from '../services/auth.service';
import { agencyRoleOf } from '../services/agency-role';
import { DossierWhatsAppApiService, WhatsAppReplyResponse, WhatsAppTemplateOption } from '../services/dossier-whatsapp-api.service';
import { languageLabel } from '../utils/whatsapp-template-view';
import { serverMessage } from './annonce-publication-panel.component';
import { WhatsappTemplateBubbleComponent } from './whatsapp-template-bubble.component';

/** Un modèle et ses langues. */
interface Choice { name: string; title: string; versions: WhatsAppTemplateOption[]; ready: boolean; why: string | null }

/**
 * Choix d'un modèle WhatsApp de l'agence, complété pour ce client. Le texte part tel qu'il est
 * montré ; un modèle qui ne peut pas partir reste visible, avec sa raison.
 */
@Component({
  selector: 'app-whatsapp-template-sender',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsIconComponent, DsRadioGroupComponent, DsSkeletonComponent,
    WhatsappTemplateBubbleComponent, WriteActionDirective],
  template: `
    @if (loading()) {
      <ds-skeleton variant="rect" width="100%" height="160px" [animate]="true"></ds-skeleton>
    } @else if (failed()) {
      <p class="ts-muted">Les modèles n’ont pas pu être lus.</p>
      <ds-button variant="ghost" size="sm" prefixIcon="refresh" (dsClick)="load()">Réessayer</ds-button>
    } @else {
      @if (!anyReady()) {
        <p class="ts-empty" data-testid="wa-template-none">
          {{ choices().length > 1 ? 'Aucun modèle ne peut partir pour l’instant : choisissez-en un pour voir ce qui manque.'
            : choices().length ? 'Ce modèle ne peut pas partir pour l’instant.' : 'L’agence n’a pas encore de modèle à envoyer depuis un dossier.' }}
          @if (manager()) {
            <a routerLink="/pro/parametres/modeles-whatsapp" (click)="leave.emit()">Ouvrir les modèles WhatsApp</a>
          } @else if (!choices().length) {
            L’administrateur ou un manager les écrit dans Paramètres, Modèles WhatsApp.
          }
        </p>
      }
      @if (choices().length > 1 || (choices().length && !names().length)) {
        @for (g of groups(); track g.label) {
          <fieldset class="ts-group">
            <legend>{{ g.label }}</legend>
            @for (c of g.choices; track c.name) {
              <label class="ts-choice" [class.ts-choice--on]="name() === c.name" [class.ts-choice--off]="!c.ready">
                <input type="radio" name="wa-template" [value]="c.name" [checked]="name() === c.name" (change)="pick(c)" />
                <span class="ts-choice__main">
                  <strong>{{ c.title }}</strong>
                  @if (c.why) { <span class="ts-muted">{{ c.why }}</span> }
                </span>
              </label>
            }
          </fieldset>
        }
      }
      @if (current(); as o) {
        @if (languages().length > 1) {
          <ds-radio-group label="Langue" [options]="languages()" [inline]="true"
                          [ngModel]="o.language" (ngModelChange)="language.set($event)" name="wa-template-language"></ds-radio-group>
        }
        @if (o.text) { <app-whatsapp-template-bubble [text]="o.text" [language]="o.language"></app-whatsapp-template-bubble> }
        @if (o.blockers.length) {
          <ul class="ts-blockers" data-testid="wa-template-blockers">
            @for (b of o.blockers; track b) { <li><ds-icon name="alert-circle" [size]="16"></ds-icon> {{ b }}</li> }
          </ul>
        }
        <div class="ts-actions">
          <ds-button appWriteAction variant="marine" size="sm" prefixIcon="send" [loading]="sending()"
                     [disabled]="o.blockers.length > 0 || sending()" (dsClick)="send()">Envoyer le modèle</ds-button>
        </div>
      }
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ts-muted { margin: 0; color: var(--ds-text-muted); font-size: 13px; line-height: 1.4; }
    .ts-empty { margin: 0; color: var(--ds-text); line-height: 1.5; }
    .ts-empty a { color: var(--ds-primary); font-weight: 600; }
    .ts-group { margin: 0; padding: 0; border: 0; min-width: 0; display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .ts-group legend { padding: 0 0 var(--ds-space-1); font-size: 13px; font-weight: 600; color: var(--ds-text-muted); }
    .ts-choice {
      display: flex; align-items: flex-start; gap: var(--ds-space-2); padding: 10px 12px; cursor: pointer;
      border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text);
    }
    .ts-choice:hover { background: var(--ds-surface-offset); }
    .ts-choice--on, .ts-choice--on:hover { background: var(--ds-marine-hl); }
    .ts-choice--on .ts-muted { color: var(--ds-text); }
    .ts-choice:focus-within { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ts-choice input { flex: 0 0 auto; width: 16px; height: 16px; min-width: 0; min-height: 0; margin: 3px 0 0; accent-color: var(--ds-marine); }
    .ts-choice__main { display: flex; flex-direction: column; min-width: 0; }
    .ts-choice--off strong { font-weight: 500; }
    .ts-blockers {
      list-style: none; margin: 0; padding: var(--ds-space-2) var(--ds-space-3); display: flex; flex-direction: column;
      gap: var(--ds-space-1); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: 13px;
    }
    .ts-blockers li { display: flex; align-items: flex-start; gap: var(--ds-space-2); }
    .ts-blockers ds-icon { color: var(--ds-warning); flex: 0 0 auto; }
    .ts-actions { display: flex; justify-content: flex-end; }
  `],
})
export class WhatsappTemplateSenderComponent implements OnInit {
  readonly dossierId = input.required<number>();
  /** Seulement ces modèles ; vide : tous ceux de l'agence. */
  readonly names = input<string[]>([]);
  /** Bien dont parle le message. */
  readonly annonceId = input<number | null>(null);
  readonly sent = output<WhatsAppReplyResponse>();
  /** L'utilisateur part vers la page des modèles. */
  readonly leave = output<void>();

  private readonly api = inject(DossierWhatsAppApiService);
  private readonly toast = inject(DsToastService);
  private readonly auth = inject(AuthService);

  readonly options = signal<WhatsAppTemplateOption[]>([]);
  readonly name = signal<string | null>(null);
  readonly language = signal<'fr' | 'ar'>('fr');
  readonly loading = signal(false);
  readonly failed = signal(false);
  readonly sending = signal(false);
  readonly manager = signal(['ADMIN', 'MANAGER'].includes(agencyRoleOf(this.auth) ?? ''));

  readonly choices = computed<Choice[]>(() => {
    const byName = new Map<string, WhatsAppTemplateOption[]>();
    const names = this.names();
    for (const o of this.options()) {
      if (!names.length || names.includes(o.name)) byName.set(o.name, [...(byName.get(o.name) ?? []), o]);
    }
    return [...byName.entries()].map(([name, versions]) => {
      const ready = versions.some((v) => !v.blockers.length);
      return { name, title: versions[0].title, versions, ready, why: ready ? null : versions[0].blockers[0] };
    });
  });
  readonly anyReady = computed(() => this.choices().some((c) => c.ready));
  readonly groups = computed(() => [
    { label: 'Prêts à envoyer', choices: this.choices().filter((c) => c.ready) },
    { label: 'Pas encore disponibles', choices: this.choices().filter((c) => !c.ready) },
  ].filter((g) => g.choices.length));

  readonly choice = computed(() => this.choices().find((c) => c.name === this.name()) ?? null);
  readonly languages = computed<DsRadioOption[]>(() =>
    (this.choice()?.versions ?? []).map((v) => ({ value: v.language, label: languageLabel(v.language) })));
  readonly current = computed(() => {
    const versions = this.choice()?.versions ?? [];
    return versions.find((v) => v.language === this.language()) ?? versions[0] ?? null;
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.templates(this.dossierId(), this.annonceId()).subscribe({
      next: (options) => {
        this.options.set(options);
        this.loading.set(false);
        const first = this.choices().find((c) => c.ready) ?? (this.choices().length === 1 ? this.choices()[0] : null);
        if (first) this.pick(first);
      },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }

  /** Ouvre le modèle dans une langue qui peut partir, en français si les deux le peuvent. */
  pick(c: Choice): void {
    this.name.set(c.name);
    const best = c.versions.find((v) => v.language === 'fr' && !v.blockers.length)
      ?? c.versions.find((v) => !v.blockers.length) ?? c.versions.find((v) => v.language === 'fr') ?? c.versions[0];
    this.language.set(best.language);
  }

  send(): void {
    const o = this.current();
    if (!o || o.blockers.length || this.sending()) return;
    this.sending.set(true);
    this.api.sendTemplate(this.dossierId(), o.name, o.language, this.annonceId()).subscribe({
      next: (r) => {
        this.sending.set(false);
        this.toast.success('Message envoyé par WhatsApp');
        this.sent.emit(r);
      },
      error: (e: unknown) => {
        this.sending.set(false);
        this.toast.error(serverMessage(e, 'L’envoi a échoué'));
        this.load();
      },
    });
  }
}
