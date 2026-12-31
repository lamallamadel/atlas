import { Component, OnInit, OnChanges, SimpleChanges, input, output, inject } from '@angular/core';
import { isApprovalRequest } from '../services/status-approval-api.service';
import { dossierOriginLabel } from '../utils/lead-source';
import { dossierType } from '../utils/dossier-types';
import { stageLabel } from '../utils/dossier-stages';
import { CommonModule } from '@angular/common';
import { CdkScrollable } from '@angular/cdk/scrolling';
import { firstValueFrom } from 'rxjs';
import {
  DossierResponse,
  DossierStatus,
  DossierSummary,
  DossierApiService,
  DossierTransitionOption,
  DossierTransitions,
} from '../services/dossier-api.service';
import { summaryAmount, summaryAmountNote, summaryMissingSubject, summaryNextLine, summaryPlace, summarySubject } from '../utils/dossier-summary';
import { moveNeedsReason, transitionErrorMessage } from './dossier-status-card.component';
import {
  KanbanColumnComponent,
  DsSkeletonComponent,
  DsToastService,
  type DsBadgeStatus,
  type DsKanbanCard,
  type DsKanbanColumn,
  type DsKanbanDropEvent,
} from '../design-system';

/** Une étape du type choisi, telle que le serveur la donne (`GET /api/v1/dossiers/facets`). */
export interface KanbanStage {
  statusCode: string;
  label: string;
  /** OPEN, WON ou LOST ; absent : étape sortie du workflow, encore portée par des dossiers. */
  stage: string | null;
}

/** Dossier déposé dans une colonne de clôture : à terminer sur sa page. */
export interface KanbanCloseRequest {
  dossier: DossierResponse;
  stage: 'WON' | 'LOST';
  statusCode: string;
}

interface KanbanColumn {
  /** Code de l'étape du type, ou l'un des six états communs. */
  id: string;
  label: string;
  stage: string | null;
  dossiers: DossierResponse[];
}

/** Étape visée par chaque colonne commune : la même correspondance que le serveur. */
const COMMON_CODES: Record<DossierStatus, string> = {
  [DossierStatus.NEW]: 'CRM_NEW',
  [DossierStatus.QUALIFYING]: 'CRM_QUALIFYING',
  [DossierStatus.QUALIFIED]: 'CRM_QUALIFIED',
  [DossierStatus.APPOINTMENT]: 'CRM_VISIT_PLANNED',
  [DossierStatus.WON]: 'CRM_CLOSED_WON',
  [DossierStatus.LOST]: 'CRM_CLOSED_LOST',
};

/**
 * Tableau des dossiers (SF-03 EX-CRM-052). Sans type choisi : les six colonnes communes. Avec un
 * type : une colonne par étape de son workflow, dans l'ordre du serveur. Dans les deux cas, déposer
 * une carte suit les règles de la fiche : le serveur dit les passages permis, « Gagné » et une perte
 * avec raison se terminent sur le dossier, un passage soumis à accord attend un manager.
 */
@Component({
  selector: 'app-kanban-board',
  standalone: true,
  templateUrl: './kanban-board.component.html',
  styleUrls: ['./kanban-board.component.css'],
  imports: [CommonModule, CdkScrollable, KanbanColumnComponent, DsSkeletonComponent],
})
export class KanbanBoardComponent implements OnInit, OnChanges {
  private dossierApiService = inject(DossierApiService);
  private toastService = inject(DsToastService);

  readonly dossiers = input<DossierResponse[]>([]);
  readonly loading = input(false);
  /** Étapes du type choisi ; vide ou absent : les six colonnes communes. */
  readonly stages = input<KanbanStage[] | null>(null);
  /** Nombre réel de dossiers par colonne ; absent : ce qui est affiché. */
  readonly totals = input<Record<string, number> | null>(null);
  /**
   * Résumé par type des dossiers affichés (SF-03 EX-CRM-051) : recherche ou bien confié, chiffre clé,
   * prochaine action. Un dossier sans résumé garde sa carte commune (type, téléphone, annonce).
   */
  readonly summaries = input<ReadonlyMap<number, DossierSummary> | null>(null);
  readonly loadingMore = input<string | null>(null);
  readonly loadMore = output<string>();
  readonly quickFilter = input('');
  readonly dossierClick = output<DossierResponse>();
  readonly dossierUpdated = output<void>();
  /** Dossier déposé dans « Gagné » ou « Perdu » : à terminer sur sa page. */
  readonly closeRequested = output<KanbanCloseRequest>();

  columns: KanbanColumn[] = [];
  filteredColumns: KanbanColumn[] = [];
  dsKanbanColumns: DsKanbanColumn[] = [];

  /** Les colonnes sont les étapes d'un type, et non les six états communs. */
  get byType(): boolean { return !!this.stages()?.length; }

  ngOnInit(): void {
    this.initializeColumns();
    this.distributeDosiersToColumns();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['stages'] && !changes['stages'].firstChange) {
      this.initializeColumns();
      this.distributeDosiersToColumns();
      return;
    }
    if (changes['dossiers'] && !changes['dossiers'].firstChange) {
      this.distributeDosiersToColumns();
    }
    if (changes['quickFilter'] || (changes['totals'] && !changes['totals'].firstChange) || (changes['summaries'] && !changes['summaries'].firstChange)) {
      this.applyQuickFilter();
    }
  }

  private initializeColumns(): void {
    this.columns = this.byType
      ? this.stages()!.map(s => ({ id: s.statusCode, label: s.label, stage: s.stage, dossiers: [] }))
      : Object.values(DossierStatus).map(s => ({
          id: s,
          label: '',
          stage: s === DossierStatus.WON || s === DossierStatus.LOST ? s : 'OPEN',
          dossiers: [],
        }));
  }

  /**
   * Libellé d'une colonne : celui du serveur pour une étape du type, sinon le mot du filtre de la
   * liste et de la carte de statut (SF-03 EX-CRM-048), relu à chaque affichage.
   */
  private labelOf(column: KanbanColumn): string {
    return column.label || stageLabel(column.id);
  }

  /** Colonne d'un dossier : son étape exacte dans un tableau par type, son état commun sinon. */
  private columnOf(d: DossierResponse): string {
    return this.byType ? d.statusCode ?? '' : d.status;
  }

  private distributeDosiersToColumns(): void {
    this.columns.forEach((column) => {
      column.dossiers = this.dossiers().filter((d) => this.columnOf(d) === column.id);
    });
    this.applyQuickFilter();
  }

  private applyQuickFilter(): void {
    const quickFilter = this.quickFilter();
    if (!quickFilter || quickFilter.trim() === '') {
      this.filteredColumns = this.columns;
    } else {
      const filter = quickFilter.toLowerCase().trim();
      this.filteredColumns = this.columns.map((column) => ({
        ...column,
        dossiers: column.dossiers.filter(
          (dossier) =>
            dossier.leadName?.toLowerCase().includes(filter) ||
            dossier.leadPhone?.toLowerCase().includes(filter) ||
            dossier.annonceTitle?.toLowerCase().includes(filter) ||
            dossier.id.toString().includes(filter),
        ),
      }));
    }
    this.syncDsKanbanColumns();
  }

  private syncDsKanbanColumns(): void {
    this.dsKanbanColumns = this.filteredColumns.map((fc) => ({
      id: fc.id,
      label: this.labelOf(fc),
      total: this.totals()?.[fc.id],
      color: this.columnDsColor(fc),
      cards: fc.dossiers.map((d) => this.dossierToKanbanCard(d)),
    }));
  }

  private columnDsColor(column: KanbanColumn): NonNullable<DsKanbanColumn['color']> {
    if (this.byType) {
      // La couleur suit la nature de l'étape ; le libellé de la colonne dit laquelle.
      return column.stage === 'WON' ? 'success' : column.stage === 'LOST' ? 'error' : column.stage === 'OPEN' ? 'marine' : 'neutral';
    }
    switch (column.id) {
      case DossierStatus.NEW: return 'warning';
      case DossierStatus.QUALIFYING:
      case DossierStatus.APPOINTMENT: return 'marine';
      case DossierStatus.QUALIFIED:
      case DossierStatus.WON: return 'success';
      case DossierStatus.LOST: return 'error';
      default: return 'neutral';
    }
  }

  private dossierBadgeStatus(status: DossierStatus): DsBadgeStatus {
    switch (status) {
      case DossierStatus.NEW: return 'new';
      case DossierStatus.QUALIFYING: return 'qualification';
      case DossierStatus.QUALIFIED: return 'info';
      case DossierStatus.APPOINTMENT: return 'rdv';
      case DossierStatus.WON: return 'won';
      case DossierStatus.LOST: return 'lost';
      default: return 'neutral';
    }
  }

  private dossierToKanbanCard(d: DossierResponse): DsKanbanCard {
    // Le repère dit la famille, le mot dit le type : jamais la couleur seule (SF-03 EX-CRM-047).
    // Dans un tableau par type, le type est déjà dit par la puce choisie : il ne se répète pas.
    const type = dossierType(d.caseType);
    const typeLabel = this.byType ? '' : type.label;
    const tags: string[] = [];
    if (d.score !== null && d.score !== undefined) tags.push(`Score ${d.score}`);
    const src = dossierOriginLabel(d);
    if (src) tags.push(src);
    const card: DsKanbanCard = {
      id: d.id,
      title: d.leadName?.trim() || `Dossier #${d.id}`,
      markIcon: type.icon,
      markTone: type.tone,
      status: this.columnOf(d),
      badge: `#${d.id}`,
      badgeStatus: this.dossierBadgeStatus(d.status),
      tags: tags.length ? tags : undefined,
      meta: { dossierId: String(d.id) },
    };

    const summary = this.summaries()?.get(d.id);
    if (!summary) {
      // Résumé pas lu (ou refusé) : la carte commune, avec la date de dernière modification.
      const parts = [typeLabel, d.leadPhone, d.annonceTitle].filter(Boolean) as string[];
      const updated = d.updatedAt ? new Date(d.updatedAt) : null;
      return { ...card, subtitle: parts.length ? parts.join(' · ') : undefined, dueDate: updated ? updated.toLocaleDateString('fr-FR') : undefined };
    }

    // Les mêmes mots que la ligne de la liste (SF-03 EX-CRM-051) : recherche ou bien, chiffre clé, prochaine action.
    const subject = summarySubject(summary) || d.annonceTitle || summaryMissingSubject(type);
    const amount = summaryAmount(summary);
    const closed = d.status === DossierStatus.WON || d.status === DossierStatus.LOST;
    return {
      ...card,
      subtitle: [typeLabel, subject].filter(Boolean).join(' · '),
      detail: summaryPlace(summary) || undefined,
      figure: amount || undefined,
      figureLabel: amount ? type.keyFigure?.label ?? 'Montant' : undefined,
      figureNote: (amount && summaryAmountNote(type, !this.byType)) || undefined,
      dueDate: summaryNextLine(summary.next, closed),
      dueDateUrgent: !!summary.next?.late,
    };
  }

  get kanbanConnectedLists(): string[] { return this.dsKanbanColumns.map((c) => 'dsk-' + c.id); }

  async onKanbanCardDropped(ev: DsKanbanDropEvent): Promise<void> {
    if (ev.fromColumn === ev.toColumn) return;
    const from = this.columns.find((c) => c.id === ev.fromColumn);
    const to = this.columns.find((c) => c.id === ev.toColumn);
    const dossier = this.dossiers().find((d) => d.id === Number(ev.card.id));
    if (!dossier || !from || !to) { this.syncDsKanbanColumns(); return; }

    // Les passages permis sont ceux du serveur, comme sur la fiche : workflow du type et de l'agence.
    let state: DossierTransitions;
    try {
      state = await firstValueFrom(this.dossierApiService.transitions(dossier.id));
    } catch {
      // L'erreur est déjà dite par la notification commune : la carte revient.
      this.syncDsKanbanColumns();
      return;
    }

    const move = this.moveTo(to, state.transitions);
    if (!move) {
      this.syncDsKanbanColumns();
      this.toastService.warning(this.refusal(dossier, from, to, state.transitions));
      return;
    }

    // « Gagné » demande le bien et le prix, une perte sa raison : cela se fait sur le dossier.
    if (move.stage === 'WON' || moveNeedsReason(move)) {
      this.syncDsKanbanColumns();
      this.toastService.info(move.stage === 'WON' ? 'Indiquez le bien et le prix pour conclure' : 'Indiquez la raison de la perte');
      this.closeRequested.emit({ dossier, stage: move.stage === 'WON' ? 'WON' : 'LOST', statusCode: move.statusCode });
      return;
    }

    const previous = { status: dossier.status, statusCode: dossier.statusCode };
    if (this.byType) dossier.statusCode = move.statusCode; else dossier.status = to.id as DossierStatus;
    this.distributeDosiersToColumns();
    const back = () => {
      dossier.status = previous.status;
      dossier.statusCode = previous.statusCode;
      this.distributeDosiersToColumns();
    };

    try {
      const result = await firstValueFrom(this.dossierApiService.changeStatus(dossier.id, { statusCode: move.statusCode }));
      if (isApprovalRequest(result)) {
        // Le dossier reste où il est tant qu'un manager n'a pas validé.
        back();
        this.toastService.success(`Demande envoyée : un manager doit valider le passage vers « ${this.labelOf(to)} »`);
        return;
      }
      this.toastService.success(`Dossier #${dossier.id} déplacé vers « ${this.labelOf(to)} »`);
      this.dossierUpdated.emit();
    } catch (error) {
      // Refus du serveur (rendez-vous à planifier, rôle insuffisant…) : sa consigne, et la carte revient.
      back();
      this.toastService.error(transitionErrorMessage(error));
    }
  }

  /** Le passage que la colonne représente, parmi ceux que le serveur permet pour ce dossier. */
  private moveTo(to: KanbanColumn, moves: DossierTransitionOption[]): DossierTransitionOption | undefined {
    if (this.byType) return moves.find((t) => t.statusCode === to.id);
    if (to.id === DossierStatus.WON || to.id === DossierStatus.LOST) return moves.find((t) => t.stage === to.id);
    return moves.find((t) => t.statusCode === COMMON_CODES[to.id as DossierStatus]);
  }

  private refusal(d: DossierResponse, from: KanbanColumn, to: KanbanColumn, moves: DossierTransitionOption[]): string {
    const possible = moves.length ? `Étapes possibles : ${moves.map((t) => t.label).join(', ')}.` : 'Ce dossier est clos.';
    // Colonnes communes : les étapes propres à un mandat ne s'y montrent pas toutes.
    const hint = !this.byType && moves.some((t) => t.stage === 'OPEN' && !Object.values(COMMON_CODES).includes(t.statusCode))
      ? ` Choisissez le type « ${dossierType(d.caseType).label} » pour voir ses étapes.`
      : '';
    return `Passage non permis : de « ${this.labelOf(from)} » vers « ${this.labelOf(to)} ». ${possible}${hint}`;
  }

  onKanbanCardClick(card: DsKanbanCard): void {
    const dossier = this.dossiers().find((d) => d.id === Number(card.id));
    if (dossier) this.dossierClick.emit(dossier);
  }

  trackByColumnId(index: number, column: DsKanbanColumn): string { return column.id; }
}
