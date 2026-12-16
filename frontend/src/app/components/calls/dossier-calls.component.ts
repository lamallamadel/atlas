import { ChangeDetectionStrategy, Component, DestroyRef, Input, OnChanges, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { VoiceApiService, VoiceAvailability, VoiceCall } from '../../services/voice-api.service';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCheckboxComponent,
  DsInputComponent,
  DsRadioGroupComponent,
  DsTextareaComponent,
  DsToastService,
} from '../../design-system';
import type { DsBadgeStatus, DsRadioOption } from '../../design-system';
import {
  CALL_OUTCOMES,
  CallChannel,
  CallDirection,
  CallLog,
  CallOutcome,
  CallsApiService,
  localDateTime,
  telLink,
  whatsAppLink,
} from '../../services/calls-api.service';
import { serverMessage } from '../annonce-publication-panel.component';

import { WriteActionDirective } from '../../directives/write-action.directive';
/**
 * Carte « Appels » de la fiche dossier : appeler depuis son téléphone (ou WhatsApp), puis noter
 * l'appel en quelques clics : issue, durée, note, rappel. L'appel noté compte comme premier contact
 * dans les analyses et les suggestions.
 */
@Component({
  selector: 'app-dossier-calls',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [WriteActionDirective, RouterLink, 
    DatePipe,
    FormsModule,
    DsBadgeComponent,
    DsButtonComponent,
    DsCheckboxComponent,
    DsInputComponent,
    DsRadioGroupComponent,
    DsTextareaComponent,
  ],
  host: { '[class.ca-host--open]': 'formOpen()' },
  template: `
      <section class="ca" aria-labelledby="ca-title">
        <h3 class="ca-title" id="ca-title">Appels</h3>
        @if (tel && voice()?.enabled) {
          @if (voice()!.agentPhone) {
            <ds-button appWriteAction variant="marine" size="md" [loading]="dialing()" [disabled]="!!live() && !ended(live()!)" (dsClick)="dial()">Appeler avec le numéro de l’agence</ds-button>
          } @else {
            <p class="ca-muted">Pour appeler avec le numéro de l’agence, indiquez votre téléphone dans <a routerLink="/pro/parametres/profil">Paramètres → Profil</a> : il sonne d’abord.</p>
          }
        }
        @if (live(); as c) {
          <p class="ca-live" role="status">{{ liveText(c) }}</p>
        }
        @if (tel) {
          <div class="ca-actions">
            <a class="ca-link ca-link--primary" [href]="tel" (click)="startCall('PHONE')">Appeler {{ phone }}</a>
            @if (whatsApp) {
              <a class="ca-link" [href]="whatsApp" target="_blank" rel="noopener" (click)="startCall('WHATSAPP')">WhatsApp</a>
            }
          </div>
        } @else {
          <p class="ca-muted">Aucun numéro dans le dossier.</p>
        }

        @if (formOpen()) {
          <form class="ca-form" (ngSubmit)="save()" aria-label="Noter l'appel">
            <ds-radio-group label="Issue" name="ca-outcome" [inline]="true" [options]="outcomes" [(ngModel)]="form.outcome"></ds-radio-group>
            <ds-radio-group label="Sens" name="ca-direction" [inline]="true" [options]="directions" [(ngModel)]="form.direction"></ds-radio-group>
            <ds-radio-group label="Par" name="ca-channel" [inline]="true" [options]="channels" [(ngModel)]="form.channel"></ds-radio-group>
            <div class="ca-row">
              <ds-input label="Heure de l'appel" type="datetime-local" name="ca-at" [(ngModel)]="form.calledAt"></ds-input>
              @if (form.outcome === 'ANSWERED') {
                <ds-input label="Durée (min)" type="number" name="ca-duration" [(ngModel)]="form.duration"></ds-input>
              }
            </div>
            <ds-textarea label="Note" name="ca-note" [rows]="3" [maxLength]="2000" placeholder="Ce que le client a dit, la suite convenue…" [(ngModel)]="form.note"></ds-textarea>
            <ds-checkbox label="À rappeler" description="Crée une tâche à votre nom." [checked]="form.callback" (checkedChange)="form.callback = $event"></ds-checkbox>
            @if (form.callback) {
              <ds-input label="Rappeler le" type="datetime-local" name="ca-callback" [(ngModel)]="form.callbackAt"></ds-input>
            }
            @if (error()) {
              <p class="ca-error" role="alert">{{ error() }}</p>
            }
            <div class="ca-form__actions">
              <ds-button variant="ghost" size="md" (dsClick)="cancel()">Annuler</ds-button>
              <ds-button variant="marine" size="md" nativeType="submit" [loading]="saving()" [disabled]="saving() || !form.outcome">Enregistrer l'appel</ds-button>
            </div>
          </form>
        } @else {
          <ds-button appWriteAction variant="ghost" size="md" (dsClick)="open()">Noter un appel</ds-button>
        }

        @if (calls().length) {
          <ul class="ca-list" aria-label="Derniers appels">
            @for (c of calls().slice(0, 1); track c.id) {
              <li class="ca-item">
                <div class="ca-item__head">
                  <span class="ca-muted">Dernier appel</span>
                  <ds-badge [status]="badge(c.outcome)">{{ c.outcomeLabel }}</ds-badge>
                  <span class="ca-muted">{{ c.direction === 'INBOUND' ? 'Reçu' : 'Sortant' }}{{ c.channel === 'WHATSAPP' ? ' · WhatsApp' : '' }}{{ c.durationMinutes !== null ? ' · ' + c.durationMinutes + ' min' : '' }}</span>
                </div>
                <span class="ca-muted">{{ c.calledAt | date: "d MMM 'à' HH'h'mm" }}{{ c.by ? ' · ' + c.by : '' }}</span>
                @if (c.note) { <p class="ca-note">{{ c.note }}</p> }
                @if (c.callbackAt) { <span class="ca-muted">Rappel prévu le {{ c.callbackAt | date: "d MMM 'à' HH'h'mm" }}</span> }
              </li>
            }
          </ul>
          @if (calls().length > 1) {
            <p class="ca-muted ca-more">Et {{ calls().length - 1 }} appel{{ calls().length > 2 ? 's' : '' }} plus ancien{{ calls().length > 2 ? 's' : '' }} dans l'activité du dossier.</p>
          }
        }
      </section>
  `,
  styles: [`
    :host { display: block; min-width: 0; }
    /* Fiche d'appel ouverte : elle prend sa propre ligne sous le statut. */
    :host(.ca-host--open) { flex: 1 1 100%; }
    .ca { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; }
    .ca-form, .ca-list, .ca-live { flex: 1 1 100%; }
    .ca-title { margin: 0; font-size: 14px; font-weight: 700; color: var(--ds-marine); }
    .ca-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .ca-link {
      display: inline-flex; align-items: center; justify-content: center; min-height: 40px; padding: 0 var(--ds-space-4);
      border-radius: var(--ds-radius-md); border: 1px solid var(--ds-border); background: var(--ds-surface);
      color: var(--ds-text); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none;
    }
    .ca-link:hover { border-color: var(--ds-marine); }
    .ca-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ca-link--primary { background: var(--ds-marine); border-color: var(--ds-marine); color: var(--ds-text-inverse); }
    .ca-form { box-sizing: border-box; max-width: 720px; display: flex; flex-direction: column; gap: var(--ds-space-3); padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-border); }
    .ca-row { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: var(--ds-space-3); }
    .ca-form__actions { display: flex; justify-content: flex-end; flex-wrap: wrap; gap: var(--ds-space-2); }
    .ca-live { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ca-error { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-error); }
    .ca-list { list-style: none; margin: 0; padding: 0; }
    .ca-item { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; }
    .ca-item__head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .ca-muted { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .ca-note { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); white-space: pre-line; }
  `],
})
export class DossierCallsComponent implements OnChanges {
  private readonly api = inject(CallsApiService);
  private readonly toast = inject(DsToastService);
  private readonly voiceApi = inject(VoiceApiService);
  private pollTimer: ReturnType<typeof setTimeout> | null = null;

  /** Téléphonie de l'agence disponible (et numéro de l'agent renseigné). */
  readonly voice = signal<VoiceAvailability | null>(null);
  readonly dialing = signal(false);
  /** Appel en cours lancé par Atlas. */
  readonly live = signal<VoiceCall | null>(null);

  @Input({ required: true }) dossierId!: number;
  @Input() phone: string | null = null;

  readonly calls = signal<CallLog[]>([]);
  readonly formOpen = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly outcomes: DsRadioOption[] = CALL_OUTCOMES.map(o => ({ value: o.value, label: o.label }));
  readonly directions: DsRadioOption[] = [{ value: 'OUTBOUND', label: 'Sortant' }, { value: 'INBOUND', label: 'Reçu' }];
  readonly channels: DsRadioOption[] = [{ value: 'PHONE', label: 'Téléphone' }, { value: 'WHATSAPP', label: 'WhatsApp' }];

  form = this.emptyForm('PHONE');
  tel: string | null = null;
  whatsApp: string | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => { if (this.pollTimer) clearTimeout(this.pollTimer); });
    this.voiceApi.availability().subscribe({ next: (v) => this.voice.set(v), error: () => this.voice.set(null) });
    // Bouton « Appeler le client » des actions rapides : ouvre la fiche d'appel ici.
    effect(() => {
      const requested = this.api.logRequested();
      if (requested !== null && requested === this.dossierId) {
        this.api.logRequested.set(null);
        this.startCall('PHONE');
      }
    });
  }

  ngOnChanges(): void {
    this.tel = telLink(this.phone);
    this.whatsApp = whatsAppLink(this.phone);
    this.load();
  }

  open(): void {
    this.form = this.emptyForm('PHONE');
    this.error.set(null);
    this.formOpen.set(true);
  }

  /** L'agent vient de lancer l'appel : la fiche s'ouvre, datée de maintenant. */
  startCall(channel: CallChannel): void {
    this.form = this.emptyForm(channel);
    this.error.set(null);
    this.formOpen.set(true);
  }

  cancel(): void {
    this.formOpen.set(false);
  }

  save(): void {
    if (!this.form.outcome || this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    const duration = this.form.outcome === 'ANSWERED' && this.form.duration !== null && `${this.form.duration}` !== ''
      ? Number(this.form.duration) : null;
    // Heure proposée non modifiée : le serveur date l'appel, même si le fuseau de l'appareil est faux.
    const untouched = this.form.calledAt === localDateTime(new Date(this.form.openedAt));
    const chosen = !untouched && !!this.form.calledAt;
    this.api.log(this.dossierId, {
      outcome: this.form.outcome,
      direction: this.form.direction,
      channel: this.form.channel,
      durationMinutes: duration,
      note: this.form.note.trim() || null,
      calledAt: chosen ? this.form.calledAt : null,
      minutesAgo: untouched ? Math.max(0, Math.floor((Date.now() - this.form.openedAt) / 60_000)) : null,
      callbackAt: this.form.callback && this.form.callbackAt ? this.form.callbackAt : null,
    }).subscribe({
      next: c => {
        this.saving.set(false);
        this.formOpen.set(false);
        this.calls.set([c, ...this.calls()]);
        this.toast.success(c.taskId ? 'Appel noté, rappel ajouté à vos tâches' : 'Appel noté');
      },
      error: err => {
        this.saving.set(false);
        this.error.set(serverMessage(err, "L'appel n'a pas été enregistré. Réessayez."));
      },
    });
  }

  ended(c: VoiceCall): boolean { return c.status === 'ENDED' || c.status === 'AGENT_UNREACHED' || c.status === 'FAILED'; }

  liveText(c: VoiceCall): string {
    switch (c.status) {
      case 'RINGING_AGENT': return 'Votre téléphone sonne : décrochez pour joindre le client.';
      case 'CONNECTING': return 'Appel du client en cours…';
      case 'AGENT_UNREACHED': return 'Vous n’avez pas décroché : l’appel n’a pas eu lieu.';
      case 'FAILED': return 'L’appel n’a pas abouti.';
      default: return c.outcome === 'ANSWERED' ? 'Appel terminé et noté dans le dossier.' : 'Le client n’a pas répondu : c’est noté dans le dossier.';
    }
  }

  dial(): void {
    this.dialing.set(true);
    this.voiceApi.dial(this.dossierId).subscribe({
      next: (c) => { this.dialing.set(false); this.live.set(c); this.poll(c.id, 0); },
      error: (err) => { this.dialing.set(false); this.toast.error(serverMessage(err, 'L’appel n’a pas pu être lancé.')); },
    });
  }

  /** Suit l'appel toutes les 3 secondes (au plus 30 minutes) ; à la fin, l'appel noté apparaît. */
  private poll(id: number, n: number): void {
    if (n > 600) return;
    this.pollTimer = setTimeout(() => {
      this.voiceApi.call(id).subscribe({
        next: (c) => {
          this.live.set(c);
          if (this.ended(c)) { this.load(); } else { this.poll(id, n + 1); }
        },
        error: () => this.poll(id, n + 1),
      });
    }, 3000);
  }

  badge(outcome: CallOutcome): DsBadgeStatus {
    switch (outcome) {
      case 'ANSWERED': return 'success';
      case 'WRONG_NUMBER': return 'error';
      case 'NO_ANSWER':
      case 'BUSY': return 'warning';
      default: return 'neutral';
    }
  }

  private load(): void {
    if (!this.dossierId) return;
    this.api.list(this.dossierId).subscribe({
      next: list => this.calls.set(list),
      error: () => this.calls.set([]),
    });
  }

  private emptyForm(channel: CallChannel) {
    const opened = new Date();
    const tomorrow = new Date();
    tomorrow.setDate(tomorrow.getDate() + 1);
    tomorrow.setHours(10, 0, 0, 0);
    return {
      outcome: null as CallOutcome | null,
      direction: 'OUTBOUND' as CallDirection,
      channel,
      openedAt: opened.getTime(),
      calledAt: localDateTime(opened),
      duration: null as number | string | null,
      note: '',
      callback: false,
      callbackAt: localDateTime(tomorrow),
    };
  }
}
