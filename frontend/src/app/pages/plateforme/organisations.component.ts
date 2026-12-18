import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent,
  DsSelectComponent, DsSkeletonComponent, DsTextareaComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { longDate } from '../../services/billing-api.service';
import { OrganizationType, PlatformApiService, PlatformOrganization } from '../../services/platform-api.service';

const TYPE_LABELS: Record<OrganizationType, string> = { AGENCY: 'Agence', OWNER: 'Propriétaire', PLATFORM: 'Plateforme' };
const REASON_MIN = 3;

/** Plateforme : agences et propriétaires, à suspendre ou réactiver avec un motif (SF-26). */
@Component({
  selector: 'app-plateforme-organisations',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent, DsTextareaComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Les" titleAccent="organisations"
        description="Agences et propriétaires inscrits. Une organisation suspendue garde ses données."><a slot="actions" class="pro-tool" routerLink="/plateforme/agences/nouvelle"><ds-icon name="plus" [size]="16" aria-hidden="true"></ds-icon>Créer une agence</a></ds-page-header>

      <form class="pro-filters" role="search" aria-label="Filtrer les organisations" (ngSubmit)="search()">
          <ds-input label="Nom ou identifiant" name="q" [(ngModel)]="q"></ds-input>
          <ds-select label="Type" name="type" [options]="types" [(ngModel)]="type"></ds-select>
          <ds-checkbox label="Suspendues seulement" name="suspended" [(ngModel)]="onlySuspended"></ds-checkbox>
          <ds-button variant="marine" prefixIcon="search" nativeType="submit">Rechercher</ds-button>
        </form>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Les organisations n’ont pas pu être chargées" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else if (rows().length === 0) {
        <ds-empty-state title="Aucune organisation" description="Aucune organisation ne correspond à cette recherche."></ds-empty-state>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <div class="pf-wrap">
            <table class="pf-table">
              <caption class="sr-only">Organisations</caption>
              <thead>
                <tr><th scope="col">Organisation</th><th scope="col">Type</th><th scope="col">Ville</th><th scope="col">Vérifiée</th><th scope="col">Créée le</th><th scope="col">État</th><th scope="col"><span class="sr-only">Actions</span></th></tr>
              </thead>
              <tbody>
                @for (o of rows(); track o.orgId) {
                  <tr>
                    <th scope="row">@if (o.type === 'AGENCY') { <a class="pf-link pf-name" [routerLink]="['/plateforme/organisations', o.orgId]">{{ o.name }}</a> } @else { <span class="pf-name">{{ o.name }}</span> }<span class="pf-id">{{ o.orgId }}</span></th>
                    <td>{{ typeLabel(o) }}</td>
                    <td>{{ o.city || '—' }}</td>
                    <td>{{ o.verified ? 'Oui' : 'Non' }}</td>
                    <td class="pf-nowrap">{{ date(o.createdAt) }}</td>
                    <td class="pf-nowrap">
                      @if (o.suspendedAt) {
                        <ds-badge status="error" size="sm">Suspendue</ds-badge><span class="pf-id">depuis le {{ date(o.suspendedAt) }}</span>
                      } @else { <ds-badge status="success" size="sm">Active</ds-badge> }
                    </td>
                    <td>
                      @if (deciding() === o.orgId) {
                        <form class="pf-decide" (ngSubmit)="confirm(o)" novalidate>
                          @if (o.suspendedAt) {
                            <p>Ses membres retrouvent l’accès et ses annonces reviennent sur le portail.</p>
                          } @else {
                            <p>Ses membres perdent l’accès, ses annonces quittent le portail et ses messages ne partent plus. L’abonnement n’est pas modifié.</p>
                          }
                          <ds-textarea label="Motif (interne, non montré à l’organisation)" name="reason" [rows]="2" [maxLength]="500"
                            [(ngModel)]="reason" [error]="error()"></ds-textarea>
                          <div class="pf-row">
                            <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy()" [disabled]="busy()">{{ o.suspendedAt ? 'Confirmer la réactivation' : 'Confirmer la suspension' }}</ds-button>
                            <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="deciding.set(null)">Annuler</ds-button>
                          </div>
                        </form>
                      } @else if (o.type !== 'PLATFORM') {
                        <ds-button variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="(o.suspendedAt ? 'Réactiver ' : 'Suspendre ') + o.name"
                          (dsClick)="start(o)">{{ o.suspendedAt ? 'Réactiver' : 'Suspendre' }}</ds-button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <nav class="pf-pager" aria-label="Pages des organisations">
            <span>{{ total() }} organisation{{ total() > 1 ? 's' : '' }}, page {{ page() + 1 }} sur {{ pages() }}</span>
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
export class OrganisationsComponent {
  private readonly api = inject(PlatformApiService);
  private readonly toast = inject(DsToastService);

  readonly types: DsSelectOption[] = [
    { value: '', label: 'Tous les types' },
    { value: 'AGENCY', label: TYPE_LABELS.AGENCY },
    { value: 'OWNER', label: TYPE_LABELS.OWNER },
  ];
  q = '';
  type = '';
  onlySuspended = false;
  reason = '';

  readonly rows = signal<PlatformOrganization[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = signal(1);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly deciding = signal<string | null>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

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
    this.deciding.set(null);
    this.api.organizations({ q: this.q.trim(), type: this.type, suspended: this.onlySuspended || undefined, page: this.page() }).subscribe({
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

  start(o: PlatformOrganization): void {
    this.reason = '';
    this.error.set(null);
    this.deciding.set(o.orgId);
  }

  confirm(o: PlatformOrganization): void {
    const reason = this.reason.trim();
    if (reason.length < REASON_MIN) {
      this.error.set(`Indiquez un motif de ${REASON_MIN} caractères au moins.`);
      return;
    }
    this.busy.set(true);
    const call = o.suspendedAt ? this.api.reactivate(o.orgId, reason) : this.api.suspend(o.orgId, reason);
    call.subscribe({
      next: (row) => {
        this.busy.set(false);
        this.deciding.set(null);
        this.rows.update((list) => list.map((x) => (x.orgId === row.orgId ? row : x)));
        this.toast.success(row.suspendedAt ? `${row.name} est suspendue.` : `${row.name} est de nouveau active.`);
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'La décision n’a pas pu être enregistrée.'));
      },
    });
  }

  typeLabel(o: PlatformOrganization): string { return TYPE_LABELS[o.type] ?? o.type; }
  date(iso: string): string { return longDate(iso); }
}
