import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsFactDirective, DsFactListComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { CampaignChannelRow, CampaignLimit, PeopleApiService } from '../../services/people-api.service';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { channelLabel, cost, plural, share, BARS_ICON } from './campaign-view';
import { CampaignsHeadComponent } from './campaigns-head.component';

/** Bilan par canal : ce que chaque canal a rapporté, et ce qu'il a coûté pour les managers. */
@Component({
  selector: 'app-campaign-channels',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsFactDirective, DsFactListComponent, DsSkeletonComponent, WriteActionDirective, CampaignsHeadComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <app-campaigns-head view="canaux" [limit]="limit()"></app-campaigns-head>
      @if (failed()) {
        <div class="pro-failed" role="alert"><p>Le bilan n’a pas pu être chargé.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
      } @else if (rows(); as list) {
        @if (!list.length) {
          @if (canEdit) {
            <ds-empty-state appWriteAction title="Aucune campagne pour l’instant." [icon]="icon" description="Le bilan compare les canaux dès qu’une campagne a reçu des leads." ctaLabel="Nouvelle campagne" (ctaClick)="create()"></ds-empty-state>
          } @else {
            <ds-empty-state title="Aucune campagne pour l’instant." [icon]="icon" description="Le bilan compare les canaux dès qu’une campagne a reçu des leads."></ds-empty-state>
          }
        } @else {
          <div class="cp-cols cp-cols--wide">
            <ds-card [pad]="true">
              <h2 class="cp-title">Leads par canal</h2>
              <ul class="cp-steps" aria-label="Leads et leads gagnés par canal">
                @for (r of list; track r.channel) {
                  <li><span>{{ name(r.channel) }}</span>
                    <span class="cp-bar" aria-hidden="true"><span class="cp-bar__q" [style.width.%]="(r.leads / max()) * 100"></span><span class="cp-bar__w" [style.width.%]="(r.won / max()) * 100"></span></span>
                    <span class="cp-num cp-strong">{{ r.leads }}</span></li>
                }
              </ul>
              <p class="cp-legend cp-legend--top"><span><i class="cp-key cp-key--q" aria-hidden="true"></i>leads</span><span><i class="cp-key cp-key--w" aria-hidden="true"></i>dont gagnés</span></p>
            </ds-card>
            <ds-card [pad]="true">
              <div class="cp-stack">
                <h2 class="cp-title cp-title--flat">À retenir</h2>
                @if (top(); as t) {
                  <ds-fact-list [stacked]="true">
                    <ng-template dsFact="Le plus de leads">{{ name(t.channel) }}, {{ plural(t.leads, 'lead', 'leads') }}</ng-template>
                    @if (best(); as b) { <ng-template dsFact="Meilleur taux de leads gagnés">{{ name(b.channel) }}, {{ share(b.won, b.leads) }} %</ng-template> }
                    @if (cheap(); as c) { <ng-template dsFact="Coût par lead le plus bas">{{ name(c.channel) }}, {{ cost(c.budget, c.paidLeads ?? 0) }}</ng-template> }
                  </ds-fact-list>
                } @else {
                  <p class="pro-muted">Aucun lead ne vient encore d’une campagne.</p>
                }
                <p class="cp-hint">Un dossier sans campagne d’origine n’est pas compté ici : sa source reste sur le dossier.{{ canEdit ? '' : ' Chiffres comptés sur les dossiers que vous voyez.' }}</p>
              </div>
            </ds-card>
          </div>
          <div class="cp-table-wrap" tabindex="0" role="region" aria-label="Bilan par canal">
            <table class="ds-table-stack cp-table cp-table--wide">
              <thead><tr><th scope="col">Canal</th><th scope="col" class="cp-num">Campagnes</th><th scope="col" class="cp-num">Leads</th><th scope="col" class="cp-num">Qualifiés</th><th scope="col" class="cp-num">Gagnés</th><th scope="col">Leads gagnés</th>
                @if (canEdit) { <th scope="col" class="cp-num">Coût par lead</th> }</tr></thead>
              <tbody>
                @for (r of list; track r.channel) {
                  <tr>
                    <th scope="row">@if (r.channel) { <a routerLink="/pro/campagnes" [queryParams]="{ canal: r.channel }">{{ name(r.channel) }}</a> } @else { {{ name(null) }} }</th>
                    <td data-label="Campagnes" class="cp-num">{{ r.campaigns }}</td>
                    <td data-label="Leads" class="cp-num cp-strong">{{ r.leads }}</td>
                    <td data-label="Qualifiés" class="cp-num">{{ r.qualified }}</td>
                    <td data-label="Gagnés" class="cp-num">{{ r.won }}</td>
                    <td data-label="Leads gagnés">
                      <span class="cp-rate">
                        <span class="cp-bar" aria-hidden="true"><span class="cp-bar__q" [style.width.%]="share(r.qualified, r.leads)"></span><span class="cp-bar__w" [style.width.%]="share(r.won, r.leads)"></span></span>
                        <span class="cp-strong">{{ r.leads ? share(r.won, r.leads) + ' %' : '—' }}</span>
                      </span>
                    </td>
                    @if (canEdit) { <td data-label="Coût par lead" class="cp-num">{{ cost(r.budget, r.paidLeads ?? 0) }}</td> }
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <p class="cp-legend">
            <span><i class="cp-key cp-key--q" aria-hidden="true"></i>qualifiés</span>
            <span><i class="cp-key cp-key--w" aria-hidden="true"></i>gagnés, sur les leads du canal</span>
            @if (canEdit) { <span>Le coût par lead se calcule sur les campagnes qui ont un budget.</span> }
          </p>
        }
      } @else {
        <div aria-busy="true"><ds-skeleton variant="rect" height="200px"></ds-skeleton><span class="sr-only">Chargement du bilan</span></div>
      }
    </div>
  `,
  styles: [CAMPAIGN_STYLES, `.cp-legend--top { margin-top: var(--ds-space-3); }`],
})
export class CampaignChannelsComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  readonly rows = signal<CampaignChannelRow[] | null>(null);
  readonly limit = signal<CampaignLimit | null>(null);
  readonly failed = signal(false);
  readonly max = computed(() => Math.max(1, ...(this.rows() ?? []).map((r) => r.leads)));
  private readonly withLeads = computed(() => (this.rows() ?? []).filter((r) => r.leads));
  readonly top = computed(() => this.withLeads()[0] ?? null);
  readonly best = computed(() => this.withLeads().filter((r) => r.won).sort((a, b) => b.won / b.leads - a.won / a.leads)[0] ?? null);
  /** Canal au coût par lead le plus bas, parmi ceux dont une campagne a un budget (managers). */
  readonly cheap = computed(() => (this.rows() ?? []).filter((r) => r.budget && r.paidLeads)
    .sort((a, b) => a.budget! / a.paidLeads! - b.budget! / b.paidLeads!)[0] ?? null);
  readonly icon = BARS_ICON;
  readonly name = channelLabel;
  readonly cost = cost;
  readonly plural = plural;
  readonly share = share;

  constructor() {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.rows.set(null);
    forkJoin({ rows: this.api.campaignChannels(), summary: this.api.campaignSummary() }).subscribe({
      next: (r) => { this.rows.set(r.rows); this.limit.set(r.summary.limit); },
      error: () => this.failed.set(true),
    });
  }

  create(): void {
    void this.router.navigate(['/pro/campagnes/nouvelle']);
  }
}
