import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnChanges, Output, SimpleChanges, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { AuthService } from '../../services/auth.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import { OUTSIDE_HOURS, agendaCode } from '../../utils/agenda';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsIconComponent,
  DsSkeletonComponent,
  DsTextareaComponent,
  DsToastService,
} from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import {
  AppointmentRequestStatus,
  ClientSpaceApiService,
  ClientSpaceCoHolder,
  ClientSpaceAppointmentRequest,
  ClientSpacePro,
  ClientSpaceSurveyResult,
  InviteChannel,
} from '../../services/client-space-api.service';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../annonce-publication-panel.component';
import { ConversationThreadComponent } from '../../pages/owner/conversation-thread.component';

/**
 * Espace client du dossier : envoyer le lien au client (WhatsApp, e-mail ou à copier), le retirer, lui
 * répondre et lui demander un avis ; ses demandes de rendez-vous sont à part, dans « Rendez-vous ».
 */
@Component({
  selector: 'app-dossier-client-space',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, DsTextareaComponent, ConversationThreadComponent, WriteActionDirective],
  template: `
    @if (view(); as v) {
      @if (part() === 'requests') {
        <ds-card [pad]="true" elevation="xs">
          <h2 class="dcs-title dcs-title--alone">Demandes du client</h2>
          @if (v.requests.length) {
            <ul class="dcs-list" role="list">
              @for (r of v.requests; track r.id) {
                <li class="dcs-item">
                  <div class="dcs-item__row">
                    <span class="dcs-strong">{{ r.start | date: 'EEE d MMM, HH:mm' }} – {{ r.end | date: 'HH:mm' }}</span>
                    <ds-badge [status]="requestBadge(r.status)" size="sm">{{ requestLabel(r.status) }}</ds-badge>
                  </div>
                  @if (r.notes) { <p class="dcs-muted">« {{ r.notes }} »</p> }
                  @if (r.agentResponse) { <p class="dcs-muted">Votre réponse : {{ r.agentResponse }}</p> }
                  @if (r.status === 'PENDING') {
                    @if (declining() === r.id) {
                      <ds-textarea label="Message au client (facultatif)" [name]="'decline' + r.id" [rows]="2" [maxLength]="1000" [(ngModel)]="declineMessage"></ds-textarea>
                      <div class="dcs-actions">
                        <ds-button variant="ghost" size="sm" (dsClick)="declining.set(null)">Annuler</ds-button>
                        <ds-button variant="marine" size="sm" [loading]="busy() === 'decline'" [disabled]="!!busy()" (dsClick)="decline(r)">Refuser la demande</ds-button>
                      </div>
                    } @else {
                      @if (outsideHours() === r.id) { <p class="dcs-muted" role="alert">Cet horaire sort des heures de l’agence (lundi au samedi, 9 h à 19 h).</p> }
                      <div class="dcs-actions">
                        <ds-button variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="declining.set(r.id); declineMessage = ''">Refuser</ds-button>
                        <ds-button variant="marine" size="sm" prefixIcon="check" [loading]="busy() === 'accept'" [disabled]="!!busy()" (dsClick)="accept(r)">{{ outsideHours() === r.id ? 'Garder cet horaire' : 'Accepter' }}</ds-button>
                      </div>
                    }
                  }
                </li>
              }
            </ul>
          } @else {
            <p class="dcs-muted">{{ v.link.active ? 'Aucune demande.' : 'Le client pourra demander un rendez-vous depuis son espace : envoyez-lui l’accès dans « Espace client ».' }}</p>
          }
        </ds-card>
      } @else {
      <div class="dcs">
        <ds-card [pad]="true" elevation="xs">
          <div class="dcs-head">
            <h3 class="dcs-title">Accès du client</h3>
            <ds-badge [status]="v.link.active ? 'success' : 'neutral'" size="sm">{{ v.link.active ? 'Actif' : 'Pas d’accès' }}</ds-badge>
          </div>
          @if (v.link.active) {
            <p class="dcs-muted">
              {{ sentLabel(v.link.channel) }} le {{ v.link.sentAt | date: 'd MMM yyyy, HH:mm' }}
              · valable jusqu'au {{ v.link.expiresAt | date: 'd MMM yyyy' }}
              · @if (v.link.lastUsedAt) { dernière visite le {{ v.link.lastUsedAt | date: 'd MMM, HH:mm' }} } @else { pas encore ouvert }
            </p>
          } @else {
            <p class="dcs-muted">Le client suit son dossier, lit les documents partagés, vous écrit et demande un rendez-vous depuis un lien personnel, sans compte.</p>
          }
          <div class="dcs-actions">
            <ds-button variant="marine" size="sm" prefixIcon="whatsapp" [disabled]="!!busy() || !v.link.hasPhone || !v.link.whatsAppReady" [loading]="busy() === 'WHATSAPP'" (dsClick)="invite('WHATSAPP')">Envoyer par WhatsApp</ds-button>
            <ds-button variant="ghost" size="sm" prefixIcon="mail" [disabled]="!!busy() || !v.link.hasEmail" [loading]="busy() === 'EMAIL'" (dsClick)="invite('EMAIL')">Envoyer par e-mail</ds-button>
            <ds-button variant="ghost" size="sm" prefixIcon="copy" [disabled]="!!busy()" [loading]="busy() === 'LINK'" (dsClick)="copy()">Copier le lien</ds-button>
            @if (v.link.active) {
              <ds-button variant="danger" size="sm" [disabled]="!!busy()" [loading]="busy() === 'revoke'" (dsClick)="revoke()">Retirer l'accès</ds-button>
            }
          </div>
          @if (manualUrl(); as url) {
            <label class="dcs-manual">
              <span class="dcs-muted">Copiez ce lien et transmettez-le au client :</span>
              <input class="dcs-manual__input" readonly [value]="url" (focus)="$any($event.target).select()" />
            </label>
          }
          @if (hint(v); as h) { <p class="dcs-hint"><ds-icon name="info" [size]="16"></ds-icon> {{ h }}</p> }
          @if (v.link.active) { <p class="dcs-hint">Un nouvel envoi crée un nouveau lien : l'ancien cesse de fonctionner.</p> }
        </ds-card>

        @if (v.coHolders.length) {
          <ds-card [pad]="true" elevation="xs">
            <h3 class="dcs-title">Accès des cotitulaires</h3>
            <p class="dcs-muted">Chacun a son propre lien, à lui transmettre vous-même. Il lit l’avancement, les rendez-vous et tous les documents partagés, sans voir les messages ni les accords du client.</p>
            <ul class="dcs-list dcs-holders" aria-label="Cotitulaires">
              @for (h of v.coHolders; track h.contactId) {
                <li class="dcs-item__row">
                  <span><span class="dcs-strong">{{ h.name }}</span>
                    <span class="dcs-muted">{{ !h.url ? 'Pas d’accès' : h.lastUsedAt ? 'Dernière visite le ' + (h.lastUsedAt | date: 'd MMM, HH:mm') : 'Lien pas encore ouvert' }}</span></span>
                  <span class="dcs-actions dcs-actions--row">
                    <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="copy" [ariaLabel]="(h.url ? 'Copier le lien de ' : 'Créer un lien pour ') + h.name" [disabled]="!!busy()" [loading]="busy() === 'holder-' + h.contactId" (dsClick)="copyCoHolder(h)">{{ h.url ? 'Copier le lien' : 'Créer un lien' }}</ds-button>
                    @if (h.url) { <ds-button appWriteAction variant="danger" size="sm" [ariaLabel]="'Retirer l’accès de ' + h.name" [disabled]="!!busy()" (dsClick)="revokeCoHolder(h)">Retirer</ds-button> }
                  </span>
                </li>
              }
            </ul>
            @if (holderUrl(); as url) {
              <label class="dcs-manual">
                <span class="dcs-muted">Copiez ce lien et transmettez-le au cotitulaire :</span>
                <input class="dcs-manual__input" readonly [value]="url" (focus)="$any($event.target).select()" />
              </label>
            }
          </ds-card>
        }

        <div class="dcs-grid">
          <ds-card [pad]="true" elevation="xs">
            <div class="dcs-head">
              <h3 class="dcs-title">Messages du client</h3>
              @if (v.unread) { <ds-badge status="warning" size="sm">{{ v.unread }} non lu{{ v.unread > 1 ? 's' : '' }}</ds-badge> }
            </div>
            <app-conversation-thread
              me="AGENT"
              [otherName]="clientName || 'Le client'"
              [messages]="v.messages"
              [sending]="busy() === 'reply'"
              [replyLabel]="'Répondre à ' + (clientName || 'votre client')"
              [hint]="v.link.active ? 'Le client est prévenu de votre réponse.' : 'Le client lira votre réponse à sa prochaine visite.'"
              emptyText="Aucun message du client."
              (send)="reply($event)">
            </app-conversation-thread>
          </ds-card>

          <div class="dcs-col">
            <ds-card [pad]="true" elevation="xs">
              <div class="dcs-head">
                <h3 class="dcs-title">Avis du client</h3>
                <ds-button variant="ghost" size="sm" prefixIcon="star" [disabled]="!!busy() || waitingSurvey(v) || !v.link.active" [loading]="busy() === 'survey'" (dsClick)="askSurvey()">Demander un avis</ds-button>
              </div>
              @for (s of v.surveys; track s.id) {
                <div class="dcs-survey">
                  @if (s.completedAt) {
                    <p class="dcs-strong">{{ s.overall }}/5 · {{ s.completedAt | date: 'd MMM yyyy' }}</p>
                    <p class="dcs-muted">{{ details(s) }}</p>
                    @if (s.comments) { <p class="dcs-quote">« {{ s.comments }} »</p> }
                  } @else {
                    <p class="dcs-muted">Demandé le {{ s.createdAt | date: 'd MMM yyyy' }}, en attente de réponse.</p>
                  }
                </div>
              } @empty {
                <p class="dcs-muted">{{ v.link.active ? 'Aucun avis demandé.' : "Envoyez d'abord l'accès au client." }}</p>
              }
            </ds-card>

            <ds-card [pad]="true" elevation="xs">
              <h3 class="dcs-title">Documents partagés</h3>
              <p class="dcs-muted">
                {{ v.sharedDocuments ? v.sharedDocuments + ' document' + (v.sharedDocuments > 1 ? 's visibles' : ' visible') + ' par le client.' : 'Aucun document visible par le client.' }}
                Choisissez-les dans « {{ documentsTab }} » (« Visible par le client »).
              </p>
            </ds-card>
          </div>
        </div>
      </div>
      }
    } @else if (error()) {
      <p class="dcs-muted" role="alert">{{ error() }}</p>
    } @else {
      <ds-skeleton variant="rect" height="200px"></ds-skeleton>
    }
  `,
  styles: [`
    .dcs { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .dcs-grid { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--ds-space-4); align-items: start; }
    .dcs-col { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; }
    .dcs-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-3); margin-bottom: var(--ds-space-3); }
    .dcs-title { margin: 0; font-size: var(--ds-text-md); font-weight: 700; color: var(--ds-marine); }
    .dcs-col .dcs-title, .dcs-grid > ds-card > .dcs-title { margin-bottom: var(--ds-space-3); }
    .dcs-head .dcs-title { margin-bottom: 0; }
    .dcs-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .dcs-strong { margin: 0; font-weight: 600; color: var(--ds-text); }
    .dcs-quote { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text); font-style: italic; }
    .dcs-holders { margin-top: var(--ds-space-3); }
    .dcs-actions--row { margin-top: 0; }
    .dcs-holders .dcs-muted { display: block; }
    .dcs-hint { display: flex; align-items: center; gap: var(--ds-space-2); margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .dcs-manual { display: flex; flex-direction: column; gap: var(--ds-space-1); margin-top: var(--ds-space-3); }
    .dcs-manual__input { min-height: 40px; padding: 0 var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .dcs-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .dcs-list { display: flex; flex-direction: column; gap: var(--ds-space-4); margin: 0; padding: 0; list-style: none; }
    .dcs-item { display: flex; flex-direction: column; gap: var(--ds-space-2); padding-bottom: var(--ds-space-4); border-bottom: 1px solid var(--ds-divider); }
    .dcs-item:last-child { border-bottom: 0; padding-bottom: 0; }
    .dcs-item__row { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2); flex-wrap: wrap; }
    .dcs-survey { padding: var(--ds-space-3) 0; border-top: 1px solid var(--ds-divider); }
    .dcs-survey:first-of-type { border-top: 0; padding-top: 0; }
    .dcs-title--alone { margin-bottom: var(--ds-space-3); }
  `],
})
export class DossierClientSpaceComponent implements OnChanges {
  private readonly api = inject(ClientSpaceApiService);
  private readonly toast = inject(DsToastService);

  @Input({ required: true }) dossierId!: number;
  @Input() clientName: string | null = null;
  /** Nom de l'onglet documents de la fiche : il suit le type du dossier (SF-03 EX-CRM-054). */
  @Input() documentsTab = 'Compromis et documents';
  /** « requests » : seulement ses demandes de rendez-vous (onglet Rendez-vous). */
  readonly part = input<'space' | 'requests'>('space');
  /** Une demande acceptée a créé un rendez-vous. */
  readonly accepted = output<void>();
  /** Messages non lus : pastille de l'onglet. */
  @Output() unreadChange = new EventEmitter<number>();

  readonly view = signal<ClientSpacePro | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal<string | null>(null);
  readonly declining = signal<number | null>(null);
  private readonly management = isManagerOrAdmin(inject(AuthService));
  /** Demande hors des heures de l'agence : la direction confirme en acceptant à nouveau. */
  readonly outsideHours = signal<number | null>(null);
  /** Lien affiché quand le presse-papiers est indisponible. */
  readonly manualUrl = signal<string | null>(null);
  readonly holderUrl = signal<string | null>(null);
  declineMessage = '';

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['dossierId'] && this.dossierId) this.load();
  }

  load(): void {
    this.api.proView(this.dossierId).subscribe({
      next: v => {
        this.set(v);
        // Ouvrir l'onglet vaut lecture des messages du client.
        if (v.unread && this.part() === 'space') this.api.markRead(this.dossierId).subscribe({ next: x => this.set(x), error: () => undefined });
      },
      error: err => this.error.set(serverMessage(err, "L'espace client n'a pas pu être chargé.")),
    });
  }

  invite(channel: InviteChannel): void {
    const done = channel === 'WHATSAPP' ? 'Lien envoyé par WhatsApp.' : channel === 'EMAIL' ? 'Lien envoyé par e-mail.' : 'Lien créé.';
    this.run(channel, this.api.invite(this.dossierId, channel), done);
  }

  /** Copie le lien actif, ou en crée un à transmettre soi-même. */
  copy(): void {
    const url = this.view()?.link.url;
    if (url) {
      this.writeClipboard(url);
      return;
    }
    this.busy.set('LINK');
    this.api.invite(this.dossierId, 'LINK').subscribe({
      next: v => {
        this.busy.set(null);
        this.set(v);
        if (v.link.url) this.writeClipboard(v.link.url);
      },
      error: err => { this.busy.set(null); this.toast.error(serverMessage(err, "Le lien n'a pas pu être créé.")); },
    });
  }

  revoke(): void {
    this.run('revoke', this.api.revoke(this.dossierId), "Accès retiré : l'ancien lien ne fonctionne plus.");
  }

  /** Copie le lien du cotitulaire, créé au besoin. */
  copyCoHolder(h: ClientSpaceCoHolder): void {
    if (h.url) {
      this.writeClipboard(h.url, this.holderUrl);
      return;
    }
    this.busy.set('holder-' + h.contactId);
    this.api.inviteCoHolder(this.dossierId, h.contactId).subscribe({
      next: v => {
        this.busy.set(null);
        this.set(v);
        const url = v.coHolders.find(x => x.contactId === h.contactId)?.url;
        if (url) this.writeClipboard(url, this.holderUrl);
      },
      error: err => { this.busy.set(null); this.toast.error(serverMessage(err, "Le lien n'a pas pu être créé.")); },
    });
  }

  revokeCoHolder(h: ClientSpaceCoHolder): void {
    this.run('revoke-holder', this.api.revokeCoHolder(this.dossierId, h.contactId), `Accès retiré à ${h.name}.`, () => this.holderUrl.set(null));
  }

  reply(body: string): void {
    this.run('reply', this.api.reply(this.dossierId, body), 'Réponse envoyée.');
  }

  accept(r: ClientSpaceAppointmentRequest): void {
    this.run('accept', this.api.accept(this.dossierId, r.id, this.outsideHours() === r.id ? { confirmOutsideHours: true } : {}), 'Rendez-vous créé et confirmé au client.', () => {
      this.outsideHours.set(null);
      this.accepted.emit();
    }, err => {
      const ask = this.management && agendaCode(err) === OUTSIDE_HOURS;
      if (ask) this.outsideHours.set(r.id);
      return ask;
    });
  }

  decline(r: ClientSpaceAppointmentRequest): void {
    this.run('decline', this.api.decline(this.dossierId, r.id, this.declineMessage.trim() || null), 'Demande refusée.', () => this.declining.set(null));
  }

  askSurvey(): void {
    this.run('survey', this.api.requestSurvey(this.dossierId), 'Avis demandé au client.');
  }

  hint(v: ClientSpacePro): string | null {
    if (!v.link.hasPhone && !v.link.hasEmail) return 'Le dossier n’a ni téléphone ni e-mail : copiez le lien et transmettez-le au client.';
    if (v.link.hasPhone && !v.link.whatsAppReady) return 'WhatsApp n’est pas configuré pour l’agence (Paramètres → Intégrations).';
    if (!v.link.hasPhone) return 'Pas de téléphone sur le dossier : envoi par e-mail ou lien à copier.';
    return null;
  }

  sentLabel(channel: InviteChannel | null): string {
    return channel === 'WHATSAPP' ? 'Envoyé par WhatsApp' : channel === 'EMAIL' ? 'Envoyé par e-mail' : 'Lien créé';
  }

  waitingSurvey(v: ClientSpacePro): boolean {
    return v.surveys.some(s => !s.completedAt);
  }

  details(s: ClientSpaceSurveyResult): string {
    return [
      s.communication ? `Échanges ${s.communication}/5` : null,
      s.responsiveness ? `Réactivité ${s.responsiveness}/5` : null,
      s.professionalism ? `Professionnalisme ${s.professionalism}/5` : null,
    ].filter(Boolean).join(' · ');
  }

  requestLabel(status: AppointmentRequestStatus): string {
    return { PENDING: 'À traiter', ACCEPTED: 'Acceptée', DECLINED: 'Refusée', CANCELLED: 'Annulée par le client' }[status];
  }

  requestBadge(status: AppointmentRequestStatus): DsBadgeStatus {
    return status === 'ACCEPTED' ? 'success' : status === 'DECLINED' ? 'error' : status === 'PENDING' ? 'warning' : 'neutral';
  }

  private set(v: ClientSpacePro): void {
    if (v.link.url !== this.view()?.link.url) this.manualUrl.set(null);
    this.view.set(v);
    if (this.part() === 'space') this.unreadChange.emit(v.unread);
  }

  private writeClipboard(url: string, manual = this.manualUrl): void {
    if (!navigator.clipboard) {
      manual.set(url);
      return;
    }
    navigator.clipboard.writeText(url).then(
      () => this.toast.success('Lien copié. Il est personnel : transmettez-le à cette personne seulement.'),
      () => manual.set(url),
    );
  }

  private run(key: string, call: ReturnType<ClientSpaceApiService['proView']>, success: string, after?: () => void, handled?: (err: HttpErrorResponse) => boolean): void {
    this.busy.set(key);
    call.subscribe({
      next: v => { this.busy.set(null); this.set(v); after?.(); this.toast.success(success); },
      error: (err: HttpErrorResponse) => {
        this.busy.set(null);
        if (!handled?.(err)) this.toast.error(serverMessage(err, "L'opération a échoué. Réessayez."));
      },
    });
  }
}
