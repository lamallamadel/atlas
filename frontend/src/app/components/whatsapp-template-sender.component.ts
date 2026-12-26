import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsIconComponent, DsRadioGroupComponent, DsRadioOption, DsSkeletonComponent, DsToastService } from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import {
  DossierWhatsAppApiService, WhatsAppReplyResponse, WhatsAppTemplateName, WhatsAppTemplateOption,
} from '../services/dossier-whatsapp-api.service';

const NAME_LABELS: Record<WhatsAppTemplateName, string> = {
  client_follow_up: 'Relance',
  property_suggestion: 'Proposition du bien',
  visit_feedback: 'Avis après la visite',
};

/**
 * Envoi d'un modèle WhatsApp approuvé par Meta, seul message possible quand le client n'a pas écrit
 * depuis 24 h. Le texte est montré tel qu'il partira : il ne se modifie pas.
 */
@Component({
  selector: 'app-whatsapp-template-sender',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsIconComponent, DsRadioGroupComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (loading()) {
      <ds-skeleton variant="rect" width="100%" height="120px" [animate]="true"></ds-skeleton>
    } @else if (failed()) {
      <p class="ts-muted">Les modèles n’ont pas pu être lus.</p>
      <ds-button variant="ghost" size="sm" prefixIcon="refresh" (dsClick)="load()">Réessayer</ds-button>
    } @else {
      @if (names().length > 1) {
        <ds-radio-group label="Message" [options]="nameOptions()" [inline]="true"
                        [ngModel]="name()" (ngModelChange)="name.set($event)" name="wa-template-name"></ds-radio-group>
      }
      <ds-radio-group label="Langue" [options]="languageOptions" [inline]="true"
                      [ngModel]="language()" (ngModelChange)="language.set($event)" name="wa-template-language"></ds-radio-group>
      @if (current(); as o) {
        @if (o.text) {
          <p class="ts-text" [attr.lang]="o.language" [attr.dir]="o.language === 'ar' ? 'rtl' : 'ltr'" data-testid="wa-template-text">{{ o.text }}</p>
        }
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
    .ts-text {
      margin: 0; padding: var(--ds-space-3); white-space: pre-line; overflow-wrap: anywhere; color: var(--ds-text);
      background: var(--ds-surface); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md);
    }
    .ts-muted { margin: 0; color: var(--ds-text-muted); }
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
  readonly names = input.required<WhatsAppTemplateName[]>();
  /** Bien dont parle le message. */
  readonly annonceId = input<number | null>(null);
  readonly sent = output<WhatsAppReplyResponse>();

  private readonly api = inject(DossierWhatsAppApiService);
  private readonly toast = inject(DsToastService);

  readonly languageOptions: DsRadioOption[] = [{ value: 'fr', label: 'Français' }, { value: 'ar', label: 'Arabe' }];
  readonly options = signal<WhatsAppTemplateOption[]>([]);
  readonly name = signal<WhatsAppTemplateName | null>(null);
  readonly language = signal<'fr' | 'ar'>('fr');
  readonly loading = signal(false);
  readonly failed = signal(false);
  readonly sending = signal(false);

  readonly nameOptions = computed<DsRadioOption[]>(() => this.names().map((n) => ({ value: n, label: NAME_LABELS[n] })));
  readonly current = computed(() => this.options().find((o) => o.name === this.name() && o.language === this.language()) ?? null);

  ngOnInit(): void {
    this.name.set(this.names()[0]);
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.templates(this.dossierId(), this.annonceId()).subscribe({
      next: (options) => { this.options.set(options); this.loading.set(false); },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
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
      error: (e: HttpErrorResponse) => {
        this.sending.set(false);
        const detail = e?.error?.detail;
        this.toast.error(typeof detail === 'string' && detail ? detail : 'L’envoi a échoué');
      },
    });
  }
}
