import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute } from '@angular/router';
import { Observable, Subject, catchError, combineLatest, filter, map, of, startWith, switchMap, tap } from 'rxjs';
import {
  DsAvatarComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { FeatureService } from '../../services/feature.service';
import { MEETING_FEATURE, MeetingView, MeetingsApiService } from '../../services/meetings-api.service';
import { ATTENDANCES, MODULE_OFF, meetingDay, meetingMessage } from '../../utils/meeting-view';
import { MeetingChange, MeetingNotesComponent, withChange } from './meeting-notes.component';

/** Compte rendu d'une réunion : décisions, actions, points traités et présences (UC-MTG5). */
@Component({
  selector: 'app-meeting-report',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsAvatarComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, MeetingNotesComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      @if (!enabled()) {
        <ds-page-header eyebrow="Activité" titleBefore="Atlas" titleAccent="Meeting"></ds-page-header>
        <ds-empty-state icon="video-off" [title]="moduleOff" description="L’administrateur peut en demander l’activation à l’équipe Atlas."></ds-empty-state>
      } @else if (view(); as v) {
        <ds-page-header eyebrow="Atlas Meeting" [eyebrowLink]="'/pro/reunions/' + v.meeting.id" titleBefore="Compte" titleAccent="rendu" [description]="when()">
          @if (canSend()) {
            <ng-container slot="actions">
              <ds-button appWriteAction variant="copper" prefixIcon="tasks" [disabled]="busy() || !left()" (dsClick)="send()">{{ sendLabel() }}</ds-button>
            </ng-container>
          }
        </ds-page-header>

        @if (refusal(); as why) { <div class="pro-failed" role="alert"><p>{{ why }}</p></div> }
        @if (v.meeting.status === 'CANCELLED') { <p class="mr-note" role="status">Cette réunion est annulée. Son compte rendu ne se modifie plus.</p> }
        @if (canSend() && !left()) { <p class="pro-muted mr-why">{{ v.actions.length ? 'Toutes les actions sont déjà dans les tâches.' : 'Aucune action à ajouter.' }}</p> }

        <div class="mr-grid">
          <app-meeting-notes [view]="v" [(busy)]="busy" [(refusal)]="refusal" (changed)="change($event)" (stale)="reread()"></app-meeting-notes>

          <ds-card>
            <h2 class="mr-title">Présences</h2>
            @for (g of presences(); track g.label) {
              <h3 class="mr-group">{{ g.label }} ({{ g.people.length }})</h3>
              <ul class="mr-list">
                @for (p of g.people; track p.id) { <li><ds-avatar [name]="p.name" size="sm" aria-hidden="true"></ds-avatar><span class="mr-text">{{ p.name }}</span></li> }
              </ul>
            } @empty { <p class="pro-muted">Présences non relevées</p> }
          </ds-card>
        </div>
      } @else {
        <ds-page-header eyebrow="Atlas Meeting" eyebrowLink="/pro/reunions" [titleBefore]="failed() === 404 ? 'Compte rendu introuvable' : 'Compte rendu'"></ds-page-header>
        @if (failed() === 404) {
          <ds-empty-state icon="calendar" title="Vous n’avez pas accès à cette réunion" description="Elle n’existe plus, ou vous n’y êtes pas invité."></ds-empty-state>
        } @else if (failed() !== null) {
          <div class="pro-failed" role="alert"><p>Le compte rendu n’a pas pu être chargé.</p><ds-button variant="ghost" size="sm" (dsClick)="again.next()">Réessayer</ds-button></div>
        } @else {
          <ds-card><div aria-busy="true" aria-label="Chargement"><ds-skeleton variant="rect" height="160px"></ds-skeleton></div></ds-card>
        }
      }
    </div>
  `,
  styles: [`
    .mr-note { margin: 0; padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); color: var(--ds-text); }
    .mr-why { margin: 0; }
    .mr-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 380px), 1fr)); gap: 18px; align-items: start; }
    .mr-title { margin: 0 0 10px; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; }
    .mr-title:focus { outline: none; }
    .mr-group { margin: 14px 0 0; font-size: 13px; font-weight: 600; color: var(--ds-text-muted); }
    .mr-list { list-style: none; margin: 0; padding: 0; }
    .mr-list li { display: flex; align-items: center; gap: var(--ds-space-3); padding: 10px 0; }
    .mr-list li + li { border-top: 1px solid var(--ds-divider); }
    .mr-text { flex: 1; min-width: 0; overflow-wrap: anywhere; }
  `],
})
export class MeetingReportComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly toasts = inject(DsToastService);
  private readonly features = inject(FeatureService);
  private readonly destroyed = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  private readonly host: HTMLElement = inject(ElementRef<HTMLElement>).nativeElement;

  readonly view = signal<MeetingView | null>(null);
  /** Code HTTP de l'échec ; `null` tant que rien n'a échoué. */
  readonly failed = signal<number | null>(null);
  readonly refusal = signal<string | null>(null);
  readonly busy = signal(false);
  readonly again = new Subject<void>();

  readonly enabled = computed(() => !this.features.ready() || this.features.isEnabled(MEETING_FEATURE));
  /** L'hôte et la direction ; un présent note pendant la réunion, sans envoyer. */
  readonly canSend = computed(() => {
    const v = this.view();
    return !!v && (v.meeting.canEdit || (v.meeting.status === 'ENDED' && v.canNote));
  });
  readonly left = computed(() => this.view()?.actions.filter((a) => !a.sent).length ?? 0);
  readonly sendLabel = computed(() => {
    const n = this.left();
    return n ? `Ajouter ${n} action${n > 1 ? 's' : ''} aux tâches` : 'Actions dans les tâches';
  });
  readonly presences = computed(() =>
    ATTENDANCES.map(({ value, label }) => ({ label, people: (this.view()?.participants ?? []).filter((p) => p.attendance === value) })).filter((g) => g.people.length));
  readonly when = computed(() => {
    const m = this.view()!.meeting;
    return `${m.title} · ${meetingDay(m.startTime)} à ${m.startTime.slice(11, 16)}`;
  });

  readonly moduleOff = MODULE_OFF;

  constructor() {
    this.features.load();
    const ready = toObservable(computed(() => this.features.ready() && this.enabled())).pipe(filter(Boolean));
    const id = this.route.paramMap.pipe(
      map((p) => Number(p.get('id'))),
      tap(() => {
        this.view.set(null);
        this.busy.set(false);
      }),
    );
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
  }

  send(): void {
    this.run((id) => this.api.sendTasks(id), ({ created }) => {
      this.toasts.success(created ? `${created} action${created > 1 ? 's' : ''} ajoutée${created > 1 ? 's' : ''} aux tâches` : 'Les actions étaient déjà dans les tâches');
      this.reread();
      this.focus('mr-actions');
    });
  }

  change(c: MeetingChange): void { this.view.update((v) => withChange(v, c)); }

  /** Le bouton cliqué vient de disparaître ou de se désactiver. */
  private focus(id: string): void {
    this.host.querySelector<HTMLElement>(`#${id}`)?.focus();
  }

  /** Quelqu'un d'autre a changé la réunion ; la raison affichée et la saisie restent. */
  reread(): void {
    const id = this.view()!.meeting.id;
    this.busy.set(true);
    this.api.get(id).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (v) => { if (this.view()?.meeting.id === id) { this.busy.set(false); this.view.set(v); } },
      error: (e: HttpErrorResponse) => {
        if (this.view()?.meeting.id !== id) return;
        this.busy.set(false);
        if (e.status === 404) { this.view.set(null); this.failed.set(404); }
      },
    });
  }

  private run<T>(call: (id: number) => Observable<T>, done: (r: T) => void, undo?: () => void): void {
    const id = this.view()!.meeting.id;
    // La page montre peut-être déjà une autre réunion quand la réponse arrive.
    const here = () => this.view()?.meeting.id === id;
    this.busy.set(true);
    this.refusal.set(null);
    call(id).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (r) => {
        if (!here()) return;
        this.busy.set(false);
        done(r);
      },
      error: (e: HttpErrorResponse) => {
        if (!here()) return;
        this.busy.set(false);
        undo?.();
        this.refusal.set(meetingMessage(e, 'Le changement n’a pas pu être enregistré. Réessayez dans un instant.'));
        if ([403, 404, 409].includes(e.status)) this.reread();
      },
    });
  }
}
