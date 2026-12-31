import { AfterViewInit, Component, EventEmitter, Input, Output, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  CdkDragDrop,
  CdkDropList,
  CdkDrag,
  CdkDragHandle,
  CdkDragPlaceholder,
  moveItemInArray,
  transferArrayItem,
} from '@angular/cdk/drag-drop';
import { ScrollDispatcher } from '@angular/cdk/scrolling';
import { DsBadgeComponent, DsBadgeStatus } from '../../primitives/ds-badge/ds-badge.component';
import { DsAvatarComponent } from '../../primitives/ds-avatar/ds-avatar.component';
import { DsSkeletonComponent } from '../../primitives/ds-skeleton/ds-skeleton.component';
import { DsIconComponent, DsIconName } from '../../icons/ds-icon.component';
import { DsTypeMarkComponent, DsTypeMarkTone } from '../../primitives/ds-type-mark/ds-type-mark.component';

export type DsKanbanStatus = string;

export interface DsKanbanCard {
  id: string | number;
  title: string;
  /** Sous le titre, sur deux lignes au plus. */
  subtitle?: string;
  /** Sous le sous-titre, sur une ligne : une précision (un lieu, une référence). */
  detail?: string;
  /** Chiffre mis en avant : « 2 400 000 MAD ». */
  figure?: string;
  /** Ce que mesure le chiffre, dit à un lecteur d'écran avant lui : « Budget maximum ». */
  figureLabel?: string;
  /** Écrit à côté du chiffre : « Budget, par mois ». */
  figureNote?: string;
  /** Repère de type devant le titre (ds-type-mark) ; le type s'écrit aussi dans le sous-titre. */
  markIcon?: DsIconName;
  markTone?: DsTypeMarkTone;
  status: DsKanbanStatus;
  badge?: string;
  badgeStatus?: DsBadgeStatus;
  assigneeInitials?: string;
  assigneeName?: string;
  /** Échéance, en pied de carte : une date (« 6 mai ») ou une ligne entière (« Rappeler · Demain à 09:00 »). */
  dueDate?: string;
  /** Échéance dépassée ou du jour : la ligne s'écrit en rouge et en gras, et ses mots le disent aussi. */
  dueDateUrgent?: boolean;
  tags?: string[];
  meta?: Record<string, string>;
}

export interface DsKanbanColumn {
  id: DsKanbanStatus;
  label: string;
  color?: 'marine' | 'copper' | 'success' | 'warning' | 'error' | 'neutral';
  limit?: number;
  cards: DsKanbanCard[];
  /** Nombre réel d'éléments quand la colonne n'en charge qu'une partie. */
  total?: number;
  allowedSources?: DsKanbanStatus[];
}

export interface DsKanbanDropEvent {
  card: DsKanbanCard;
  fromColumn: DsKanbanStatus;
  toColumn: DsKanbanStatus;
  newIndex: number;
}

/**
 * ds-kanban-column — Colonne Kanban Atlasia DS.
 *
 * Chaque colonne est une `CdkDropList` connectée aux autres via `[cdkDropListConnectedTo]`.
 * Le composant parent (ds-kanban-board ou page) gère les connexions entre colonnes.
 *
 * Usage :
 * ```html
 * <ds-kanban-column
 *   [column]="col"
 *   [connectedTo]="allColumnIds"
 *   [loading]="loading"
 *   (cardClick)="onCardClick($event)"
 *   (cardDropped)="onCardDropped($event)">
 * </ds-kanban-column>
 * ```
 */
@Component({
  selector: 'ds-kanban-column',
  standalone: true,
  imports: [
    CommonModule,
    CdkDropList, CdkDrag, CdkDragHandle, CdkDragPlaceholder,
    DsBadgeComponent, DsAvatarComponent, DsSkeletonComponent, DsIconComponent, DsTypeMarkComponent,
  ],
  template: `
    <div class="dsk-col" [class]="'dsk-col--' + (column.color || 'neutral')">
      <!-- ── En-tête de colonne ── -->
      <div class="dsk-col__header">
        <div class="dsk-col__header-left">
          <span class="dsk-col__dot" aria-hidden="true"></span>
          <h2 class="dsk-col__title">{{ column.label }}</h2>
          <span class="dsk-col__count" aria-label="{{ column.total ?? column.cards.length }} cartes">
            {{ column.total ?? column.cards.length }}
          </span>
        </div>
        @if (column.limit) {
          <span class="dsk-col__limit" [class.dsk-col__limit--exceeded]="column.cards.length > column.limit"
            aria-label="Limite : {{ column.limit }}">
            / {{ column.limit }}
          </span>
        }
      </div>

      <!-- ── Zone drop ── -->
      <div
        class="dsk-col__drop-zone"
        cdkDropList
        [id]="'dsk-' + column.id"
        [cdkDropListData]="column.cards"
        [cdkDropListConnectedTo]="connectedTo"
        [cdkDropListAutoScrollStep]="autoScrollStep"
        (cdkDropListDropped)="onDrop($event)"
        [attr.aria-label]="'Colonne ' + column.label">

        <!-- Squelettes chargement -->
        @if (loading) {
          @for (s of skeletonItems; track s) {
            <ds-skeleton variant="card" height="88px" style="margin-bottom:8px"></ds-skeleton>
          }
        }

        <!-- État vide -->
        @if (!loading && column.cards.length === 0) {
          <div class="dsk-col__empty" aria-live="polite">
            <ds-icon name="folder" [size]="20" style="color:var(--ds-text-faint)"></ds-icon>
            <span>Aucune carte</span>
          </div>
        }

        <!-- Cartes -->
        @for (card of column.cards; track card.id) {
          <div
            class="dsk-card"
            cdkDrag
            [cdkDragData]="card"
            [attr.tabindex]="0"
            [attr.role]="'article'"
            [attr.aria-label]="card.title"
            (click)="cardClick.emit(card)"
            (keydown.enter)="cardClick.emit(card)">

            <!-- Drag handle -->
            <!-- Poignée à la souris seulement : sans nom pour un lecteur d'écran, qui ouvre la carte. -->
            <div class="dsk-card__handle" cdkDragHandle aria-hidden="true" title="Glisser pour déplacer">
              <ds-icon name="filter" [size]="20"></ds-icon>
            </div>

            <!-- Contenu -->
            <div class="dsk-card__body">
              <div class="dsk-card__top">
                @if (card.markIcon) { <ds-type-mark [icon]="card.markIcon" [tone]="card.markTone ?? 'neutral'" size="xs" /> }
                <div class="dsk-card__title">{{ card.title }}</div>
              </div>
              @if (card.subtitle) {
                <div class="dsk-card__subtitle">{{ card.subtitle }}</div>
              }
              @if (card.detail) {
                <div class="dsk-card__detail">{{ card.detail }}</div>
              }
              @if (card.figure) {
                <div class="dsk-card__figure">
                  @if (card.figureLabel) { <span class="sr-only">{{ card.figureLabel }} :&ngsp;</span> }
                  <strong>{{ card.figure }}</strong>
                  @if (card.figureNote) { &ngsp;<span class="dsk-card__figure-note">{{ card.figureNote }}</span> }
                </div>
              }

              <!-- Tags -->
              @if (card.tags && card.tags.length > 0) {
                <div class="dsk-card__tags">
                  @for (tag of card.tags; track tag) {
                    <span class="dsk-card__tag">{{ tag }}</span>
                  }
                </div>
              }

              <!-- Footer -->
              <div class="dsk-card__footer">
                @if (card.dueDate) {
                  <span class="dsk-card__due" [class.dsk-card__due--urgent]="card.dueDateUrgent">
                    <ds-icon name="calendar" [size]="16" aria-hidden="true"></ds-icon>
                    <span>{{ card.dueDate }}</span>
                  </span>
                }
                <div class="dsk-card__footer-right">
                  @if (card.badgeStatus) {
                    <ds-badge [status]="card.badgeStatus" size="sm">{{ card.badge }}</ds-badge>
                  }
                  @if (card.assigneeInitials) {
                    <ds-avatar
                      [name]="card.assigneeInitials"
                      size="sm">
                    </ds-avatar>
                  }
                </div>
              </div>
            </div>

            <!-- Placeholder drag -->
            <div *cdkDragPlaceholder class="dsk-card--placeholder"></div>
          </div>
        }
        @if (more > 0) {
          <button type="button" class="dsk-col__more" [disabled]="loadingMore" (click)="loadMore.emit()">{{ loadingMore ? 'Chargement…' : 'Voir plus (' + more + ')' }}</button>
        }
      </div>
    </div>
  `,
  styleUrls: ['./kanban-column.component.scss'],
})
export class KanbanColumnComponent implements AfterViewInit {
  private readonly scrollDispatcher = inject(ScrollDispatcher);
  @ViewChild(CdkDropList) private dropList?: CdkDropList<DsKanbanCard[]>;

  @Input() column!: DsKanbanColumn;
  @Input() connectedTo: string[] = [];
  @Input() loading = false;
  @Input() loadingMore = false;
  readonly skeletonItems = [1, 2, 3];
  /** Pas du défilement automatique, en pixels par image : 8 fait passer une colonne en moins d'une seconde (2 par défaut dans le CDK). */
  readonly autoScrollStep = 8;

  @Output() loadMore = new EventEmitter<void>();
  @Output() cardClick = new EventEmitter<DsKanbanCard>();
  @Output() cardDropped = new EventEmitter<DsKanbanDropEvent>();

  /**
   * Le CDK ne cherche les conteneurs défilants (`cdkScrollable`) que pour la colonne d'où part la carte :
   * dès que la carte survole une autre colonne, le tableau ne défile plus vers les colonnes hors de vue.
   * Chaque colonne les déclare donc elle-même.
   */
  ngAfterViewInit(): void {
    const list = this.dropList;
    if (!list) return;
    const parents = this.scrollDispatcher.getAncestorScrollContainers(list.element)
      .map(scrollable => scrollable.getElementRef().nativeElement as HTMLElement);
    if (parents.length) list._dropListRef.withScrollableParents(parents);
  }

  /** Éléments de la colonne pas encore chargés. */
  get more(): number { return Math.max(0, (this.column.total ?? 0) - this.column.cards.length); }

  onDrop(event: CdkDragDrop<DsKanbanCard[]>): void {
    if (event.previousContainer === event.container) {
      moveItemInArray(event.container.data, event.previousIndex, event.currentIndex);
    } else {
      const card = event.previousContainer.data[event.previousIndex];
      const fromColumnId = event.previousContainer.id.replace('dsk-', '');
      const toColumnId   = event.container.id.replace('dsk-', '');

      transferArrayItem(
        event.previousContainer.data,
        event.container.data,
        event.previousIndex,
        event.currentIndex,
      );

      this.cardDropped.emit({
        card,
        fromColumn: fromColumnId,
        toColumn:   toColumnId,
        newIndex:   event.currentIndex,
      });
    }
  }
}
