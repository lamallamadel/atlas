import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsToastService } from '../../design-system';
import { VoiceApiService, VoiceAvailability, VoiceConfig } from '../../services/voice-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';

/**
 * Intégrations → Téléphonie (Twilio) : l'administrateur relie le compte Twilio et le numéro de
 * l'agence (vérifiés chez Twilio avant d'être enregistrés). Les agents appellent alors un client
 * depuis le dossier : leur téléphone sonne d'abord, puis le client voit le numéro de l'agence.
 */
@Component({
  selector: 'app-voice-config-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="vc" aria-labelledby="in-voice">
        <div class="vc-head">
          <span class="vc-icon" aria-hidden="true"><ds-icon name="phone" [size]="20"></ds-icon></span>
          <div class="vc-title">
            <h3 id="in-voice">Téléphonie (Twilio)</h3>
            <p class="vc-muted">Appeler un client depuis le dossier avec le numéro de l’agence : l’appel est noté seul (issue, durée). Pas d’enregistrement de la conversation.</p>
          </div>
          <ds-badge [status]="on() ? 'success' : 'neutral'">{{ on() ? 'Connecté' : 'Non configuré' }}</ds-badge>
        </div>
        @if (admin()) {
          @if (config(); as c) {
            @if (c.configured && !editing()) {
              <p class="vc-text">Numéro {{ c.callerNumber }}@if (c.friendlyName) { ({{ c.friendlyName }}) } · compte {{ c.accountSid }}@if (c.verifiedAt) { · vérifié le {{ c.verifiedAt | date: 'd MMM y' : '' : 'fr-FR' }} }</p>
              <div class="vc-row">
                <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="edit(c)">Modifier</ds-button>
                @if (confirmOff()) {
                  <ds-button appWriteAction variant="danger" size="sm" (dsClick)="remove()">Oui, retirer la téléphonie</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="confirmOff.set(false)">Non</ds-button>
                } @else {
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirmOff.set(true)">Retirer</ds-button>
                }
              </div>
            } @else {
              <form class="vc-form" (ngSubmit)="save()" aria-label="Compte Twilio de l’agence">
                <label class="ds-field"><span class="ds-field__label">Account SID</span>
                  <input class="ds-field__input" name="accountSid" autocomplete="off" [(ngModel)]="form.accountSid" placeholder="AC…" /></label>
                <label class="ds-field"><span class="ds-field__label">Auth Token</span>
                  <input class="ds-field__input" name="authToken" type="password" autocomplete="off" [(ngModel)]="form.authToken"
                    [attr.aria-describedby]="c.configured ? 'vc-token-hint' : null" /></label>
                @if (c.configured) { <p id="vc-token-hint" class="vc-muted">Laissez vide pour garder le jeton enregistré.</p> }
                <label class="ds-field"><span class="ds-field__label">Numéro de l’agence chez Twilio</span>
                  <input class="ds-field__input" name="callerNumber" type="tel" [(ngModel)]="form.callerNumber" placeholder="+212 5…" /></label>
                @if (error()) { <p class="vc-error" role="alert">{{ error() }}</p> }
                <div class="vc-row">
                  <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Vérifier et enregistrer</ds-button>
                  @if (c.configured) { <ds-button variant="ghost" size="sm" (dsClick)="editing.set(false)">Annuler</ds-button> }
                </div>
              </form>
            }
          }
        } @else {
          <p class="vc-muted">L’administrateur de l’agence relie le compte Twilio (il utilise des clés secrètes).</p>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    .vc { display: grid; gap: var(--ds-space-3); }
    .vc-head { display: flex; align-items: flex-start; gap: var(--ds-space-3); }
    .vc-icon { display: inline-flex; align-items: center; justify-content: center; width: 36px; height: 36px; border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); color: var(--ds-marine); }
    .vc-title { flex: 1; }
    .vc-title h3 { margin: 0; font-size: var(--ds-text-base); }
    .vc-muted, .vc-text { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .vc-text { color: var(--ds-text); }
    .vc-form { display: grid; gap: var(--ds-space-3); max-width: 520px; }
    .vc-row { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .vc-error { margin: 0; color: var(--ds-error); font-size: var(--ds-text-sm); }
  `],
})
export class VoiceConfigCardComponent {
  private readonly api = inject(VoiceApiService);
  private readonly toasts = inject(DsToastService);
  readonly admin = input(false);
  /** Téléphonie reliée ou retirée : la page relit ses états. */
  readonly changed = output<void>();
  readonly config = signal<VoiceConfig | null>(null);
  readonly availability = signal<VoiceAvailability | null>(null);
  readonly editing = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly confirmOff = signal(false);
  form = { accountSid: '', authToken: '', callerNumber: '' };

  constructor() {
    // L'état vient du serveur : réglage complet pour l'administrateur, disponibilité pour les autres.
    queueMicrotask(() => this.load());
  }

  on(): boolean {
    const c = this.config();
    return c ? c.configured && c.enabled : !!this.availability()?.enabled;
  }

  private load(): void {
    if (this.admin()) {
      this.api.config().subscribe({ next: (c) => this.config.set(c), error: () => this.config.set(null) });
    } else {
      this.api.availability().subscribe({ next: (a) => this.availability.set(a), error: () => this.availability.set(null) });
    }
  }

  edit(c: VoiceConfig): void {
    this.form = { accountSid: '', authToken: '', callerNumber: c.callerNumber ?? '' };
    this.error.set(null);
    this.editing.set(true);
  }

  save(): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.saveConfig({ accountSid: this.form.accountSid.trim(), authToken: this.form.authToken.trim(), callerNumber: this.form.callerNumber.trim() }).subscribe({
      next: (c) => { this.busy.set(false); this.config.set(c); this.editing.set(false); this.form.authToken = ''; this.toasts.success('Téléphonie reliée : les agents peuvent appeler depuis les dossiers'); this.changed.emit(); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Le compte Twilio n’a pas pu être vérifié.')); },
    });
  }

  remove(): void {
    this.confirmOff.set(false);
    this.api.removeConfig().subscribe({
      next: () => { this.toasts.success('Téléphonie retirée'); this.load(); this.changed.emit(); },
      error: (err) => this.error.set(serverMessage(err, 'Retrait impossible.')),
    });
  }
}
