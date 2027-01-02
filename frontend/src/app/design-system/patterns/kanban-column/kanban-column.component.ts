import { AfterViewInit, ChangeDetectorRef, Component, ElementRef, EventEmitter, Input, Output, ViewChild, inject } from '@angular/core';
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
  /**
   * La carte a été déplacée par son menu « Déplacer », et non glissée : elle n'a pas bougé à
   * l'écran. Le parent la place, puis lui rend le focus avec `dsKanbanCardElementId`.
   */
  fromMenu?: boolean;
}

/** Une colonne où le menu « Déplacer » d'une carte peut l'envoyer. */
export interface DsKanbanMoveTarget {
  id: DsKanbanStatus;
  label: string;
}

/** Identifiant de l'élément d'une carte, pour lui rendre le focus après un déplacement au menu. */
export const dsKanbanCardElementId = (cardId: string | number): string => 'dsk-card-' + cardId;

/**
 * ds-kanban-column — Colonne Kanban Atlasia DS.
 *
 * Chaque colonne est une `CdkDropList` connectée aux autres via `[cdkDropListConnectedTo]`.
 * Le composant parent (ds-kanban-board ou page) gère les connexions entre colonnes.
 *
 * Sans la souris : avec `[moveTargets]`, chaque carte porte un bouton « Déplacer » qui liste les
 * autres colonnes (flèches, Origine, Fin, Échap). Choisir une colonne émet `cardDropped`, comme
 * un dépôt : le parent n'a qu'un seul chemin pour décider si le déplacement est permis.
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
            [attr.id]="cardElementId(card.id)"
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
                  @if (targets.length) {
                    <!-- Le clic et Entrée restent au bouton : ils n'ouvrent pas la carte. -->
                    <button
                      type="button"
                      class="dsk-card__move"
                      aria-haspopup="menu"
                      [attr.aria-expanded]="menuCard === card.id"
                      [attr.aria-label]="'Déplacer ' + card.title"
                      title="Déplacer"
                      (click)="toggleMenu(card, $event)"
                      (keydown.enter)="$event.stopPropagation()">
                      <ds-icon name="arrow-right" [size]="16" aria-hidden="true"></ds-icon>
                    </button>
                  }
                </div>
              </div>

              @if (menuCard === card.id) {
                <div
                  class="dsk-card__menu"
                  role="menu"
                  tabindex="-1"
                  [attr.aria-label]="'Déplacer ' + card.title + ' vers'"
                  (click)="$event.stopPropagation()"
                  (keydown)="onMenuKeydown($event, card)"
                  (focusout)="onMenuFocusOut($event)">
                  <span class="dsk-card__menu-title" aria-hidden="true">Déplacer vers</span>
                  @for (target of targets; track target.id) {
                    <button type="button" role="menuitem" class="dsk-card__menu-item" tabindex="-1" (click)="moveCard(card, target)">
                      {{ target.label }}
                    </button>
                  }
                </div>
              }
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
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly changes = inject(ChangeDetectorRef);
  @ViewChild(CdkDropList) private dropList?: CdkDropList<DsKanbanCard[]>;

  @Input() column!: DsKanbanColumn;
  @Input() connectedTo: string[] = [];
  @Input() loading = false;
  @Input() loadingMore = false;
  /**
   * Colonnes du tableau, dans leur ordre : le menu « Déplacer » d'une carte propose les autres.
   * Vide : aucune carte ne porte le bouton (colonne seule, tableau en lecture).
   */
  @Input() moveTargets: DsKanbanMoveTarget[] = [];
  /** Carte dont le menu « Déplacer » est ouvert. */
  menuCard: string | number | null = null;
  readonly cardElementId = dsKanbanCardElementId;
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

  /** Colonnes où une carte de celle-ci peut être envoyée. */
  get targets(): DsKanbanMoveTarget[] { return this.moveTargets.filter(t => t.id !== this.column.id); }

  toggleMenu(card: DsKanbanCard, event: Event): void {
    event.stopPropagation();
    if (this.menuCard === card.id) { this.closeMenu(card); return; }
    this.menuCard = card.id;
    // Le menu vient d'être créé : le focus passe à sa première colonne.
    this.changes.detectChanges();
    this.menuItems()[0]?.focus();
  }

  /** Flèches, Origine et Fin parcourent les colonnes ; Échap referme et rend le focus au bouton. */
  onMenuKeydown(event: KeyboardEvent, card: DsKanbanCard): void {
    // Entrée et Espace activent la colonne choisie, sans ouvrir la carte.
    event.stopPropagation();
    const items = this.menuItems();
    const at = items.indexOf(document.activeElement as HTMLElement);
    const go = (index: number) => { event.preventDefault(); items[(index + items.length) % items.length]?.focus(); };
    switch (event.key) {
      case 'ArrowDown': go(at + 1); break;
      case 'ArrowUp': go(at - 1); break;
      case 'Home': go(0); break;
      case 'End': go(items.length - 1); break;
      case 'Escape': event.preventDefault(); this.closeMenu(card); break;
    }
  }

  /** Le focus quitte le menu (Tab, clic ailleurs) : il se referme. */
  onMenuFocusOut(event: FocusEvent): void {
    const menu = event.currentTarget as HTMLElement;
    const next = event.relatedTarget as Node | null;
    if (next && (menu.contains(next) || (next as HTMLElement).classList?.contains('dsk-card__move'))) return;
    this.menuCard = null;
  }

  moveCard(card: DsKanbanCard, target: DsKanbanMoveTarget): void {
    this.menuCard = null;
    this.cardDropped.emit({ card, fromColumn: this.column.id, toColumn: target.id, newIndex: 0, fromMenu: true });
  }

  private closeMenu(card: DsKanbanCard): void {
    this.menuCard = null;
    this.changes.detectChanges();
    this.host.nativeElement.querySelector<HTMLElement>(`[id="${this.cardElementId(card.id)}"] .dsk-card__move`)?.focus();
  }

  private menuItems(): HTMLElement[] {
    return Array.from(this.host.nativeElement.querySelectorAll<HTMLElement>('.dsk-card__menu [role="menuitem"]'));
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
