import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, Directive, ElementRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { EMPTY, Subject, catchError, filter, switchMap } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import { CallControlComponent, CallStageComponent, DsBadgeComponent, DsButtonComponent, DsDialogService, DsToastService, ParticipantTileComponent } from '../../design-system';
import { CallClosed, CallSource, MeetingCallService } from '../../services/meeting-call.service';
import { MeetingView, MeetingsApiService } from '../../services/meetings-api.service';
import { DEVICE_PROBLEMS, meetingMessage } from '../../utils/meeting-view';
import { MeetingLeaveDialogComponent, MeetingLeaving } from './meeting-leave-dialog.component';
import { MeetingLinkedItemComponent } from './meeting-linked-item.component';
import { MeetingChange, withChange } from './meeting-notes.component';
import { MeetingPanelComponent, MeetingPanelTab } from './meeting-panel.component';

/** Image d'une personne de la salle, suivie quand elle change. */
@Directive({ selector: 'video[appCallVideo]', standalone: true })
export class CallVideoDirective {
  readonly person = input.required<number>({ alias: 'appCallVideo' });
  readonly source = input<CallSource>('camera');

  constructor() {
    const call = inject(MeetingCallService);
    const element: HTMLVideoElement = inject(ElementRef<HTMLVideoElement>).nativeElement;
    // Le son passe par le service ; sans cela le navigateur refuserait de lancer l'image.
    element.muted = true;
    const track = computed(() => call.track(this.person(), this.source()));
    effect((onCleanup) => {
      const t = track();
      if (!t) return;
      t.attach(element);
      onCleanup(() => t.detach(element));
    });
  }
}

const CLOSED: Partial<Record<CallClosed, { title: string; text: string }>> = {
  elsewhere: { title: 'Vous avez rejoint la réunion dans un autre onglet.', text: 'Continuez là-bas. Entrer de nouveau ici fermera l’autre onglet.' },
  removed: { title: 'Vous n’êtes plus dans cette réunion.', text: 'L’hôte ou la direction a changé les participants.' },
  lost: { title: 'La connexion à la salle est perdue.', text: 'Vérifiez votre connexion internet, puis entrez de nouveau.' },
};
/** La présence arrive par la visio quelques secondes après l'entrée ; sans elle on ne peut pas noter. */
const PRESENCE_EVERY = 2000;
const PRESENCE_TRIES = 8;
/** Ensuite plus lentement : Atlas répare une présence perdue toutes les 5 minutes. */
const PRESENCE_SLOW = 30_000;

/** La salle : hors du menu de l'application, toujours sombre. Partir de l'écran, c'est quitter. */
@Component({
  selector: 'app-meeting-room',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    CallControlComponent, CallStageComponent, CallVideoDirective, DsBadgeComponent, DsButtonComponent, MeetingLinkedItemComponent, MeetingPanelComponent, ParticipantTileComponent,
  ],
  template: `
    @if (closed(); as c) {
      <main class="mo-closed" data-theme="dark">
        <div role="alert" class="mo-why"><h1>{{ c.title }}</h1><p>{{ c.text }}</p></div>
        <ds-button variant="copper" (dsClick)="back()">Revenir à l’entrée</ds-button>
      </main>
    } @else if (entered) {
      <main class="mo">
        <ds-call-stage [title]="view()?.meeting?.title ?? 'Réunion'" [count]="call.people().length || 1" [sharing]="staged()" [panelOpen]="panel()">
          <div slot="status" class="mo-status">
            <span role="status">{{ hands() }}</span>
            @if (call.people().length) { <ds-badge status="info">{{ call.people().length }} présent{{ call.people().length > 1 ? 's' : '' }}</ds-badge> }
          </div>
          <div slot="notice" class="mo-notices">
            @if (call.state() === 'connecting') { <p class="mo-notice" role="status">Connexion à la salle…</p> }
            @else if (call.state() === 'reconnecting') { <p class="mo-notice mo-notice--bad" role="status">Connexion perdue. Nous essayons de vous reconnecter…</p> }
            @else if (call.people().length === 1) { <p class="mo-notice" role="status">Vous êtes seul pour l’instant. Les invités ont été prévenus.</p> }
            @if (call.soundBlocked()) { <div class="mo-notice" role="status"><p>Le navigateur a coupé le son de la réunion.</p><ds-button variant="ghost" size="sm" (dsClick)="call.startSound()">Activer le son</ds-button></div> }
            @if (call.deviceProblem(); as p) { <p class="mo-notice" role="status">{{ problems[p] }}</p> }
            @if (refusal(); as why) { <div class="mo-notice mo-notice--bad" role="alert"><p>{{ why }}</p><ds-button variant="ghost" size="sm" (dsClick)="refusal.set(null)">Fermer</ds-button></div> }
          </div>

          <div slot="shared" class="mo-shared">
            @if (call.sharedBy(); as by) {
              @if (by === myId()) {
                <div class="mo-mine"><h2>Vous partagez votre écran</h2><ds-button variant="ghost" (dsClick)="call.shareScreen(false)">Arrêter le partage</ds-button></div>
              } @else {
                <video class="mo-screen" [appCallVideo]="by" source="screen" autoplay playsinline [attr.aria-label]="'Écran de ' + nameOf(by)"></video>
              }
            } @else if (call.presented(); as p) {
              <app-meeting-linked-item [kind]="p.kind" [itemId]="p.id" [by]="p.by === myId() ? 'vous' : nameOf(p.by)"></app-meeting-linked-item>
              @if (p.by === myId()) { <ds-button class="mo-stop" variant="ghost" (dsClick)="call.stopPresenting()">Arrêter la présentation</ds-button> }
            }
          </div>

          @for (p of call.people(); track p.id) {
            <ds-participant-tile [name]="p.name" [label]="p.me ? 'Vous' : p.name" [video]="p.cameraOn" [speaking]="p.speaking" [muted]="!p.micOn" [handRaised]="p.handRaised" [compact]="staged()">
              <video class="mo-video" [class.mo-video--me]="p.me" [appCallVideo]="p.id" autoplay playsinline aria-hidden="true"></video>
            </ds-participant-tile>
          }

          <aside slot="panel" class="mo-panel" aria-label="Suivi de la réunion">
            <!-- Toujours là, caché par la salle : ce qui est écrit ne se perd pas en fermant le panneau. -->
            <app-meeting-panel [view]="view()" [failed]="failed()" [(tab)]="tab" [unread]="unread()" (changed)="change($event)" (saved)="again.next()" (stale)="again.next()"></app-meeting-panel>
          </aside>

          <ds-call-control slot="controls" [icon]="me()?.micOn ? 'mic' : 'mic-off'" label="Micro" [pressed]="!!me()?.micOn" [tone]="me()?.micOn ? 'default' : 'off'" [disabled]="!ready()" (dsClick)="call.setMic(!me()?.micOn)"></ds-call-control>
          <ds-call-control slot="controls" [icon]="me()?.cameraOn ? 'video' : 'video-off'" label="Caméra" [pressed]="!!me()?.cameraOn" [tone]="me()?.cameraOn ? 'default' : 'off'" [disabled]="!ready()" (dsClick)="call.setCamera(!me()?.cameraOn)"></ds-call-control>
          @if (canShare) { <ds-call-control slot="controls" icon="monitor" label="Partager" [desktopOnly]="true" [pressed]="sharing()" [tone]="sharing() ? 'on' : 'default'" [disabled]="!ready()" (dsClick)="share()"></ds-call-control> }
          <ds-call-control slot="controls" icon="hand" label="Main" [pressed]="!!me()?.handRaised" [tone]="me()?.handRaised ? 'on' : 'default'" [disabled]="!ready()" (dsClick)="call.raiseHand(!me()?.handRaised)"></ds-call-control>
          <ds-call-control slot="controls" icon="tasks" label="Suivi" [pressed]="panel()" [tone]="panel() ? 'on' : 'default'" (dsClick)="panel.set(!panel())"></ds-call-control>
          <ds-call-control slot="controls" icon="log-out" label="Quitter" tone="leave" [disabled]="ending()" (dsClick)="quit()"></ds-call-control>
        </ds-call-stage>
      </main>
    }
  `,
  styles: [`
    .mo { display: block; height: 100vh; height: 100dvh; }
    .mo p, .mo-closed p { margin: 0; }
    .mo-status { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); font-size: 13px; }
    .mo-notices { display: grid; gap: var(--ds-space-2); }
    .mo-notice { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); padding: 10px 14px; border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); }
    .mo-notice--bad { background: var(--ds-error-hl); color: var(--ds-error); }
    .mo-shared { height: 100%; }
    .mo-screen { display: block; width: 100%; height: 100%; object-fit: contain; }
    .mo-mine { display: grid; place-content: center; justify-items: center; gap: var(--ds-space-3); height: 100%; min-height: 160px; }
    .mo-mine h2 { margin: 0; font-family: var(--ds-font-display); font-size: 20px; font-weight: 500; }
    .mo-stop { margin: 0 var(--ds-space-6) var(--ds-space-6); }
    .mo-video { width: 100%; height: 100%; object-fit: cover; }
    .mo-video--me { transform: scaleX(-1); }
    .mo-panel { min-height: 0; height: 100%; }
    .mo-closed { display: grid; place-content: center; justify-items: center; gap: var(--ds-space-4); min-height: 100vh; padding: var(--ds-space-6); box-sizing: border-box; text-align: center; background: var(--ds-bg); color: var(--ds-text); }
    .mo-why { display: grid; gap: var(--ds-space-4); }
    .mo-closed h1 { margin: 0; font-family: var(--ds-font-display); font-size: 24px; font-weight: 500; color: var(--ds-text); }
  `],
})
export class MeetingRoomComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly router = inject(Router);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);
  private readonly destroyed = inject(DestroyRef);
  readonly call = inject(MeetingCallService);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  readonly view = signal<MeetingView | null>(null);
  readonly panel = signal(window.innerWidth >= 1024);
  readonly tab = signal<MeetingPanelTab>('suivi');
  /** Suivi jamais lu, et la dernière lecture a échoué. */
  readonly failed = signal(false);
  readonly refusal = signal<string | null>(null);
  /** « Terminer pour tous » est parti : la page suivante est le compte rendu. */
  readonly ending = signal(false);
  readonly again = new Subject<void>();
  readonly entered: boolean;
  readonly canShare = !!navigator.mediaDevices?.getDisplayMedia;
  readonly problems = DEVICE_PROBLEMS;

  readonly me = computed(() => this.call.people().find((p) => p.me));
  readonly myId = computed(() => this.me()?.id ?? 0);
  readonly ready = computed(() => this.call.state() === 'connected');
  readonly sharing = computed(() => !!this.myId() && this.call.sharedBy() === this.myId());
  readonly staged = computed(() => this.call.sharedBy() !== null || this.call.presented() !== null);
  readonly closed = computed(() => {
    const why = this.call.closedReason();
    return (why && CLOSED[why]) ?? null;
  });
  readonly hands = computed(() => {
    const up = this.call.people().filter((p) => p.handRaised);
    const others = up.filter((p) => !p.me).map((p) => p.name);
    if (!others.length) return up.length ? 'Vous levez la main' : '';
    return others.length === 1 ? `${others[0]} lève la main` : `${others.length} mains levées`;
  });
  private readonly read = signal(0);
  private readonly received = computed(() => this.call.chat().filter((l) => !l.mine));
  readonly unread = computed(() => this.received().filter((l) => l.id > this.read()).length);

  constructor() {
    const access = this.call.take(this.id);
    this.entered = !!access;
    if (!access) {
      // Rechargée ou ouverte par son adresse : on repasse par l'entrée, caméra coupée.
      void this.router.navigate(['/pro/reunions', this.id], { replaceUrl: true });
      return;
    }
    this.readings();
    this.reactions();
    this.destroyed.onDestroy(() => this.call.leave());
    void this.call.connect(access, this.call.wanted());
  }

  nameOf(id: number): string {
    return this.call.people().find((p) => p.id === id)?.name ?? '';
  }

  change(c: MeetingChange): void { this.view.update((v) => withChange(v, c)); }

  share(): void {
    if (this.sharing()) return void this.call.shareScreen(false);
    if (this.taken()) return;
    this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '440px',
      data: {
        title: 'Partager votre écran\u00a0?', message: 'Vos collègues verront tout ce que vous partagez, même ce qu’ils n’ont pas le droit d’ouvrir dans Atlas.',
        confirmLabel: 'Choisir quoi partager', cancelLabel: 'Annuler', icon: 'monitor',
      },
    }).closed.pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe(() => {
      // Quelqu'un a pu commencer pendant la question.
      if (!this.taken()) void this.call.shareScreen(true).then((shared) => { if (!shared) this.taken(); });
    });
  }

  quit(): void {
    const canEnd = !!this.view()?.meeting.canEdit;
    this.dialogs.open<MeetingLeaving>(MeetingLeaveDialogComponent, { width: '480px', data: { canEnd } }).closed
      .pipe(takeUntilDestroyed(this.destroyed)).subscribe((choice) => {
        if (choice === 'end') this.end();
        if (choice !== 'leave') return;
        this.call.leave();
        void this.router.navigate(['/pro/reunions']);
      });
  }

  back(): void {
    void this.router.navigate(['/pro/reunions', this.id]);
  }

  private end(): void {
    this.ending.set(true);
    this.refusal.set(null);
    this.api.end(this.id).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: () => {
        this.call.leave();
        void this.router.navigate(['/pro/reunions', this.id, 'compte-rendu']);
      },
      error: (e: HttpErrorResponse) => {
        this.ending.set(false);
        this.refusal.set(meetingMessage(e, 'La réunion n’a pas pu être terminée. Réessayez dans un instant.'));
        // Quelqu'un d'autre l'a terminée pendant ce temps.
        if (untracked(this.call.closedReason) === 'ended') this.back();
      },
    });
  }

  private taken(): boolean {
    const who = this.call.busyWith();
    this.refusal.set(who ? `${who} partage déjà. Attendez la fin pour partager à votre tour.` : null);
    return !!who;
  }

  private readings(): void {
    let tries = 0;
    let timer: ReturnType<typeof setTimeout> | undefined;
    this.destroyed.onDestroy(() => clearTimeout(timer));
    this.again.pipe(
      switchMap(() => this.api.get(this.id).pipe(catchError(() => {
        this.failed.set(true);
        later();
        return EMPTY;
      }))),
      takeUntilDestroyed(),
    ).subscribe((v) => {
      this.view.set(v);
      this.failed.set(false);
      this.call.rename(v.participants);
      clearTimeout(timer);
      if (v.canNote) tries = 0;
      else later();
    });
    const later = () => {
      clearTimeout(timer);
      if (untracked(this.call.closedReason)) return;
      timer = setTimeout(() => this.again.next(), tries++ < PRESENCE_TRIES ? PRESENCE_EVERY : PRESENCE_SLOW);
    };
  }

  private reactions(): void {
    const from = { notes: this.call.notesChanged(), muted: this.call.mutedByOther(), displaced: this.call.displaced() };
    let connected = false;
    effect(() => {
      const notes = this.call.notesChanged();
      const first = !connected && this.call.state() === 'connected';
      if (first) connected = true;
      if (!first && notes === from.notes) return;
      from.notes = notes;
      this.again.next();
    });
    // Invité après mon entrée : son nom est dans Atlas, pas dans la visio.
    const asked = new Set<number>();
    effect(() => {
      const known = this.view()?.participants;
      const strangers = this.call.people().filter((p) => known && !known.some((k) => k.id === p.id) && !asked.has(p.id));
      if (!strangers.length) return;
      strangers.forEach((p) => asked.add(p.id));
      this.again.next();
    });
    effect(() => {
      const muted = this.call.mutedByOther();
      if (muted === from.muted) return;
      from.muted = muted;
      this.toasts.info('Votre micro a été coupé. Vous pouvez le rouvrir.');
    });
    // Deux partages au même instant : le mien s'est arrêté, on dit pour qui.
    effect(() => {
      const displaced = this.call.displaced();
      if (displaced === from.displaced) return;
      from.displaced = displaced;
      untracked(() => this.taken());
    });
    let announced = 0;
    effect(() => {
      const last = this.received().at(-1);
      if (!last || last.id === announced) return;
      announced = last.id;
      if (untracked(() => !this.panel())) this.toasts.info(`Nouveau message de ${last.name}`);
    });
    effect(() => {
      const last = this.received().at(-1);
      if (last && this.panel() && this.tab() === 'discussion') this.read.set(last.id);
    });
    effect(() => {
      if (this.call.closedReason() !== 'ended' || untracked(this.ending)) return;
      this.toasts.info('La salle est fermée.');
      this.back();
    });
  }
}
