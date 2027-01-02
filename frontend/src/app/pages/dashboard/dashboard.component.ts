import { Component, OnInit, OnDestroy } from '@angular/core';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { Router } from '@angular/router';
import { DsDialogService } from '../../design-system';
import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';
import { DashboardKpiService } from '../../services/dashboard-kpi.service';
import { DossierResponse } from '../../services/dossier-api.service';
import { AnnonceApiService, AnnonceResponse } from '../../services/annonce-api.service';
import { AriaLiveAnnouncerService } from '../../services/aria-live-announcer.service';
import type { ActionButtonConfig } from '../../components/empty-state-actions.types';
import { DossierCreateDialogComponent } from '../dossiers/dossier-create-dialog.component';
import { interval, Subject, takeUntil, takeWhile, BehaviorSubject, skip } from 'rxjs';
import { listStaggerAnimation, itemAnimation } from '../../animations/list-animations';
import { RouterLink } from '@angular/router';
import { AsyncPipe, DatePipe } from '@angular/common';
// Design System
import { PageHeaderComponent }     from '../../design-system/patterns/page-header/page-header.component';
import { KpiCardComponent }        from '../../design-system/patterns/kpi-card/kpi-card.component';
import { FilterBarComponent, DsFilterOption } from '../../design-system/patterns/filter-bar/filter-bar.component';
import { DsAvatarComponent }       from '../../design-system/primitives/ds-avatar/ds-avatar.component';
import { DsBadgeComponent, DsBadgeStatus } from '../../design-system/primitives/ds-badge/ds-badge.component';
import { DsEmptyStateComponent }   from '../../design-system/primitives/ds-empty-state/ds-empty-state.component';
import { DsSkeletonComponent }     from '../../design-system/primitives/ds-skeleton/ds-skeleton.component';
import { DsCardComponent }           from '../../design-system/primitives/ds-card/ds-card.component';
import { DsButtonComponent }         from '../../design-system/primitives/ds-button/ds-button.component';
import { DsIconComponent }           from '../../design-system/icons/ds-icon.component';
import { AccountApiService } from '../../services/account-api.service';
import { BuyerInboxApiService, DayAppointment, DayClient, waitingCount } from '../../services/buyer-inbox-api.service';
import { dossierOriginLabel } from '../../utils/lead-source';

import { WriteActionDirective } from '../../directives/write-action.directive';
import { TrialChecklistComponent } from '../../components/trial-checklist/trial-checklist.component';
import { AgencyFeedbackPromptComponent } from '../../components/agency-feedback/agency-feedback-prompt.component';
/** Indicateurs du tableau de bord, chacun nommé d'après ce qu'il compte (voir DashboardKpiService). */
export type KpiKey = 'annoncesPubliees' | 'dossiersATraiter' | 'nouveauxDossiers';

interface KpiCard {
  title: string;
  description: string;
  value: number;
  displayValue: number;
  loading: boolean;
  error: string;
  /** Évolution en %, ou null quand il n'y a rien à comparer (stocks, période précédente vide). */
  trendValue: number | null;
  trend: string;
  /** Courbe sous le chiffre ; null tant qu'elle n'est pas chargée. */
  series: number[] | null;
}

/** Libellés des statuts de dossier, comme dans la liste des dossiers. */
export const DOSSIER_STATUS_LABELS: Record<string, string> = {
  NEW: 'Nouveau', QUALIFYING: 'En qualification', QUALIFIED: 'Qualifié',
  APPOINTMENT: 'Rendez-vous', WON: 'Gagné', LOST: 'Perdu', ARCHIVED: 'Archivé',
};

const PERIOD_DESCRIPTIONS: Record<string, string> = {
  TODAY: "Aujourd'hui, comparé à hier à la même heure",
  LAST_7_DAYS: '7 derniers jours, comparés aux 7 précédents',
  LAST_30_DAYS: '30 derniers jours, comparés aux 30 précédents',
};

@Component({
    selector: 'app-dashboard',
    templateUrl: './dashboard.component.html',
    styleUrls: ['./dashboard.component.scss'],
    animations: [listStaggerAnimation, itemAnimation],
    imports: [WriteActionDirective, TrialChecklistComponent, AgencyFeedbackPromptComponent, 
      AsyncPipe, DatePipe, RouterLink,
      PageHeaderComponent, KpiCardComponent, FilterBarComponent,
      DsAvatarComponent, DsBadgeComponent, DsEmptyStateComponent, DsSkeletonComponent,
      DsCardComponent, DsButtonComponent, DsIconComponent,
    ]
})
export class DashboardComponent implements OnInit, OnDestroy {
  readonly formatPrice = formatAnnoncePrice;
  readonly statusLabel = annonceStatusLabel;

  private destroy$ = new Subject<void>();

  selectedPeriod$ = new BehaviorSubject<string>('TODAY');
  selectedDossierFilter$ = new BehaviorSubject<string>('A_TRAITER');

  isHandset = false;
  isTablet = false;
  isDesktop = false;

  /* ── Propriétés DS ── */
  periods = [
    { value: 'TODAY', label: "Aujourd'hui" },
    { value: 'LAST_7_DAYS', label: '7 jours' },
    { value: 'LAST_30_DAYS', label: '30 jours' },
  ];

  dossierFilters: DsFilterOption[] = [
    { value: 'A_TRAITER', label: 'À traiter' },
    { value: 'RECENTS',   label: 'Récents' },
    { value: 'ASSIGNES',  label: 'Assignés à moi' },
  ];

  getDossierBadgeStatus(status: string): DsBadgeStatus {
    const map: Record<string, DsBadgeStatus> = {
      NEW: 'new', QUALIFYING: 'qualification', QUALIFIED: 'qualification',
      APPOINTMENT: 'rdv', WON: 'won', LOST: 'lost', ARCHIVED: 'archived',
    };
    return map[status] ?? 'neutral';
  }

  dossierStatusLabel(status: string | null | undefined): string {
    return (status && DOSSIER_STATUS_LABELS[status]) || status || '—';
  }

  goToDossier(id: number): void {
    this.router.navigate(['/pro/dossiers', id]);
  }

  goToAnnonce(id: number): void {
    this.router.navigate(['/pro/annonces', id]);
  }

  kpiCards: Record<KpiKey, KpiCard> = {
    annoncesPubliees: this.card('Annonces publiées', 'En ligne sur le portail'),
    dossiersATraiter: this.card('Dossiers à traiter', 'Nouveaux, pas encore pris en charge'),
    nouveauxDossiers: this.card('Nouveaux dossiers', PERIOD_DESCRIPTIONS['TODAY']),
  };

  recentDossiers: DossierResponse[] = [];
  loadingRecent = false;
  errorRecent = '';

  recentAnnonces: AnnonceResponse[] = [];
  loadingAnnonces = false;

  readonly origin = dossierOriginLabel;
  readonly today = new Date();
  /** Prénom de la personne connectée, pour le titre ; vide tant qu'il n'est pas connu. */
  firstName = '';
  /** Journée de l'agent, lue sur la page Relances : rendez-vous et clients qui attendent. */
  loadingDay = false;
  todayAppointments: DayAppointment[] = [];
  waitingClients: { client: DayClient; kind: 'new' | 'silent'; reason: string }[] = [];
  waitingTotal = 0;

  constructor(
    private dashboardKpiService: DashboardKpiService,
    protected router: Router,
    private ariaAnnouncer: AriaLiveAnnouncerService,
    private breakpointObserver: BreakpointObserver,
    private dialog: DsDialogService,
    private annonceApiService: AnnonceApiService,
    private accountApi: AccountApiService,
    private inboxApi: BuyerInboxApiService
  ) { }

  private card(title: string, description: string): KpiCard {
    return { title, description, value: 0, displayValue: 0, loading: true, error: '', trendValue: null, trend: '', series: null };
  }

  ngOnInit(): void {
    this.observeBreakpoints();
    this.loadKpis();
    this.observePeriodChanges();
    this.observeDossierFilterChanges();
  }

  observePeriodChanges(): void {
    this.selectedPeriod$
      .pipe(
        skip(1),
        takeUntil(this.destroy$)
      )
      .subscribe(() => {
        this.loadTrends();
      });
  }

  observeDossierFilterChanges(): void {
    this.selectedDossierFilter$
      .pipe(
        skip(1),
        takeUntil(this.destroy$)
      )
      .subscribe(() => {
        this.loadRecentDossiers();
      });
  }

  onPeriodChange(period: string): void {
    this.selectedPeriod$.next(period);
  }

  onDossierFilterChange(filter: string): void {
    this.selectedDossierFilter$.next(filter);
  }

  observeBreakpoints(): void {
    this.breakpointObserver
      .observe([Breakpoints.Handset, Breakpoints.Tablet, Breakpoints.Web])
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => {
        this.isHandset = this.breakpointObserver.isMatched(Breakpoints.Handset);
        this.isTablet = this.breakpointObserver.isMatched(Breakpoints.Tablet);
        this.isDesktop = this.breakpointObserver.isMatched(Breakpoints.Web);
      });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadKpis(): void {
    this.loadTrends();
    this.loadRecentDossiers();
    this.loadRecentAnnonces();
    this.loadAccount();
    this.loadDay();
  }

  loadAccount(): void {
    this.accountApi.me().subscribe({
      next: (a) => { this.firstName = a.firstName || (a.name ?? '').trim().split(/\s+/)[0] || ''; },
      error: () => undefined,
    });
  }

  /** Rendez-vous du jour et clients à rappeler (nouveaux sans réponse, puis sans nouvelles). */
  loadDay(): void {
    this.loadingDay = true;
    this.inboxApi.inbox(false).subscribe({
      next: (r) => {
        const day = this.today.toLocaleDateString('sv-SE');
        this.todayAppointments = (r.appointments ?? []).filter((a) => a.startTime.slice(0, 10) === day);
        this.waitingClients = [
          ...(r.unanswered ?? []).map((client) => ({ client, kind: 'new' as const, reason: client.unassigned ? 'Nouveau, personne ne s’en occupe' : 'Nouveau, pas encore appelé' })),
          ...(r.silent ?? []).map((client) => ({ client, kind: 'silent' as const, reason: 'Sans nouvelles depuis 3 jours' })),
        ].slice(0, 4);
        this.waitingTotal = waitingCount(r.counts);
        this.loadingDay = false;
      },
      error: () => { this.loadingDay = false; },
    });
  }

  /** Ligne sous le titre : ce qui attend aujourd'hui, ou la description de la page. */
  daySummary(): string {
    if (this.loadingDay || (!this.waitingTotal && !this.todayAppointments.length)) {
      return 'Vos indicateurs, vos derniers dossiers et votre journée.';
    }
    const n = this.todayAppointments.length;
    const parts = [];
    if (this.waitingTotal) parts.push(`${this.waitingTotal} ${this.waitingTotal > 1 ? 'actions attendent' : 'action attend'} sur la page Relances`);
    if (n) parts.push(`${n} rendez-vous ${n > 1 ? 'sont prévus' : 'est prévu'} aujourd’hui`);
    return parts.join(' et ') + '.';
  }

  loadTrends(): void {
    const period = this.selectedPeriod$.value;
    this.kpiCards.nouveauxDossiers.description = PERIOD_DESCRIPTIONS[period] ?? PERIOD_DESCRIPTIONS['LAST_30_DAYS'];
    for (const key of this.getKpiCardKeys()) {
      this.kpiCards[key].loading = true;
      this.kpiCards[key].error = '';
    }

    this.dashboardKpiService.getTrends(period).subscribe({
      next: (trends) => {
        for (const key of this.getKpiCardKeys()) {
          const card = this.kpiCards[key];
          const data = trends[key];
          card.loading = false;
          if (!data) {
            card.error = 'Indicateur indisponible';
            continue;
          }
          card.value = data.currentValue;
          card.series = data.series && data.series.length > 1 ? data.series : null;
          // Les stocks n'ont pas d'évolution ; une période précédente vide non plus.
          card.trendValue = key === 'nouveauxDossiers' ? data.percentageChange : null;
          card.trend = card.trendValue == null ? '' : this.formatTrend(card.trendValue);
          this.animateCounter(key, data.currentValue);
        }
        this.ariaAnnouncer.announcePolite('Indicateurs du tableau de bord chargés');
      },
      error: () => {
        for (const key of this.getKpiCardKeys()) {
          this.kpiCards[key].loading = false;
          this.kpiCards[key].error = 'Erreur lors du chargement des données';
        }
        this.ariaAnnouncer.announceAssertive('Erreur lors du chargement des données du tableau de bord');
      }
    });
  }

  formatTrend(percentageChange: number): string {
    if (percentageChange > 0) {
      return `+${Math.round(percentageChange)}%`;
    } else if (percentageChange < 0) {
      return `${Math.round(percentageChange)}%`;
    } else {
      return '0%';
    }
  }

  kpiTrend(card: KpiCard): 'up' | 'down' | 'flat' | null {
    if (card.trendValue == null) return null;
    return card.trendValue > 0 ? 'up' : card.trendValue < 0 ? 'down' : 'flat';
  }

  loadRecentDossiers(): void {
    this.loadingRecent = true;
    this.errorRecent = '';

    const filter = this.selectedDossierFilter$.value;
    this.dashboardKpiService.getRecentDossiers(filter).subscribe({
      next: (dossiers) => {
        this.recentDossiers = dossiers;
        this.loadingRecent = false;
        this.ariaAnnouncer.announcePolite(`${dossiers.length} dossiers chargés`);
      },
      error: () => {
        this.loadingRecent = false;
        this.errorRecent = 'Erreur lors du chargement des derniers dossiers';
        this.ariaAnnouncer.announceAssertive('Erreur lors du chargement des derniers dossiers');
      }
    });
  }

  /** Les 5 dernières annonces modifiées de l'agence. */
  loadRecentAnnonces(): void {
    this.loadingAnnonces = true;
    this.annonceApiService.list({ size: 5, sort: 'updatedAt,desc' }).subscribe({
      next: (page) => {
        this.recentAnnonces = page.content;
        this.loadingAnnonces = false;
      },
      error: () => {
        this.loadingAnnonces = false;
      }
    });
  }

  animateCounter(cardKey: KpiKey, targetValue: number): void {
    const duration = 1000;
    const steps = 60;
    const increment = targetValue / steps;
    let currentStep = 0;

    interval(duration / steps)
      .pipe(
        takeWhile(() => currentStep < steps),
        takeUntil(this.destroy$)
      )
      .subscribe({
        next: () => {
          currentStep++;
          this.kpiCards[cardKey].displayValue = Math.min(
            Math.round(increment * currentStep),
            targetValue
          );
        },
        complete: () => {
          this.kpiCards[cardKey].displayValue = targetValue;
        }
      });
  }

  getKpiCardKeys(): KpiKey[] {
    return Object.keys(this.kpiCards) as KpiKey[];
  }

  onKpiCardClick(cardKey: KpiKey, event?: Event): void {
    if (this.kpiCards[cardKey].loading || this.kpiCards[cardKey].error) {
      return;
    }
    if (event) {
      event.preventDefault();
      event.stopPropagation();
    }
    if (cardKey === 'annoncesPubliees') {
      this.router.navigate(['/pro/annonces'], { queryParams: { status: 'PUBLISHED' } });
    } else if (cardKey === 'dossiersATraiter') {
      this.router.navigate(['/pro/dossiers'], { queryParams: { status: 'NEW' } });
    } else {
      this.router.navigate(['/pro/dossiers']);
    }
  }

  getEmptyStatePrimaryAction(): ActionButtonConfig {
    return {
      label: 'Créer un dossier',
      handler: () => this.openCreateDossierDialog()
    };
  }

  getEmptyStateSecondaryAction(): ActionButtonConfig {
    return {
      label: 'Importer des leads',
      handler: () => this.router.navigate(['/pro/dossiers'], { queryParams: { import: '1' } })
    };
  }

  protected openCreateDossierDialog(): void {
    const dialogRef = this.dialog.open(DossierCreateDialogComponent, {
      width: '600px',
      maxWidth: '90vw',
      disableClose: false
    });

    dialogRef.closed.subscribe(result => {
      if (result) {
        if (result.openExisting) {
          this.router.navigate(['/dossiers', result.openExisting]);
        } else {
          this.loadRecentDossiers();
          if (result.id) {
            this.router.navigate(['/dossiers', result.id]);
          }
        }
      }
    });
  }

  isExportingToCSV = false;
  isExportingToPDF = false;

  async exportToCSV(): Promise<void> {
    if (this.isExportingToCSV) {
      return;
    }

    this.isExportingToCSV = true;

    try {
      const Papa = await import('papaparse');

      const csvData = this.recentDossiers.map(dossier => ({
        'N°': dossier.id,
        Prospect: dossier.leadName,
        'Téléphone': dossier.leadPhone,
        'Statut': this.dossierStatusLabel(dossier.status),
        'Créé le': dossier.createdAt
      }));

      const csv = Papa.unparse(csvData);

      const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
      const link = document.createElement('a');
      const url = URL.createObjectURL(blob);

      link.setAttribute('href', url);
      link.setAttribute('download', `dossiers_${new Date().toISOString()}.csv`);
      link.style.visibility = 'hidden';

      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      URL.revokeObjectURL(url);

      this.ariaAnnouncer.announcePolite('Export CSV terminé avec succès');
    } catch (error) {
      console.error('Failed to export CSV:', error);
      this.ariaAnnouncer.announceAssertive('Erreur lors de l\'export CSV');
    } finally {
      this.isExportingToCSV = false;
    }
  }

  async exportToPDF(): Promise<void> {
    if (this.isExportingToPDF) {
      return;
    }

    this.isExportingToPDF = true;

    try {
      const [jsPDF, { default: autoTable }] = await Promise.all([
        import('jspdf'),
        import('jspdf-autotable')
      ]);

      const { jsPDF: JsPDFClass } = jsPDF;
      const doc = new JsPDFClass();

      doc.setFontSize(18);
      doc.text('Tableau de bord', 14, 20);

      doc.setFontSize(12);
      doc.text(`Édité le ${new Date().toLocaleString('fr-FR')}`, 14, 30);

      let yPosition = 45;

      doc.setFontSize(14);
      doc.text('Indicateurs', 14, yPosition);
      yPosition += 10;

      const kpiData = this.getKpiCardKeys().map(key => {
        const card = this.kpiCards[key];
        return [card.title, card.value.toString(), card.description, card.trend || '—'];
      });

      autoTable(doc, {
        startY: yPosition,
        head: [['Indicateur', 'Valeur', 'Ce qui est compté', 'Évolution']],
        body: kpiData,
        theme: 'grid',
        styles: { fontSize: 10 },
        headStyles: { fillColor: [66, 139, 202] }
      });

      yPosition = (doc as any).lastAutoTable.finalY + 15;

      if (this.recentDossiers.length > 0) {
        doc.setFontSize(14);
        doc.text('Derniers dossiers', 14, yPosition);
        yPosition += 10;

        const dossierData = this.recentDossiers.map(dossier => [
          dossier.id.toString(),
          dossier.leadName || '—',
          dossier.leadPhone || '—',
          this.dossierStatusLabel(dossier.status),
          new Date(dossier.createdAt).toLocaleDateString('fr-FR')
        ]);

        autoTable(doc, {
          startY: yPosition,
          head: [['N°', 'Prospect', 'Téléphone', 'Statut', 'Créé le']],
          body: dossierData,
          theme: 'striped',
          styles: { fontSize: 9 },
          headStyles: { fillColor: [66, 139, 202] }
        });
      }

      doc.save(`tableau-de-bord_${new Date().toISOString().slice(0, 10)}.pdf`);

      this.ariaAnnouncer.announcePolite('Export PDF terminé avec succès');
    } catch (error) {
      console.error('Failed to export PDF:', error);
      this.ariaAnnouncer.announceAssertive('Erreur lors de l\'export PDF');
    } finally {
      this.isExportingToPDF = false;
    }
  }
}
