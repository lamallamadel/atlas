import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { CallControlComponent, DsAvatarComponent, DsButtonComponent, DsCardComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { CallDevice, MeetingCallService } from '../../services/meeting-call.service';
import { MeetingsApiService } from '../../services/meetings-api.service';
import { DEVICE_PROBLEMS, meetingMessage } from '../../utils/meeting-view';

/** Entrée d'une réunion : micro et caméra sont coupés tant que la personne ne les ouvre pas. */
@Component({
  selector: 'app-meeting-lobby',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CallControlComponent, DsAvatarComponent, DsButtonComponent, DsCardComponent, WriteActionDirective],
  template: `
    <ds-card>
      <h2 class="ml-title">Entrée</h2>
      <div class="ml-grid">
        <div class="ml-preview" data-theme="dark">
          @if (call.previewStream(); as stream) {
            <video class="ml-video" [srcObject]="stream" [muted]="true" autoplay playsinline aria-label="Aperçu de votre caméra"></video>
          } @else {
            <ds-avatar [name]="name()" size="xl" aria-hidden="true"></ds-avatar><p class="ml-off">Caméra coupée</p>
          }
          <div class="ml-controls" role="group" aria-label="Micro et caméra">
            <ds-call-control [icon]="wanted().mic ? 'mic' : 'mic-off'" label="Micro" [pressed]="wanted().mic" [tone]="wanted().mic ? 'default' : 'off'" [disabled]="asking()" (dsClick)="toggle('mic')"></ds-call-control>
            <ds-call-control [icon]="wanted().camera ? 'video' : 'video-off'" label="Caméra" [pressed]="wanted().camera" [tone]="wanted().camera ? 'default' : 'off'" [disabled]="asking()" (dsClick)="toggle('camera')"></ds-call-control>
          </div>
        </div>
        <div class="ml-side">
          @if (refusal(); as why) { <p class="ml-alert" role="alert">{{ why }}</p> }
          @if (call.deviceProblem(); as p) { <p class="ml-note" role="status">{{ problems[p] }}</p> }
          @if (!canEnter()) { <p class="ml-note">La salle ouvre 10 minutes avant le début.</p> }
          @else { <p class="pro-muted ml-text">{{ hint() }}</p> }
          <ds-button appWriteAction variant="copper" prefixIcon="video" [loading]="entering()" [disabled]="!canEnter() || entering()" (dsClick)="enter()">{{ without() ? 'Entrer sans micro ni caméra' : 'Entrer dans la réunion' }}</ds-button>
        </div>
      </div>
    </ds-card>
  `,
  styles: [`
    .ml-title { margin: 0 0 14px; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; }
    .ml-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 280px), 1fr)); gap: 18px; align-items: center; }
    .ml-preview { position: relative; display: grid; place-content: center; justify-items: center; gap: 10px; aspect-ratio: 16 / 9; min-height: 220px; width: 100%; padding-bottom: 72px; box-sizing: border-box; overflow: hidden; border-radius: var(--ds-radius-lg); background: var(--ds-bg); color: var(--ds-text); }
    .ml-video { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; transform: scaleX(-1); }
    .ml-off { margin: 0; color: var(--ds-text); }
    .ml-controls { position: absolute; bottom: 10px; display: flex; gap: var(--ds-space-2); justify-self: center; }
    .ml-side { display: grid; gap: var(--ds-space-3); justify-items: start; }
    .ml-text, .ml-note, .ml-alert { margin: 0; }
    .ml-note, .ml-alert { padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); }
    .ml-alert { background: var(--ds-error-hl); color: var(--ds-error); }
  `],
})
export class MeetingLobbyComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly router = inject(Router);
  private readonly destroyed = inject(DestroyRef);
  readonly call = inject(MeetingCallService);

  readonly meetingId = input.required<number>();
  readonly canEnter = input.required<boolean>();
  /** Donne les initiales. */
  readonly name = input('');
  /** La salle n'est plus ouverte pour cette personne : la réunion est à relire. */
  readonly refused = output<void>();

  readonly entering = signal(false);
  readonly asking = signal(false);
  readonly refusal = signal<string | null>(null);
  readonly wanted = this.call.wanted;
  readonly problems = DEVICE_PROBLEMS;
  readonly without = computed(() => !!this.call.deviceProblem() && !this.wanted().mic && !this.wanted().camera);
  readonly hint = computed(() => {
    const { mic, camera } = this.wanted();
    return mic || camera ? 'Vous pourrez changer ces réglages dans la salle.' : 'Vous entrerez micro et caméra coupés, et pourrez les ouvrir dans la salle.';
  });

  constructor() {
    this.call.wanted.set({ mic: false, camera: false });
    this.call.deviceProblem.set(null);
    this.destroyed.onDestroy(() => this.call.stopPreview());
  }

  async toggle(device: CallDevice): Promise<void> {
    this.asking.set(true);
    await this.call.preview(device, !this.wanted()[device]);
    this.asking.set(false);
  }

  enter(): void {
    if (this.entering()) return;
    const id = this.meetingId();
    this.entering.set(true);
    this.refusal.set(null);
    this.api.room(id).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (access) => {
        this.call.prepare(id, access);
        void this.router.navigate(['/pro/reunions', id, 'salle']);
      },
      error: (e: HttpErrorResponse) => {
        this.entering.set(false);
        const outage = 'La visio est indisponible pour le moment. Réessayez dans quelques minutes.';
        this.refusal.set(e.status === 503 ? outage : meetingMessage(e, outage));
        if ([403, 404, 409].includes(e.status)) this.refused.emit();
      },
    });
  }
}
