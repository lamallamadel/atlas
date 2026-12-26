import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { DsButtonComponent, DsCardComponent, DsRadioGroupComponent, DsRadioOption, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { CampaignAudience, PeopleApiService } from '../../services/people-api.service';

/**
 * Relance WhatsApp des contacts d'une campagne : qui peut la recevoir, pourquoi les autres non, puis
 * envoi confirmé. Si le nombre a changé entre-temps, le serveur n'envoie rien.
 */
@Component({
  selector: 'app-campaign-message',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsRadioGroupComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true">
      <section class="cm" aria-labelledby="cm-title">
        <h2 class="cm-title" id="cm-title">Relance par WhatsApp</h2>
        <p class="pro-muted">Le modèle « Relance » de l’agence, envoyé aux seuls contacts qui ont confirmé leur accord pour recevoir des propositions.</p>
        <ds-radio-group label="Langue" [options]="languages" [inline]="true" [ngModel]="language()" (ngModelChange)="choose($event)" name="cm-language"></ds-radio-group>
        @if (audience(); as a) {
          <p role="status"><strong>{{ a.ready }} contact{{ a.ready > 1 ? 's' : '' }} sur {{ a.total }}</strong> {{ a.ready > 1 ? 'peuvent' : 'peut' }} recevoir ce message.</p>
          @if (a.example) { <p class="cm-text" [attr.lang]="language()" [attr.dir]="language() === 'ar' ? 'rtl' : 'ltr'">{{ a.example }}</p> }
          @if (a.excluded.length) {
            <ul class="cm-reasons" aria-label="Contacts écartés">@for (r of a.excluded; track r.text) { <li>{{ r.count }} : {{ r.text }}</li> }</ul>
          }
          @if (a.ready) {
            @if (confirming()) {
              <div class="cm-actions" role="group" aria-label="Confirmer l’envoi">
                <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="confirming.set(false)">Annuler</ds-button>
                <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="send()">Confirmer l’envoi à {{ a.ready }} contact{{ a.ready > 1 ? 's' : '' }}</ds-button>
              </div>
            } @else {
              <div><ds-button appWriteAction variant="marine" size="sm" prefixIcon="send" (dsClick)="confirming.set(true)">Envoyer la relance</ds-button></div>
            }
          }
        } @else {
          <div><ds-button variant="ghost" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="check()">Voir qui peut la recevoir</ds-button></div>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    .cm { display: grid; gap: var(--ds-space-3); }
    .cm p { margin: 0; }
    .cm-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .cm-text { padding: var(--ds-space-3); white-space: pre-line; overflow-wrap: anywhere; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); }
    .cm-reasons { margin: 0; padding-inline-start: var(--ds-space-4); font-size: 14px; line-height: 1.5; }
    .cm-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
  `],
})
export class CampaignMessageComponent {
  readonly campaignId = input.required<number>();
  /** Nombre d'inscrits : quand il change, l'aperçu n'est plus bon. */
  readonly contacts = input.required<number>();
  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly languages: DsRadioOption[] = [{ value: 'fr', label: 'Français' }, { value: 'ar', label: 'Arabe' }];
  readonly language = signal<'fr' | 'ar'>('fr');
  readonly audience = signal<CampaignAudience | null>(null);
  readonly confirming = signal(false);
  readonly busy = signal(false);

  constructor() {
    effect(() => { this.campaignId(); this.contacts(); this.reset(); });
  }

  choose(language: 'fr' | 'ar'): void {
    if (language === this.language()) return;
    this.language.set(language);
    this.reset();
  }

  check(): void {
    const language = this.language();
    this.busy.set(true);
    this.api.campaignAudience(this.campaignId(), language).subscribe({
      next: (a) => { this.busy.set(false); if (language === this.language()) this.audience.set(a); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Les destinataires n’ont pas pu être vérifiés.')); },
    });
  }

  send(): void {
    const a = this.audience();
    if (!a || this.busy()) return;
    this.busy.set(true);
    this.api.sendCampaign(this.campaignId(), this.language(), a.ready).subscribe({
      next: (r) => {
        this.reset();
        if (r.failed) this.toasts.warning(`${r.sent} message(s) mis en envoi, ${r.failed} refusé(s)`);
        else this.toasts.success(`${r.sent} message${r.sent > 1 ? 's' : ''} mis en envoi`);
        this.check();
      },
      error: (err) => { this.busy.set(false); this.reset(); this.toasts.error(serverMessage(err, 'La relance n’est pas partie.')); },
    });
  }

  private reset(): void {
    this.audience.set(null);
    this.confirming.set(false);
  }
}
