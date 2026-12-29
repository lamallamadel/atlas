import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, model, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsInputComponent, DsTabsComponent, DsToastService, MessagingThreadComponent } from '../../design-system';
import type { DsMessage } from '../../design-system/patterns/messaging-thread/messaging-thread.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { CallPerson, MeetingCallService } from '../../services/meeting-call.service';
import { MeetingLink, MeetingView, MeetingsApiService } from '../../services/meetings-api.service';
import { meetingMessage } from '../../utils/meeting-view';
import { MeetingChange, MeetingNotesComponent } from './meeting-notes.component';

export type MeetingPanelTab = 'suivi' | 'participants' | 'discussion';

/** Panneau de la salle : notes partagées, personnes, discussion. */
@Component({
  selector: 'app-meeting-panel',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsInputComponent, DsTabsComponent, MeetingNotesComponent, MessagingThreadComponent, WriteActionDirective],
  template: `
    <ds-tabs [tabs]="tabs()" [activeTab]="tab()" label="Panneau de la réunion" (tabChange)="tab.set($any($event))"></ds-tabs>
    <div class="mp">
      @switch (tab()) {
        @case ('participants') {
          <h2 class="mp-title">Présents ({{ call.people().length }})</h2>
          <ul class="mp-list">
            @for (p of call.people(); track p.id) {
              <li>
                <ds-avatar [name]="p.name" size="sm" aria-hidden="true"></ds-avatar>
                <span class="mp-name">{{ p.name }}{{ p.me ? ' (vous)' : '' }}</span>
                @if (p.handRaised) { <ds-badge size="sm" status="info">Main levée</ds-badge> }
                @if (p.micOn && !p.me && view()?.meeting?.canEdit) {
                  <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Couper le micro de ' + p.name" (dsClick)="mute(p)">Couper</ds-button>
                }
              </li>
            }
          </ul>
          @if (missing(); as rest) {
            @if (rest.length) {
              <h2 class="mp-title">Pas encore là ({{ rest.length }})</h2>
              <ul class="mp-list">
                @for (p of rest; track p.id) { <li><ds-avatar [name]="p.name" size="sm" aria-hidden="true"></ds-avatar><span class="mp-name">{{ p.name }}</span>@if (p.reply === 'DECLINED') { <ds-badge size="sm">Décliné</ds-badge> }</li> }
              </ul>
            }
          }
        }
        @case ('discussion') {
          <p class="mp-muted">La discussion n’est pas conservée après la réunion.</p>
          @if (messages().length) { <ds-messaging-thread [messages]="messages()" ariaLabel="Discussion"></ds-messaging-thread> }
          <form class="mp-form" (ngSubmit)="say()">
            <ds-input label="Message" name="mp-message" inputId="mp-message" autocomplete="off" [error]="unsent()" [ngModel]="text()" (ngModelChange)="text.set($event)"></ds-input>
            <ds-button nativeType="submit" [disabled]="!text().trim()">Envoyer</ds-button>
          </form>
        }
      }
      <!-- Caché, pas retiré : une note commencée survit à un changement d'onglet. -->
      <div class="mp-notes" [hidden]="tab() !== 'suivi'">
        @if (refusal(); as why) { <p class="mp-alert" role="alert">{{ why }}</p> }
        @if (view(); as v) {
          @if (v.link; as l) {
            <section class="mp-link">
              <h2 class="mp-title">{{ l.kind === 'DOSSIER' ? 'Dossier lié' : 'Annonce liée' }}</h2>
              <p>{{ l.title ?? 'Élément hors de vos droits' }}</p>
              @if (l.title) {
                @if (mine(l)) { <ds-button variant="ghost" size="sm" (dsClick)="call.stopPresenting()">Arrêter la présentation</ds-button> }
                @else { <ds-button variant="ghost" size="sm" prefixIcon="monitor" [disabled]="!!busyWith()" (dsClick)="call.present(l.kind, l.id)">Présenter à l’équipe</ds-button> }
                @if (busyWith(); as who) { <p class="mp-muted">{{ who }} partage déjà. Attendez la fin.</p> }
              }
            </section>
          }
          <app-meeting-notes [view]="v" [(refusal)]="refusal" [agendaFirst]="true" (changed)="changed.emit($event)" (saved)="call.announceNotes(); saved.emit()" (stale)="stale.emit()"></app-meeting-notes>
          @if (!v.canNote) { <p class="mp-muted">Vous pourrez noter dès que votre présence est enregistrée.</p> }
        } @else if (failed()) {
          <p role="alert">Le suivi n’a pas pu être chargé.</p>
          <ds-button variant="ghost" size="sm" (dsClick)="stale.emit()">Réessayer</ds-button>
        } @else { <p class="mp-muted" aria-busy="true">Chargement…</p> }
      </div>
    </div>
  `,
  styles: [`
    :host { display: flex; flex-direction: column; min-height: 0; height: 100%; }
    .mp { display: grid; align-content: start; gap: 14px; padding: var(--ds-space-4); overflow: auto; }
    .mp-notes { display: grid; gap: 14px; justify-items: stretch; }
    .mp-notes[hidden] { display: none; }
    .mp p { margin: 0; overflow-wrap: anywhere; }
    .mp-title { margin: 0; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; }
    .mp-list { list-style: none; margin: 0; padding: 0; }
    .mp-list li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); padding: 8px 0; }
    .mp-list li + li { border-top: 1px solid var(--ds-divider); }
    .mp-name { flex: 1; min-width: 0; overflow-wrap: anywhere; }
    .mp-muted { color: var(--ds-text-muted); }
    .mp-link, .mp-form { display: grid; gap: var(--ds-space-2); justify-items: start; }
    .mp-form ds-input { width: 100%; }
    .mp-alert { padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-error-hl); color: var(--ds-error); }
  `],
})
export class MeetingPanelComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly toasts = inject(DsToastService);
  private readonly destroyed = inject(DestroyRef);
  readonly call = inject(MeetingCallService);

  readonly view = input.required<MeetingView | null>();
  readonly tab = model<MeetingPanelTab>('suivi');
  /** Messages non lus. */
  readonly unread = input(0);
  /** La lecture a échoué et rien n'est encore affiché. */
  readonly failed = input(false);
  readonly changed = output<MeetingChange>();
  /** Enregistré par Atlas : une lecture partie avant ne doit plus compter. */
  readonly saved = output<void>();
  readonly stale = output<void>();

  readonly refusal = signal<string | null>(null);
  readonly text = signal('');
  readonly unsent = signal<string | null>(null);
  readonly busyWith = computed(() => this.call.busyWith());
  readonly tabs = computed(() => [
    { value: 'suivi', label: 'Suivi' }, { value: 'participants', label: 'Participants' },
    { value: 'discussion', label: 'Discussion', ...(this.unread() ? { badge: this.unread() } : {}) },
  ]);
  readonly missing = computed(() => {
    const here = new Set(this.call.people().map((p) => p.id));
    return (this.view()?.participants ?? []).filter((p) => !here.has(p.id));
  });
  readonly messages = computed<DsMessage[]>(() => this.call.chat().map((l) => ({
    id: l.id, content: l.text, direction: l.mine ? 'outbound' : 'inbound', senderName: l.name, time: l.at.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' }),
  })));

  mine(l: MeetingLink): boolean {
    const p = this.call.presented();
    return !!p && p.kind === l.kind && p.id === l.id && !!this.call.people().find((x) => x.me && x.id === p.by);
  }

  mute(p: CallPerson): void {
    this.api.mute(this.view()!.meeting.id, p.id).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: () => this.toasts.success(`Le micro de ${p.name} est coupé. Seule cette personne peut le rouvrir.`),
      error: (e: HttpErrorResponse) => this.toasts.error(meetingMessage(e, 'Le micro n’a pas pu être coupé. Réessayez dans un instant.')),
    });
  }

  async say(): Promise<void> {
    const text = this.text();
    if (!text.trim()) return;
    const sent = await this.call.say(text);
    this.unsent.set(sent ? null : 'Le message n’est pas parti. Réessayez.');
    if (sent && this.text() === text) this.text.set('');
  }
}
