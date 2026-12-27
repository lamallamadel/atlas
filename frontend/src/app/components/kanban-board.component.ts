import { Component, OnInit, OnChanges, SimpleChanges, input, output, inject } from '@angular/core';
import { isApprovalRequest } from '../services/status-approval-api.service';
import { dossierOriginLabel } from '../utils/lead-source';
import { CommonModule } from '@angular/common';
import { firstValueFrom } from 'rxjs';
import { DossierResponse, DossierStatus, DossierApiService } from '../services/dossier-api.service';
import {
  KanbanColumnComponent,
  DsSkeletonComponent,
  DsToastService,
  type DsBadgeStatus,
  type DsKanbanCard,
  type DsKanbanColumn,
  type DsKanbanDropEvent,
} from '../design-system';

interface KanbanColumn {
  id: DossierStatus;
  title: string;
  dossiers: DossierResponse[];
  allowedTransitions: DossierStatus[];
}

@Component({
  selector: 'app-kanban-board',
  standalone: true,
  templateUrl: './kanban-board.component.html',
  styleUrls: ['./kanban-board.component.css'],
  imports: [CommonModule, KanbanColumnComponent, DsSkeletonComponent],
})
export class KanbanBoardComponent implements OnInit, OnChanges {
  private dossierApiService = inject(DossierApiService);
  private toastService = inject(DsToastService);

  readonly dossiers = input<DossierResponse[]>([]);
  readonly loading = input(false);
  /** Nombre réel de dossiers par colonne ; absent : ce qui est affiché. */
  readonly totals = input<Partial<Record<DossierStatus, number>> | null>(null);
  readonly loadingMore = input<DossierStatus | null>(null);
  readonly loadMore = output<DossierStatus>();
  readonly quickFilter = input('');
  readonly dossierClick = output<DossierResponse>();
  readonly dossierUpdated = output<void>();
  /** Dossier déposé dans « Gagné » ou « Perdu » : à terminer sur sa page. */
  readonly closeRequested = output<{ dossier: DossierResponse; status: DossierStatus }>();

  columns: KanbanColumn[] = [];
  filteredColumns: KanbanColumn[] = [];
  dsKanbanColumns: DsKanbanColumn[] = [];

  private readonly workflowTransitions: Record<DossierStatus, DossierStatus[]> = {
    [DossierStatus.NEW]: [DossierStatus.QUALIFYING, DossierStatus.QUALIFIED, DossierStatus.APPOINTMENT, DossierStatus.LOST],
    [DossierStatus.QUALIFYING]: [DossierStatus.QUALIFIED, DossierStatus.LOST],
    [DossierStatus.QUALIFIED]: [DossierStatus.APPOINTMENT, DossierStatus.LOST],
    [DossierStatus.APPOINTMENT]: [DossierStatus.WON, DossierStatus.LOST],
    [DossierStatus.WON]: [],
    [DossierStatus.LOST]: [],
  };

  ngOnInit(): void {
    this.initializeColumns();
    this.distributeDosiersToColumns();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['dossiers'] && !changes['dossiers'].firstChange) {
      this.distributeDosiersToColumns();
    }
    if (changes['quickFilter'] || (changes['totals'] && !changes['totals'].firstChange)) {
      this.applyQuickFilter();
    }
  }

  private initializeColumns(): void {
    this.columns = [
      { id: DossierStatus.NEW, title: 'Nouveau', dossiers: [], allowedTransitions: this.workflowTransitions[DossierStatus.NEW] },
      { id: DossierStatus.QUALIFYING, title: 'Qualification', dossiers: [], allowedTransitions: this.workflowTransitions[DossierStatus.QUALIFYING] },
      { id: DossierStatus.QUALIFIED, title: 'Qualifié', dossiers: [], allowedTransitions: this.workflowTransitions[DossierStatus.QUALIFIED] },
      { id: DossierStatus.APPOINTMENT, title: 'Rendez-vous', dossiers: [], allowedTransitions: this.workflowTransitions[DossierStatus.APPOINTMENT] },
      { id: DossierStatus.WON, title: 'Gagné', dossiers: [], allowedTransitions: this.workflowTransitions[DossierStatus.WON] },
      { id: DossierStatus.LOST, title: 'Perdu', dossiers: [], allowedTransitions: this.workflowTransitions[DossierStatus.LOST] },
    ];
  }

  private distributeDosiersToColumns(): void {
    this.columns.forEach((column) => {
      column.dossiers = this.dossiers().filter((d) => d.status === column.id);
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
      label: fc.title,
      total: this.totals()?.[fc.id],
      color: this.columnDsColor(fc.id),
      cards: fc.dossiers.map((d) => this.dossierToKanbanCard(d)),
    }));
  }

  private columnDsColor(id: DossierStatus): NonNullable<DsKanbanColumn['color']> {
    switch (id) {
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
    const subtitleParts = [d.leadPhone, d.annonceTitle].filter(Boolean) as string[];
    const tags: string[] = [];
    if (d.score !== null && d.score !== undefined) tags.push(`Score ${d.score}`);
    const src = dossierOriginLabel(d);
    if (src) tags.push(src);
    const updated = d.updatedAt ? new Date(d.updatedAt) : null;
    return {
      id: d.id,
      title: d.leadName?.trim() || `Dossier #${d.id}`,
      subtitle: subtitleParts.length ? subtitleParts.join(' · ') : undefined,
      status: d.status,
      badge: `#${d.id}`,
      badgeStatus: this.dossierBadgeStatus(d.status),
      dueDate: updated ? updated.toLocaleDateString('fr-FR') : undefined,
      tags: tags.length ? tags : undefined,
      meta: { dossierId: String(d.id) },
    };
  }

  get kanbanConnectedLists(): string[] { return this.dsKanbanColumns.map((c) => 'dsk-' + c.id); }

  async onKanbanCardDropped(ev: DsKanbanDropEvent): Promise<void> {
    if (ev.fromColumn === ev.toColumn) return;
    const from = ev.fromColumn as DossierStatus;
    const to = ev.toColumn as DossierStatus;
    const dossier = this.dossiers().find((d) => d.id === Number(ev.card.id));
    if (!dossier) { this.syncDsKanbanColumns(); return; }

    if (!this.isTransitionAllowed(from, to)) {
      this.toastService.warning(`Transition non autorisée : de « ${this.columnTitle(from)} » vers « ${this.columnTitle(to)} »`);
      this.syncDsKanbanColumns();
      return;
    }

    // « Gagné » demande le bien et le prix, « Perdu » sa raison : cela se fait sur le dossier.
    if (to === DossierStatus.WON || to === DossierStatus.LOST) {
      this.syncDsKanbanColumns();
      this.toastService.info(to === DossierStatus.WON ? 'Indiquez le bien et le prix pour conclure' : 'Indiquez la raison de la perte');
      this.closeRequested.emit({ dossier, status: to });
      return;
    }

    const previousStatus = dossier.status;
    dossier.status = to;
    this.distributeDosiersToColumns();

    try {
      const result = await firstValueFrom(this.dossierApiService.patchStatus(dossier.id, to));
      if (isApprovalRequest(result)) {
        // Le dossier reste où il est tant qu'un manager n'a pas validé.
        dossier.status = previousStatus;
        this.distributeDosiersToColumns();
        this.toastService.success(`Demande envoyée : un manager doit valider le passage vers « ${this.columnTitle(to)} »`);
        return;
      }
      this.toastService.success(`Dossier #${dossier.id} déplacé vers « ${this.columnTitle(to)} »`);
      this.dossierUpdated.emit();
    } catch (error) {
      console.error('Failed to update dossier status:', error);
      dossier.status = previousStatus;
      this.distributeDosiersToColumns();
      this.toastService.error('Échec de la mise à jour du statut');
    }
  }

  private columnTitle(status: DossierStatus): string { return this.columns.find((c) => c.id === status)?.title ?? status; }
  private isTransitionAllowed(from: DossierStatus, to: DossierStatus): boolean { return this.workflowTransitions[from]?.includes(to) || false; }

  onKanbanCardClick(card: DsKanbanCard): void {
    const dossier = this.dossiers().find((d) => d.id === Number(card.id));
    if (dossier) this.dossierClick.emit(dossier);
  }

  trackByColumnId(index: number, column: DsKanbanColumn): DossierStatus { return column.id as DossierStatus; }
}
