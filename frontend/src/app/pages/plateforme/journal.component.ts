import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent, PageHeaderComponent,
} from '../../design-system';
import { JournalEntry, PlatformApiService } from '../../services/platform-api.service';
import { ACTION_OPTIONS, actionLabel } from './journal-actions';

/** Plateforme : qui a fait quoi, quand, sur quelle organisation et pourquoi (SF-26). */
@Component({
  selector: 'app-plateforme-journal',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Journal de la" titleAccent="plateforme"
        description="Les actions de l’équipe Atlas, les plus récentes d’abord. Une ligne ne se modifie pas."></ds-page-header>

      <ds-card [pad]="true" elevation="xs">
        <form class="pf-filters" role="search" aria-label="Filtrer le journal" (ngSubmit)="search()">
          <ds-input label="Identifiant de l’organisation" name="orgId" placeholder="ORG-…" [(ngModel)]="orgId"></ds-input>
          <ds-select label="Action" name="action" [options]="actions" [(ngModel)]="action"></ds-select>
          <ds-button variant="marine" nativeType="submit">Filtrer</ds-button>
        </form>
      </ds-card>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Le journal n’a pas pu être chargé" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else if (rows().length === 0) {
        <ds-empty-state title="Aucune action" description="Aucune action ne correspond à ces filtres."></ds-empty-state>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <div class="pf-wrap">
            <table class="pf-table">
              <caption class="sr-only">Journal de la plateforme</caption>
              <thead>
                <tr><th scope="col">Date</th><th scope="col">Auteur</th><th scope="col">Action</th><th scope="col">Organisation</th><th scope="col">Objet</th><th scope="col">Motif</th></tr>
              </thead>
              <tbody>
                @for (e of rows(); track e.id) {
                  <tr>
                    <td class="pf-nowrap">{{ e.occurredAt | date: 'dd/MM/yyyy HH:mm' }}</td>
                    <td><span class="pf-name">{{ e.actorName }}</span><span class="pf-id">{{ e.actorId }}</span></td>
                    <td>{{ label(e.action) }}</td>
                    <td>{{ e.orgId || '—' }}</td>
                    <td>{{ e.target || '—' }}</td>
                    <td>{{ e.reason || '—' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <nav class="pf-pager" aria-label="Pages du journal">
            <span>{{ total() }} action{{ total() > 1 ? 's' : '' }}, page {{ page() + 1 }} sur {{ pages() }}</span>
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
export class JournalComponent {
  private readonly api = inject(PlatformApiService);

  readonly actions = ACTION_OPTIONS;
  readonly label = actionLabel;
  orgId = '';
  action = '';

  readonly rows = signal<JournalEntry[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = signal(1);
  readonly loading = signal(true);
  readonly failed = signal(false);

  constructor() {
    this.load();
  }

  search(): void { this.go(0); }

  go(page: number): void {
    this.page.set(page);
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.journal({ orgId: this.orgId.trim(), action: this.action, page: this.page() }).subscribe({
      next: (p) => {
        this.rows.set(p.content);
        this.total.set(p.totalElements);
        this.pages.set(Math.max(1, p.totalPages));
        this.loading.set(false);
      },
      error: () => {
        this.failed.set(true);
        this.loading.set(false);
      },
    });
  }
}
