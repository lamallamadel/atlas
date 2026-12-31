import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsGaugeComponent, DsProgressBarVariant, DsRadioGroupComponent, DsRadioOption, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AgencyAccessService } from '../../services/agency-access.service';
import { BillingApiService, MessageQuotaStatus, PlanCode } from '../../services/billing-api.service';
import { CampaignAudience, CampaignSend, PeopleApiService } from '../../services/people-api.service';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { SEND_ICON, frDate, plural, sendText, share } from './campaign-view';

const PLANS: Record<PlanCode, string> = { ESSENTIEL: 'Essentiel', AGENCE: 'Agence', PREMIUM: 'Premium', RESEAU: 'Réseau' };
const OUT = 'Messages inclus épuisés ce mois';

/**
 * Relance WhatsApp des contacts d'une campagne : qui peut la recevoir, pourquoi les autres non, puis
 * envoi confirmé. Si le nombre a changé entre-temps, le serveur n'envoie rien. À côté : les messages
 * inclus du mois et les relances déjà envoyées.
 */
@Component({
  selector: 'app-campaign-message',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsGaugeComponent, DsRadioGroupComponent, WriteActionDirective],
  template: `
    @if (!contacts()) {
      <ds-empty-state title="Aucun contact inscrit." description="La relance part aux contacts inscrits dans la campagne." [icon]="icon" ctaLabel="Inscrire un contact" (ctaClick)="open.emit('contacts')"></ds-empty-state>
    } @else {
      @if (access.readOnly()) { <div class="cp-note cp-note--warning" role="status"><p>{{ access.reason() }}</p></div> }
      @if (usage(); as u) {
        @if (u.out) {
          <div class="cp-note cp-note--error" role="alert">
            <p><strong>{{ outText }}.</strong> Votre agence a utilisé ses {{ u.total }} messages inclus. Les messages à modèle et les SMS reprendront le mois prochain, ou dès l’ajout d’un pack de {{ u.pack }} messages. Les réponses dans les 24 h continuent.</p>
            <ds-button variant="ghost" size="sm" (dsClick)="subscription()">Voir l’abonnement</ds-button>
          </div>
        }
      }
      <div class="cp-cols cp-cols--wide">
        <ds-card [pad]="true">
          <section class="cp-stack" aria-labelledby="cm-title">
            <h2 class="cp-title cp-title--flat" id="cm-title">Relance par WhatsApp</h2>
            <p class="pro-muted">Le modèle « Relance » de l’agence, envoyé aux seuls contacts qui ont confirmé leur accord pour recevoir des propositions.</p>
            <ds-radio-group label="Langue" [options]="languages" [inline]="true" [ngModel]="language()" (ngModelChange)="choose($event)" name="cm-language"></ds-radio-group>
            @if (audience(); as a) {
              <p role="status"><strong>{{ plural(a.ready, 'contact', 'contacts') }} sur {{ a.total }}</strong> {{ a.ready > 1 ? 'peuvent' : 'peut' }} recevoir ce message.</p>
              @if (a.example) { <p class="cm-text" [attr.lang]="language()" [attr.dir]="language() === 'ar' ? 'rtl' : 'ltr'">{{ a.example }}</p> }
              @if (a.excluded.length) {
                <ul class="cm-reasons" aria-label="Contacts écartés">@for (r of a.excluded; track r.text) { <li>{{ r.count }} : {{ r.text }}</li> }</ul>
              }
              @if (a.ready) {
                @if (confirming()) {
                  <div class="cp-actions" role="group" aria-label="Confirmer l’envoi">
                    <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="confirming.set(false)">Annuler</ds-button>
                    <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="send()">Confirmer l’envoi à {{ plural(a.ready, 'contact', 'contacts') }}</ds-button>
                  </div>
                } @else {
                  <div><ds-button appWriteAction variant="marine" size="sm" prefixIcon="send" [disabled]="!!usage()?.out" [title]="usage()?.out ? outText : null" (dsClick)="confirming.set(true)">Envoyer la relance</ds-button></div>
                }
              }
            } @else {
              <div><ds-button appWriteAction variant="ghost" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="check()">Voir qui peut la recevoir</ds-button></div>
            }
          </section>
        </ds-card>
        <div class="cp-column">
          @if (quota(); as q) {
            <ds-card [pad]="true">
              <div class="cp-stack">
                <h2 class="cp-title cp-title--flat">Messages inclus ce mois</h2>
                @if (usage(); as u) {
                  <ds-gauge label="Messages inclus utilisés" [value]="u.used + ' sur ' + u.total" [percent]="u.percent" [variant]="u.variant" [hint]="u.hint"></ds-gauge>
                } @else {
                  <p class="pro-muted">Vos messages passent par vos propres comptes WhatsApp et SMS : ils vous sont facturés directement et ne sont pas comptés.</p>
                }
              </div>
            </ds-card>
          }
          <ds-card [pad]="true">
            <h2 class="cp-title">Relances envoyées</h2>
            @if (sends(); as list) {
              @if (list.length) {
                <ul class="cp-list" aria-label="Relances envoyées">
                  @for (s of list; track $index) {
                    <li><span class="cp-grow"><span class="cp-strong">{{ day(s.sentAt) }} · {{ s.language === 'ar' ? 'Arabe' : 'Français' }}</span><span>{{ sent(s) }}</span>@if (s.by) { <span class="pro-muted">par {{ s.by }}</span> }</span></li>
                  }
                </ul>
              } @else { <p class="pro-muted">Aucune relance envoyée pour cette campagne.</p> }
            }
            <p class="cp-hint cm-trace">Chaque message est tracé dans le dossier du client. Le détail des envois est dans Administration, Suivi des envois.</p>
          </ds-card>
        </div>
      </div>
    }
  `,
  styles: [CAMPAIGN_STYLES, `
    :host { display: grid; gap: 18px; }
    .cm-text { padding: var(--ds-space-3); white-space: pre-line; overflow-wrap: anywhere; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); }
    .cm-reasons { margin: 0; padding-inline-start: var(--ds-space-4); font-size: 14px; line-height: 1.5; }
    .cm-trace { margin-top: var(--ds-space-3); }
  `],
})
export class CampaignMessageComponent {
  readonly campaignId = input.required<number>();
  /** Nombre d'inscrits : quand il change, l'aperçu n'est plus bon. */
  readonly contacts = input.required<number>();
  /** Onglet à ouvrir. */
  readonly open = output<string>();
  /** Une relance est partie : la fiche relit son rappel. */
  readonly sentOut = output<void>();
  private readonly api = inject(PeopleApiService);
  private readonly billing = inject(BillingApiService);
  private readonly router = inject(Router);
  private readonly toasts = inject(DsToastService);
  readonly access = inject(AgencyAccessService);
  readonly languages: DsRadioOption[] = [{ value: 'fr', label: 'Français' }, { value: 'ar', label: 'Arabe' }];
  readonly language = signal<'fr' | 'ar'>('fr');
  readonly audience = signal<CampaignAudience | null>(null);
  readonly confirming = signal(false);
  readonly busy = signal(false);
  readonly quota = signal<MessageQuotaStatus | null>(null);
  readonly sends = signal<CampaignSend[] | null>(null);
  /** Messages comptés du mois ; vide quand l'agence passe par ses propres comptes. */
  readonly usage = computed(() => {
    const q = this.quota();
    if (!q?.counted) return null;
    const total = q.includedUnits + q.packUnits, used = q.usedUnits, out = q.remainingUnits <= 0;
    const warn = !out && used >= total * 0.8;
    const variant: DsProgressBarVariant = out ? 'error' : warn ? 'warning' : 'primary';
    const level = [q.plan ? `Niveau ${PLANS[q.plan]}` : null, q.seats ? plural(q.seats, 'utilisateur', 'utilisateurs') : null].filter(Boolean).join(', ');
    return {
      total, used, out, pack: q.packSize, percent: share(used, total), variant,
      hint: `${warn ? '80 % des messages inclus utilisés. ' : ''}${level ? level + '. ' : ''}Un message à modèle compte pour 1.`,
    };
  });
  readonly outText = OUT;
  readonly icon = SEND_ICON;
  readonly day = frDate;
  readonly sent = sendText;
  readonly plural = plural;

  constructor() {
    effect(() => { this.campaignId(); this.contacts(); untracked(() => this.reset()); });
    effect(() => { this.campaignId(); untracked(() => { this.sends.set(null); this.loadSide(); }); });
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
        const text = sendText({ queued: r.sent, refused: r.failed });
        if (r.failed) this.toasts.warning(text); else this.toasts.success(text);
        this.loadSide();
        this.sentOut.emit();
        this.check();
      },
      error: (err) => { this.busy.set(false); this.reset(); this.toasts.error(serverMessage(err, 'La relance n’est pas partie.')); },
    });
  }

  subscription(): void {
    void this.router.navigate(['/pro/parametres/abonnement']);
  }

  /** Messages inclus et relances envoyées : sans eux la relance reste possible. */
  private loadSide(): void {
    const id = this.campaignId();
    this.billing.messageQuota().subscribe({ next: (q) => this.quota.set(q), error: () => this.quota.set(null) });
    this.api.campaignSends(id).subscribe({ next: (s) => { if (id === this.campaignId()) this.sends.set(s); }, error: () => this.sends.set([]) });
  }

  private reset(): void {
    this.audience.set(null);
    this.confirming.set(false);
  }
}
