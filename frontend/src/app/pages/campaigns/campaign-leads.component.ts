import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsEmptyStateComponent, DsFilterOption, DsSkeletonComponent, FilterBarComponent } from '../../design-system';
import { CampaignLeadFilter, CampaignLeads, PeopleApiService } from '../../services/people-api.service';
import { statusBadge } from '../../utils/people-view';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { FOLDER_ICON, NO_LEAD, NO_LEAD_HOW, frDate, projectLabel, stepLabel } from './campaign-view';

/** Leads d'une campagne : les dossiers qui en viennent, filtrés par ce qu'ils sont devenus. */
@Component({
  selector: 'app-campaign-leads',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsEmptyStateComponent, DsSkeletonComponent, FilterBarComponent],
  template: `
    @if (failed()) {
      <div class="pro-failed" role="alert"><p>Les leads n’ont pas pu être chargés.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
    } @else if (leads(); as r) {
      @if (!r.all) {
        <ds-empty-state [title]="manager() ? noLead : 'Aucun de vos dossiers ne vient de cette campagne.'" [description]="noLeadHow" [icon]="icon"></ds-empty-state>
      } @else {
        <ds-filter-bar label="des leads" [showSearch]="false" [filters]="filters()" [activeFilter]="filter() === 'ALL' ? '' : filter()" (filterChange)="choose($event)"></ds-filter-bar>
        @if (r.page.content.length) {
          <div class="cp-table-wrap" tabindex="0" role="region" aria-label="Leads de la campagne">
            <table class="ds-table-stack cp-table cp-table--wide">
              <thead><tr><th scope="col">Client</th><th scope="col">Projet</th><th scope="col">Étape</th>@if (manager()) { <th scope="col">Agent</th> }<th scope="col">Reçu le</th></tr></thead>
              <tbody>
                @for (l of r.page.content; track l.dossierId) {
                  <tr>
                    <th scope="row"><a [routerLink]="['/pro/dossiers', l.dossierId]">{{ l.client ?? 'Dossier ' + l.dossierId }}</a></th>
                    <td data-label="Projet" class="cp-muted">{{ project(l.caseType) }}</td>
                    <td data-label="Étape"><ds-badge [status]="badge(l.statusCode ?? l.status)" size="sm">{{ step(l.statusCode, l.status) }}</ds-badge></td>
                    @if (manager()) { <td data-label="Agent"><span class="cp-who">@if (l.agent) { <ds-avatar [name]="l.agent" size="sm" aria-hidden="true"></ds-avatar> }{{ l.agent ?? 'Sans agent' }}</span></td> }
                    <td data-label="Reçu le" class="cp-muted">{{ day(l.receivedAt) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          @if (r.page.totalPages > 1) {
            <nav class="pro-pages" aria-label="Pages">
              <ds-button variant="ghost" size="sm" [disabled]="r.page.page === 0" (dsClick)="go(r.page.page - 1)">Précédent</ds-button>
              <span>Page {{ r.page.page + 1 }} sur {{ r.page.totalPages }}</span>
              <ds-button variant="ghost" size="sm" [disabled]="r.page.page + 1 >= r.page.totalPages" (dsClick)="go(r.page.page + 1)">Suivant</ds-button>
            </nav>
          }
        } @else {
          <p class="pro-muted" role="status">Aucun lead dans ce filtre.</p>
        }
        <p class="cp-hint">La campagne d’origine se choisit sur la carte du dossier. Un mandat n’a pas de campagne d’origine.{{ manager() ? '' : ' Vous voyez ici vos dossiers.' }}</p>
      }
    } @else {
      <div aria-busy="true"><ds-skeleton variant="rect" height="160px"></ds-skeleton><span class="sr-only">Chargement des leads</span></div>
    }
  `,
  styles: [CAMPAIGN_STYLES, `:host { display: grid; gap: 18px; }`],
})
export class CampaignLeadsComponent {
  readonly campaignId = input.required<number>();
  readonly manager = input(false);
  private readonly api = inject(PeopleApiService);
  readonly leads = signal<CampaignLeads | null>(null);
  readonly filter = signal<CampaignLeadFilter>('ALL');
  readonly failed = signal(false);
  readonly filters = computed<DsFilterOption[]>(() => {
    const r = this.leads();
    return r ? [
      { value: '', label: 'Tous', count: r.all }, { value: 'QUALIFIED', label: 'Qualifiés', count: r.qualified },
      { value: 'WON', label: 'Gagnés', count: r.won }, { value: 'LOST', label: 'Perdus', count: r.lost },
    ] : [];
  });
  readonly noLead = NO_LEAD;
  readonly noLeadHow = NO_LEAD_HOW;
  readonly icon = FOLDER_ICON;
  readonly badge = statusBadge;
  readonly step = stepLabel;
  readonly project = projectLabel;
  readonly day = frDate;
  private page = 0;
  private request = 0;

  constructor() {
    // Seul le changement de campagne relance tout : le filtre, lui, est choisi par l'utilisateur.
    effect(() => { this.campaignId(); untracked(() => { this.page = 0; this.filter.set('ALL'); this.leads.set(null); this.load(); }); });
  }

  choose(filter: string): void {
    this.filter.set((filter || 'ALL') as CampaignLeadFilter);
    this.go(0);
  }

  go(page: number): void {
    this.page = page;
    this.load();
  }

  load(): void {
    const mine = ++this.request;
    this.failed.set(false);
    this.api.campaignLeads(this.campaignId(), this.filter(), this.page).subscribe({
      next: (r) => { if (mine === this.request) this.leads.set(r); },
      error: () => { if (mine === this.request) this.failed.set(true); },
    });
  }
}
