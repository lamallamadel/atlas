import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition, Overlay } from '@angular/cdk/overlay';
import { ActivityApiService, ActivityResponse, ActivityType, ActivityVisibility, ActivityUpdateRequest } from '../services/activity-api.service';
import { ConfirmDeleteDialogComponent } from './confirm-delete-dialog.component';
import { NoteFormDialogComponent, NoteFormDialogResult } from './note-form-dialog.component';
import {
  DsButtonComponent,
  DsCheckboxComponent,
  DsFilterChipComponent,
  DsIconComponent,
  DsToastService,
  DsSkeletonComponent,
  DsDialogService
} from '../design-system';
import { AuthService } from '../services/auth.service';
import { isManagerOrAdmin } from '../services/agency-role';

import { WriteActionDirective } from '../directives/write-action.directive';
import { ActivityCategory, ActivityView, activityView, groupByDay, isClientRequest, time } from '../utils/activity-view';
import { serverMessage } from './annonce-publication-panel.component';

/** Message reçu du client, ajouté à la chronologie (le serveur n'en fait pas une activité). */
export interface ReceivedMessage { id: number; content: string; at: string; channelLabel: string }

type Entry = ActivityResponse & { view: ActivityView; key: string; received?: boolean };

/**
 * Chronologie du dossier : le fil vertical, regroupé par jour, filtrable par famille, avec une note
 * à écrire sur place.
 */
@Component({
    selector: 'app-activity-timeline',
    standalone: true,
    changeDetection: ChangeDetectionStrategy.OnPush,
    templateUrl: './activity-timeline.component.html',
    styleUrls: ['./activity-timeline.component.css'],
    imports: [WriteActionDirective, 
      FormsModule,
      DsButtonComponent,
      DsCheckboxComponent,
      DsFilterChipComponent,
      DsIconComponent,
      DsSkeletonComponent,
      CdkConnectedOverlay,
      CdkOverlayOrigin,
    ]
})
export class ActivityTimelineComponent {
  private readonly overlay = inject(Overlay);
  private activityApiService = inject(ActivityApiService);
  private toastService = inject(DsToastService);
  private dsDialogService = inject(DsDialogService);
  private auth = inject(AuthService, { optional: true });

  author(e: ActivityResponse): string {
    return isClientRequest(e) ? 'Formulaire du site' : e.createdByName || e.createdBy;
  }

  /** Modifier / supprimer une note : son auteur, un manager ou l'administrateur (règle de l'API). */
  canEdit(activity: ActivityResponse): boolean {
    if (isClientRequest(activity)) return false;
    if (!this.auth) return true;
    return activity.createdBy === this.auth.getUserId() || isManagerOrAdmin(this.auth);
  }

  /** Menu actions note (remplace `mat-menu`, une ligne ouverte à la fois). */
  readonly noteActionsMenuOpenForId = signal<number | null>(null);
  readonly noteMenuScrollStrategy = this.overlay.scrollStrategies.reposition();
  readonly noteMenuPositions: ConnectedPosition[] = [
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 6 },
    { originX: 'end', originY: 'top', overlayX: 'end', overlayY: 'bottom', offsetY: -6 },
  ];

  readonly dossierId = input.required<number>();

  readonly received = input<ReceivedMessage[]>([]);
  readonly clientName = input<string>('Le client');

  readonly activities = signal<ActivityResponse[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly category = signal<ActivityCategory | null>(null);
  readonly expanded = signal<ReadonlySet<string>>(new Set());

  readonly noteText = signal('');
  readonly noteForClient = signal(false);
  readonly savingNote = signal(false);

  readonly ActivityType = ActivityType;
  readonly ActivityVisibility = ActivityVisibility;
  readonly time = time;
  readonly categories: { value: ActivityCategory | null; label: string }[] = [
    { value: null, label: 'Tout' }, { value: 'msg', label: 'Messages' }, { value: 'call', label: 'Appels' },
    { value: 'visit', label: 'Rendez-vous' }, { value: 'step', label: 'Étapes' }, { value: 'note', label: 'Notes' },
  ];

  readonly entries = computed<Entry[]>(() => [
    ...this.activities().map(a => ({ ...a, view: activityView(a), key: `a${a.id}` })),
    ...this.received().map(m => ({
      id: m.id, key: `m${m.id}`, received: true, type: 'MESSAGE_RECEIVED' as ActivityType, content: m.content, dossierId: this.dossierId(),
      visibility: ActivityVisibility.CLIENT_VISIBLE, createdAt: m.at, createdBy: '', createdByName: this.clientName(),
      view: { ...activityView({ type: 'MESSAGE_RECEIVED', content: m.content, createdAt: m.at }), title: `Message ${m.channelLabel} reçu` },
    })),
  ].sort((a, b) => b.createdAt.localeCompare(a.createdAt)));
  readonly days = computed(() => {
    const c = this.category();
    return groupByDay(this.entries().filter(e => !c || e.view.category === c));
  });

  constructor() {
    effect(() => this.loadActivities(this.dossierId()));
  }

  loadActivities(dossierId = this.dossierId()): void {
    this.loading.set(true);
    this.activityApiService.list({ dossierId, size: 100, sort: 'createdAt,desc' }).subscribe({
      next: response => {
        this.activities.set(response.content);
        this.failed.set(false);
        this.loading.set(false);
      },
      error: () => {
        this.failed.set(true);
        this.loading.set(false);
      },
    });
  }

  /** Note écrite sur place ; l'agent dit si le client peut la lire. */
  addNote(): void {
    const content = this.noteText().trim();
    if (!content || this.savingNote()) return;
    this.savingNote.set(true);
    this.activityApiService.create({
      type: ActivityType.NOTE, content, dossierId: this.dossierId(),
      visibility: this.noteForClient() ? ActivityVisibility.CLIENT_VISIBLE : ActivityVisibility.INTERNAL,
    }).subscribe({
      next: activity => {
        this.savingNote.set(false);
        this.noteText.set('');
        this.noteForClient.set(false);
        this.activities.update(list => [activity, ...list]);
        if (this.category() !== 'note') this.category.set(null);
        this.toastService.success('Note ajoutée');
      },
      error: err => {
        this.savingNote.set(false);
        this.toastService.error(serverMessage(err, 'La note n’a pas été ajoutée. Réessayez.'));
      },
    });
  }

  openNoteDialog(activity: ActivityResponse): void {
    const dialogRef = this.dsDialogService.open<NoteFormDialogResult>(NoteFormDialogComponent, {
      width: '600px',
      maxWidth: '90vw',
      data: {
        dossierId: this.dossierId(),
        content: activity.content || '',
        visibility: activity.visibility,
        isEdit: true
      }
    });

    dialogRef.closed.subscribe((result: NoteFormDialogResult | undefined) => {
      if (result) this.updateNote(activity.id, result.content, result.visibility);
    });
  }

  updateNote(activityId: number, content: string, visibility: ActivityVisibility): void {
    const request: ActivityUpdateRequest = {
      content: content,
      visibility: visibility
    };

    this.activityApiService.update(activityId, request).subscribe({
      next: (updatedActivity) => {
        this.toastService.success('Note modifiée');
        this.activities.update(list => list.map(a => (a.id === activityId ? updatedActivity : a)));
      },
      error: err => this.toastService.error(serverMessage(err, 'La note n’a pas été modifiée.')),
    });
  }

  toggleNoteActionsMenu(activityId: number, event: MouseEvent): void {
    event.stopPropagation();
    this.noteActionsMenuOpenForId.update(open => (open === activityId ? null : activityId));
  }

  closeNoteActionsMenu(): void {
    this.noteActionsMenuOpenForId.set(null);
  }

  editActivity(activity: ActivityResponse): void {
    this.closeNoteActionsMenu();
    this.openNoteDialog(activity);
  }

  toggleExpanded(key: string): void {
    this.expanded.update(open => {
      const next = new Set(open);
      if (!next.delete(key)) next.add(key);
      return next;
    });
  }

  shownText(e: Entry): string {
    return this.isLong(e.view.text) && !this.expanded().has(e.key) ? `${e.view.text.slice(0, 300)}…` : e.view.text;
  }

  isLong(text: string): boolean { return text.length > 300; }

  deleteActivity(activity: ActivityResponse): void {
    this.closeNoteActionsMenu();
    const dialogRef = this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '400px',
      data: {
        title: 'Supprimer la note',
        message: 'Supprimer cette note ? Elle disparaît de l’historique ; le reste de l’historique et le dossier ne changent pas.'
      }
    });

    dialogRef.closed.subscribe((confirmed: boolean | undefined) => {
      if (confirmed) {
        this.activityApiService.delete(activity.id).subscribe({
          next: () => {
            this.toastService.success('Note supprimée');
            this.activities.update(list => list.filter(a => a.id !== activity.id));
          },
          error: err => this.toastService.error(serverMessage(err, 'La note n’a pas été supprimée.')),
        });
      }
    });
  }
}
