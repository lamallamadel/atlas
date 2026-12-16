import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSelectComponent, DsSkeletonComponent,
  DsTextareaComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsBadgeStatus, DsSelectOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { longDate } from '../../services/billing-api.service';
import { AgencyRequestRow, AgencyRequestStatus, PlatformApiService } from '../../services/platform-api.service';

const STATUS: Record<AgencyRequestStatus, { label: string; badge: DsBadgeStatus }> = {
  PENDING: { label: 'À traiter', badge: 'warning' },
  ACCEPTED: { label: 'Acceptée', badge: 'success' },
  REJECTED: { label: 'Refusée', badge: 'neutral' },
};

/** Plateforme : demandes d'ouverture d'agence reçues par la page d'inscription (SF-26, EX-PLT-008). */
@Component({
  selector: 'app-plateforme-demandes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSelectComponent, DsSkeletonComponent, DsTextareaComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Demandes" titleAccent="d’agences"
        description="Reçues par la page d’inscription, les plus anciennes d’abord. Atlas n’envoie aucun e-mail à un refus : prévenez la personne."></ds-page-header>

      <ds-card [pad]="true" elevation="xs">
        <div class="pf-filters">
          <ds-select label="État" name="status" [options]="statuses" [ngModel]="status" (ngModelChange)="status = $event; go(0)"></ds-select>
        </div>
      </ds-card>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Les demandes n’ont pas pu être chargées" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else if (rows().length === 0) {
        <ds-empty-state title="Aucune demande" description="Aucune demande dans cet état."></ds-empty-state>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <div class="pf-wrap">
            <table class="pf-table">
              <caption class="sr-only">Demandes d’agences</caption>
              <thead>
                <tr><th scope="col">Agence</th><th scope="col">Contact</th><th scope="col">Équipe et message</th><th scope="col">Reçue le</th><th scope="col">État</th><th scope="col"><span class="sr-only">Actions</span></th></tr>
              </thead>
              <tbody>
                @for (r of rows(); track r.id) {
                  <tr>
                    <th scope="row"><span class="pf-name">{{ r.agencyName }}</span><span class="pf-id">{{ r.city }}</span></th>
                    <td>{{ r.firstName }} {{ r.lastName }}
                      <a class="pf-link pf-block" [href]="'mailto:' + r.email">{{ r.email }}</a>
                      <a class="pf-link pf-block" [href]="'tel:' + r.phone">{{ r.phone }}</a></td>
                    <td>@if (r.teamSize) { <span class="pf-block">{{ r.teamSize }} personnes</span> }
                      <span class="pf-message">{{ r.message || (r.teamSize ? '' : '—') }}</span></td>
                    <td class="pf-nowrap">{{ date(r.createdAt) }}</td>
                    <td><ds-badge [status]="badge(r).badge" size="sm">{{ badge(r).label }}</ds-badge>
                      @if (r.decisionNote) { <span class="pf-id">{{ r.decisionNote }}</span> }</td>
                    <td>
                      @if (r.orgId) {
                        <a class="pf-link" [routerLink]="['/plateforme/organisations', r.orgId]">Voir l’agence</a>
                      } @else if (deciding() === r.id) {
                        <form class="pf-decide" (ngSubmit)="reject(r)" novalidate>
                          <ds-textarea label="Motif du refus (interne)" name="reason" [rows]="2" [maxLength]="500" [(ngModel)]="reason" [error]="error()"></ds-textarea>
                          <div class="pf-row">
                            <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy()" [disabled]="busy()">Confirmer le refus</ds-button>
                            <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="deciding.set(null)">Annuler</ds-button>
                          </div>
                        </form>
                      } @else if (r.status === 'PENDING') {
                        <div class="pf-row">
                          <a class="pf-link" routerLink="/plateforme/agences/nouvelle" [queryParams]="{ demande: r.id }" [attr.aria-label]="'Créer l’agence ' + r.agencyName">Créer l’agence</a>
                          <ds-button variant="ghost" size="sm" [ariaLabel]="'Refuser ' + r.agencyName" (dsClick)="start(r)">Refuser</ds-button>
                        </div>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <nav class="pf-pager" aria-label="Pages des demandes">
            <span>{{ total() }} demande{{ total() > 1 ? 's' : '' }}, page {{ page() + 1 }} sur {{ pages() }}</span>
            <span class="pf-row">
              <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="go(page() - 1)">Précédente</ds-button>
              <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="go(page() + 1)">Suivante</ds-button>
            </span>
          </nav>
        </ds-card>
      }
    </div>
  `,
})
export class DemandesComponent {
  private readonly api = inject(PlatformApiService);
  private readonly toast = inject(DsToastService);

  readonly statuses: DsSelectOption[] = [
    ...Object.entries(STATUS).map(([value, s]) => ({ value, label: s.label })),
    { value: '', label: 'Toutes' },
  ];
  status = 'PENDING';
  reason = '';

  readonly rows = signal<AgencyRequestRow[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = signal(1);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly deciding = signal<number | null>(null);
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
    this.api.requests({ status: this.status, page: this.page() }).subscribe({
      next: (p) => {
        this.rows.set(p.content);
        this.total.set(p.totalElements);
        this.pages.set(Math.max(1, p.totalPages));
        this.loading.set(false);
      },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }

  start(r: AgencyRequestRow): void {
    this.reason = '';
    this.error.set(null);
    this.deciding.set(r.id);
  }

  reject(r: AgencyRequestRow): void {
    const reason = this.reason.trim();
    if (reason.length < 3) {
      this.error.set('Indiquez un motif de 3 caractères au moins.');
      return;
    }
    this.busy.set(true);
    this.api.rejectRequest(r.id, reason).subscribe({
      next: (row) => {
        this.busy.set(false);
        this.deciding.set(null);
        if (this.status === 'PENDING') {
          this.rows.update((list) => list.filter((x) => x.id !== row.id));
          this.total.update((n) => Math.max(0, n - 1));
        } else {
          this.rows.update((list) => list.map((x) => (x.id === row.id ? row : x)));
        }
        this.toast.success(`La demande de ${row.agencyName} est refusée.`);
      },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Le refus n’a pas pu être enregistré.')); },
    });
  }

  badge(r: AgencyRequestRow) { return STATUS[r.status]; }
  date(iso: string): string { return longDate(iso); }
}
