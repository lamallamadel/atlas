import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, Subject, catchError, combineLatest, filter, map, of, startWith, switchMap, tap } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import {
  DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsDialogService, DsEmptyStateComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { MEETING_FEATURE, MeetingReply, MeetingView, MeetingsApiService } from '../../services/meetings-api.service';
import { MODULE_OFF, NO_VIDEO, REPLIES, meetingBadge, meetingDay, meetingInfo, meetingMessage, meetingReported } from '../../utils/meeting-view';
import { MeetingFormDialogComponent } from './meeting-form-dialog.component';
import { MeetingLobbyComponent } from './meeting-lobby.component';

const ROOM_EARLY = 10 * 60_000;
/** Horloges décalées : la page redemande, sans insister. */
const ROOM_RETRY = 30_000;
const ROOM_FAR = 24 * 3_600_000;

/** Une réunion : ordre du jour, réponses, et ce que la personne connectée peut y faire. */
@Component({
  selector: 'app-reunion',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, MeetingLobbyComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      @if (!enabled()) {
        <ds-page-header eyebrow="Activité" titleBefore="Atlas" titleAccent="Meeting"></ds-page-header>
        <ds-empty-state icon="video-off" [title]="moduleOff" description="L’administrateur peut en demander l’activation à l’équipe Atlas."></ds-empty-state>
      } @else if (view(); as v) {
        <ds-page-header eyebrow="Atlas Meeting" eyebrowLink="/pro/reunions" [titleBefore]="v.meeting.title" [description]="when()">
          @if (open()) {
            <ng-container slot="actions">
              @if (invited()) {
                @if (v.meeting.myReply !== 'DECLINED') { <ds-button appWriteAction variant="ghost" [disabled]="busy()" (dsClick)="reply('DECLINED')">Décliner</ds-button> }
                @if (v.meeting.myReply !== 'ACCEPTED') { <ds-button appWriteAction variant="marine" [disabled]="busy()" (dsClick)="reply('ACCEPTED')">Accepter</ds-button> }
              }
              @if (v.meeting.canEdit) {
                @if (v.meeting.status === 'PLANNED') { <ds-button appWriteAction variant="ghost" [disabled]="busy()" (dsClick)="cancel()">Annuler la réunion</ds-button> }
                <ds-button appWriteAction [variant]="invited() ? 'ghost' : 'marine'" [disabled]="busy()" (dsClick)="edit(v)">Modifier</ds-button>
              }
            </ng-container>
          }
        </ds-page-header>

        @if (refusal(); as why) { <div class="pro-failed" role="alert"><p>{{ why }}</p></div> }
        @if (v.meeting.status === 'CANCELLED') {
          <p class="ru-note" role="status">Cette réunion est annulée. Le créneau de chacun est libéré.</p>
        } @else if (v.meeting.status === 'ENDED') {
          <p class="ru-note" role="status">Cette réunion est terminée. Seul son compte rendu se complète encore. <a class="ru-link" [routerLink]="['/pro/reunions', v.meeting.id, 'compte-rendu']">Ouvrir le compte rendu</a></p>
        } @else {
          <div class="ru-state">
            @if (badge(v.meeting); as b) { <ds-badge [status]="b.status">{{ b.label }}</ds-badge> }
            @if (v.videoReady && v.joinCode) { <span class="pro-muted">Code de la réunion : <strong class="ru-code">{{ v.joinCode }}</strong></span> }
            @if (!v.videoReady) { <span class="pro-muted">{{ noVideo }}</span> }
            @if (reported(v.meeting)) { <a class="ru-link" [routerLink]="['/pro/reunions', v.meeting.id, 'compte-rendu']">Ouvrir le compte rendu</a> }
          </div>
        }

        @if (v.videoReady && open()) {
          @if (v.meeting.myReply) { <app-meeting-lobby [meetingId]="v.meeting.id" [canEnter]="v.meeting.canEnter" [name]="myName()" (refused)="again.next()"></app-meeting-lobby> }
          @else { <p class="ru-note">Vous n’êtes pas invité à cette réunion : vous la lisez, sans pouvoir entrer dans la salle.</p> }
        }

        <div class="ru-grid">
          <ds-card>
            <h2 class="ru-title">Ordre du jour</h2>
            @if (v.agenda.length) {
              <ol class="ru-agenda">@for (a of v.agenda; track a.id) { <li>{{ a.title }}</li> }</ol>
            } @else { <p class="pro-muted">Aucun point à l’ordre du jour.</p> }
            @if (v.link; as l) {
              <h3 class="ru-sub">{{ l.kind === 'DOSSIER' ? 'Dossier lié' : 'Annonce liée' }}</h3>
              @if (l.title) { <a class="ru-link" [routerLink]="[l.kind === 'DOSSIER' ? '/pro/dossiers' : '/pro/annonces', l.id]">{{ l.title }}</a> }
              @else { <p class="pro-muted">Élément hors de vos droits</p> }
            }
          </ds-card>
          <ds-card>
            <h2 class="ru-title">Participants</h2>
            <ul class="ru-people">
              @for (p of v.participants; track p.id) {
                <li>
                  <ds-avatar [name]="p.name" size="sm" aria-hidden="true"></ds-avatar><span class="ru-name">{{ p.name }}</span>
                  @if (p.userId === v.meeting.hostId) { <span class="pro-muted">Hôte</span> }
                  @else { <ds-badge size="sm" [status]="replies[p.reply].status">{{ replies[p.reply].label }}</ds-badge> }
                </li>
              }
            </ul>
          </ds-card>
        </div>
      } @else {
        <ds-page-header eyebrow="Atlas Meeting" eyebrowLink="/pro/reunions" [titleBefore]="failed() === 404 ? 'Réunion introuvable' : 'Réunion'"></ds-page-header>
        @if (failed() === 404) {
          <ds-empty-state icon="calendar" title="Vous n’avez pas accès à cette réunion" description="Elle n’existe plus, ou vous n’y êtes pas invité."></ds-empty-state>
        } @else if (failed() !== null) {
          <div class="pro-failed" role="alert"><p>La réunion n’a pas pu être chargée.</p><ds-button variant="ghost" size="sm" (dsClick)="again.next()">Réessayer</ds-button></div>
        } @else {
          <ds-card><div aria-busy="true" aria-label="Chargement"><ds-skeleton variant="rect" height="160px"></ds-skeleton></div></ds-card>
        }
      }
    </div>
  `,
  styles: [`
    .ru-note { margin: 0; padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); color: var(--ds-text); }
    .ru-state { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); }
    .ru-code { color: var(--ds-text); user-select: all; }
    .ru-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 320px), 1fr)); gap: 18px; align-items: start; }
    .ru-title { margin: 0 0 10px; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; }
    .ru-sub { margin: 18px 0 6px; font-size: 13px; font-weight: 600; color: var(--ds-text-muted); }
    .ru-agenda { margin: 0; padding-inline-start: 20px; }
    .ru-agenda li { padding: 6px 0; overflow-wrap: anywhere; }
    .ru-link { padding: 0; color: var(--ds-marine); overflow-wrap: anywhere; }
    .ru-people { list-style: none; margin: 0; padding: 0; }
    .ru-people li { display: flex; align-items: center; gap: var(--ds-space-3); padding: 10px 0; }
    .ru-people li + li { border-top: 1px solid var(--ds-divider); }
    .ru-people li:last-child { padding-bottom: 0; }
    .ru-name { flex: 1; min-width: 0; overflow-wrap: anywhere; }
  `],
})
export class ReunionComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);
  private readonly features = inject(FeatureService);
  private readonly destroyed = inject(DestroyRef);
  private readonly me = inject(AuthService).getUserId();
  private readonly route = inject(ActivatedRoute);

  readonly view = signal<MeetingView | null>(null);
  /** Code HTTP de l'échec ; `null` tant que rien n'a échoué. */
  readonly failed = signal<number | null>(null);
  readonly refusal = signal<string | null>(null);
  readonly busy = signal(false);
  readonly again = new Subject<void>();
  readonly enabled = computed(() => !this.features.ready() || this.features.isEnabled(MEETING_FEATURE));
  readonly open = computed(() => ['PLANNED', 'LIVE'].includes(this.view()?.meeting.status ?? ''));
  /** Invité, et pas hôte : l'hôte annule, il ne décline pas. */
  readonly invited = computed(() => !!this.view()?.meeting.myReply && this.view()!.meeting.hostId !== this.me);
  readonly myName = computed(() => this.view()?.participants.find((p) => p.userId === this.me)?.name ?? '');
  readonly when = computed(() => {
    const m = this.view()!.meeting;
    return `${meetingDay(m.startTime)} à ${m.startTime.slice(11, 16)} · ${meetingInfo(m, this.me)}`;
  });

  readonly moduleOff = MODULE_OFF;
  readonly noVideo = NO_VIDEO;
  readonly replies = REPLIES;
  readonly badge = meetingBadge;
  readonly reported = meetingReported;

  constructor() {
    this.features.load();
    const ready = toObservable(computed(() => this.features.ready() && this.enabled())).pipe(filter(Boolean));
    const id = this.route.paramMap.pipe(map((p) => Number(p.get('id'))), tap(() => this.view.set(null)));
    combineLatest([id, this.again.pipe(startWith(undefined)), ready])
      .pipe(
        tap(() => { this.failed.set(null); this.refusal.set(null); }),
        switchMap(([n]) => this.api.get(n).pipe(catchError((e: HttpErrorResponse) => of(e.status)))),
        takeUntilDestroyed(),
      )
      .subscribe((r) => {
        if (typeof r === 'number') { this.view.set(null); this.failed.set(r); }
        else this.view.set(r);
      });
    // La salle ouvre 10 minutes avant : la page restée ouverte le voit sans recharger.
    effect((onCleanup) => {
      const v = this.view();
      if (!v?.videoReady || !v.meeting.myReply || v.meeting.canEnter || !this.open()) return;
      const now = Date.now();
      const wait = Math.max(ROOM_RETRY, new Date(v.meeting.startTime).getTime() - ROOM_EARLY - now);
      if (now >= new Date(v.meeting.endTime).getTime() || wait > ROOM_FAR) return;
      const timer = setTimeout(() => this.again.next(), wait);
      onCleanup(() => clearTimeout(timer));
    });
  }

  reply(value: MeetingReply): void {
    const id = this.view()!.meeting.id;
    const done = value === 'ACCEPTED' ? 'Invitation acceptée' : 'Invitation déclinée, votre créneau est libre';
    this.run(this.api.reply(id, value), done, (e) => {
      if (e.status !== 409 || !String(e.error?.detail ?? '').startsWith('MEETING_SLOT_TAKEN')) return false;
      this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
        width: '440px',
        data: { title: 'Accepter quand même\u00a0?', message: `${meetingMessage(e, '')} Atlas ne déplace rien à votre place.`, confirmLabel: 'Accepter quand même', cancelLabel: 'Ne pas accepter', icon: 'calendar' },
      }).closed.pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe(() => this.run(this.api.reply(id, value, true), done));
      return true;
    });
  }

  edit(meeting: MeetingView): void {
    this.dialogs.open<boolean>(MeetingFormDialogComponent, { width: '600px', data: { meeting } }).closed
      .pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe(() => this.again.next());
  }

  cancel(): void {
    const { id, weekly } = this.view()!.meeting;
    this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '440px',
      data: { title: 'Annuler cette réunion\u00a0?', message: `Les participants seront prévenus et leur créneau libéré.${weekly ? ' Les autres semaines restent comme prévu.' : ''}`, confirmLabel: 'Annuler la réunion', cancelLabel: 'Garder la réunion', icon: 'close' },
    }).closed.pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe(() => this.run(this.api.cancel(id), 'Réunion annulée'));
  }

  /** `handled` : le refus est traité autrement que par sa phrase à l'écran. */
  private run(call: Observable<MeetingView>, done: string, handled: (e: HttpErrorResponse) => boolean = () => false): void {
    this.busy.set(true);
    this.refusal.set(null);
    call.pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (v) => {
        this.busy.set(false);
        // La page montre peut-être déjà une autre réunion.
        if (this.view()?.meeting.id === v.meeting.id) this.view.set(v);
        this.toasts.success(done);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        if (handled(e)) return;
        this.refusal.set(meetingMessage(e, 'Le changement n’a pas pu être enregistré. Réessayez dans un instant.'));
      },
    });
  }
}
