import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, FilterBarComponent,
  DsTextareaComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsBadgeStatus, DsFilterOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { REPORT_REASON_LABELS, reportOriginLabel } from '../../services/annonce-report-api.service';
import { ListingReport, PlatformApiService, ReportedListing } from '../../services/platform-api.service';

type Decision = 'suspend' | 'dismiss' | 'release';

const STATUS: Record<ReportedListing['status'], { label: string; badge: DsBadgeStatus }> = {
  DRAFT: { label: 'Brouillon', badge: 'neutral' },
  PUBLISHED: { label: 'En ligne', badge: 'success' },
  SUSPENDED: { label: 'Hors ligne', badge: 'warning' },
  ARCHIVED: { label: 'Archivée', badge: 'neutral' },
};

/**
 * Plateforme : annonces signalées par les visiteurs (SF-26, EX-PLT-011 et EX-PLT-012). L'agence
 * écarte les siens ; Atlas traite ceux des particuliers et peut suspendre toute annonce signalée.
 */
@Component({
  selector: 'app-plateforme-signalements',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, FilterBarComponent, DsTextareaComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Annonces" titleAccent="signalées"
        description="Signalées par des visiteurs du portail, la plus ancienne d’abord. Une annonce suspendue ici ne peut pas être republiée par l’agence sans votre accord."></ds-page-header>
      <ds-filter-bar label="des signalements" [showSearch]="false" [filters]="views" [activeFilter]="view" (filterChange)="view = $event || 'ALL'; go(0)"></ds-filter-bar>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Les signalements n’ont pas pu être chargés" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else if (rows().length === 0) {
        <ds-empty-state title="Aucun signalement" description="Aucune annonce signalée dans cette vue."></ds-empty-state>
      } @else {
        @for (l of rows(); track l.annonceId) {
          <ds-card [pad]="true" elevation="xs">
            <article class="pf-section" [attr.aria-labelledby]="'sg-' + l.annonceId">
              <div class="pf-row">
                <h2 [id]="'sg-' + l.annonceId">{{ l.title }}</h2>
                @if (l.heldAt) { <ds-badge status="error" size="sm">Suspendue par Atlas</ds-badge> }
                @else { <ds-badge [status]="status[l.status].badge" size="sm">{{ status[l.status].label }}</ds-badge> }
              </div>
              <p>{{ l.organizationName }} ({{ l.privateOwner ? 'particulier' : 'agence' }}) · {{ l.city || 'Ville non précisée' }}@if (l.price) { · {{ l.price | number: '1.0-0' }} MAD }</p>
              @if (l.status === 'PUBLISHED') {
                <a class="pf-link" [href]="'/annonces/' + l.annonceId" target="_blank" rel="noopener" [attr.aria-label]="'Voir ' + l.title + ' sur le portail, nouvel onglet'">Voir sur le portail</a>
              }
              @if (l.holdMessage) { <p class="pf-note">Suspendue le {{ l.heldAt | date: 'dd/MM/yyyy' }}. Message envoyé : {{ l.holdMessage }}</p> }

              <ul class="pf-list" [attr.aria-label]="'Signalements de ' + l.title">
                @for (r of l.reports; track r.id) {
                  <li><strong>{{ reasonLabel(r) }}</strong> · {{ r.createdAt | date: 'dd/MM/yyyy HH:mm' }} · {{ outcome(r, l) }}
                    <ds-badge [status]="r.origin === 'ASSISTANT' ? 'info' : 'neutral'" size="sm">{{ originLabel(r) }}</ds-badge>
                    @if (r.comment) { <span class="pf-block">« {{ r.comment }} »</span> }
                    @if (r.reporterEmail) { <a class="pf-link pf-block" [href]="'mailto:' + r.reporterEmail">{{ r.reporterEmail }}</a> }
                  </li>
                }
              </ul>

              @if (deciding() === l.annonceId) {
                <form class="pf-decide" (ngSubmit)="confirm(l)" novalidate>
                  <ds-textarea [label]="field(l)" name="reason" [rows]="2" [maxLength]="500" [(ngModel)]="reason" [error]="error()"></ds-textarea>
                  <div class="pf-row">
                    <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy()" [disabled]="busy()">{{ confirmLabel() }}</ds-button>
                    <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="deciding.set(null)">Annuler</ds-button>
                  </div>
                </form>
              } @else {
                <div class="pf-row">
                  @if (l.heldAt) {
                    <ds-button variant="ghost" size="sm" [ariaLabel]="'Lever la suspension de ' + l.title" (dsClick)="start(l, 'release')">Lever la suspension</ds-button>
                  } @else if (l.status !== 'ARCHIVED') {
                    <ds-button variant="marine" size="sm" [ariaLabel]="'Suspendre l’annonce ' + l.title" (dsClick)="start(l, 'suspend')">Suspendre l’annonce</ds-button>
                  }
                  @if (l.privateOwner && hasOpen(l)) {
                    <ds-button variant="ghost" size="sm" [ariaLabel]="'Écarter les signalements de ' + l.title" (dsClick)="start(l, 'dismiss')">Écarter</ds-button>
                  }
                </div>
              }
            </article>
          </ds-card>
        }
        <nav class="pf-pager" aria-label="Pages des annonces signalées">
          <span>{{ total() }} annonce{{ total() > 1 ? 's' : '' }}, page {{ page() + 1 }} sur {{ pages() }}</span>
          <span class="pf-row">
            <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="go(page() - 1)">Précédente</ds-button>
            <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="go(page() + 1)">Suivante</ds-button>
          </span>
        </nav>
      }
    </div>
  `,
})
export class SignalementsComponent {
  private readonly api = inject(PlatformApiService);
  private readonly toast = inject(DsToastService);

  readonly status = STATUS;
  readonly views: DsFilterOption[] = [
    { value: 'OPEN', label: 'À traiter' },
    { value: 'DISMISSED', label: 'Écartés par l’agence, encore en ligne' },
    { value: 'HELD', label: 'Suspendues par Atlas' },
    { value: 'ALL', label: 'Toutes' },
  ];
  view = 'OPEN';
  reason = '';

  readonly rows = signal<ReportedListing[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = signal(1);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly deciding = signal<number | null>(null);
  readonly decision = signal<Decision>('suspend');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  constructor() { this.load(); }

  go(page: number): void {
    this.page.set(page);
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.deciding.set(null);
    this.api.reportedListings({ view: this.view, page: this.page() }).subscribe({
      next: (p) => {
        this.rows.set(p.content);
        this.total.set(p.totalElements);
        this.pages.set(Math.max(1, p.totalPages));
        this.loading.set(false);
      },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }

  start(l: ReportedListing, decision: Decision): void {
    this.reason = '';
    this.error.set(null);
    this.decision.set(decision);
    this.deciding.set(l.annonceId);
  }

  confirm(l: ReportedListing): void {
    const reason = this.reason.trim();
    if (reason.length < 3) {
      this.error.set('Écrivez 3 caractères au moins.');
      return;
    }
    if (this.busy()) return;
    this.busy.set(true);
    this.call(l.annonceId, reason).subscribe({
      next: (row) => {
        this.busy.set(false);
        this.deciding.set(null);
        this.toast.success(this.done(row));
        if (this.view === 'ALL') {
          this.rows.update((list) => list.map((x) => (x.annonceId === row.annonceId ? row : x)));
        } else {
          // Traitée : elle ne correspond plus à la vue affichée.
          this.rows.update((list) => list.filter((x) => x.annonceId !== row.annonceId));
          this.total.update((n) => Math.max(0, n - 1));
        }
      },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'La décision n’a pas pu être enregistrée.')); },
    });
  }

  field(l: ReportedListing): string {
    if (this.decision() === 'suspend') return l.privateOwner ? 'Message au propriétaire (il le lira)' : 'Message à l’agence (elle le lira)';
    return 'Motif (interne)';
  }

  confirmLabel(): string {
    return { suspend: 'Confirmer la suspension', dismiss: 'Confirmer', release: 'Lever la suspension' }[this.decision()];
  }

  reasonLabel(r: ListingReport): string { return REPORT_REASON_LABELS[r.reasonCode] ?? r.reasonCode; }
  originLabel(r: ListingReport): string { return reportOriginLabel(r.origin); }

  outcome(r: ListingReport, l: ReportedListing): string {
    if (r.status === 'OPEN') return 'à traiter';
    const by = r.closedByAtlas ? 'Atlas' : l.privateOwner ? 'le propriétaire' : 'l’agence';
    return r.resolution === 'ANNONCE_SUSPENDED' ? `Annonce suspendue par ${by}` : `Écarté par ${by}`;
  }

  hasOpen(l: ReportedListing): boolean { return l.reports.some((r) => r.status === 'OPEN'); }

  private call(id: number, reason: string) {
    switch (this.decision()) {
      case 'suspend': return this.api.suspendListing(id, reason);
      case 'dismiss': return this.api.dismissReports(id, reason);
      case 'release': return this.api.releaseListing(id, reason);
    }
  }

  private done(l: ReportedListing): string {
    switch (this.decision()) {
      case 'suspend': return `« ${l.title} » est suspendue.`;
      case 'dismiss': return `Signalements de « ${l.title} » écartés.`;
      case 'release': return `« ${l.title} » peut être republiée par l’annonceur.`;
    }
  }
}
