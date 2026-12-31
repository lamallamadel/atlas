import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, debounceTime, forkJoin } from 'rxjs';
import { DsBadgeComponent, DsButtonComponent, DsEmptyStateComponent, DsFilterOption, DsSkeletonComponent, FilterBarComponent, KpiCardComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { Campaign, CampaignChannel, CampaignState, CampaignSummary, PeopleApiService } from '../../services/people-api.service';
import { campaignDates } from '../../utils/people-view';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { CAMPAIGN_CHANNELS, MANAGERS_ONLY, STATE_VIEW, channelLabel, goalText, plural, share, SEND_ICON } from './campaign-view';
import { CampaignsHeadComponent } from './campaigns-head.component';

const STATES: CampaignState[] = ['ACTIVE', 'UPCOMING', 'ENDED'];

/** Campagnes de l'agence : chiffres clés, filtres par état et par canal, et ce que leurs leads sont devenus. */
@Component({
  selector: 'app-campaigns',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsBadgeComponent, DsButtonComponent, DsEmptyStateComponent, DsSkeletonComponent, FilterBarComponent, KpiCardComponent, WriteActionDirective, CampaignsHeadComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <app-campaigns-head view="liste" [limit]="summary()?.limit ?? null"></app-campaigns-head>
      @if (failed()) {
        <div class="pro-failed" role="alert"><p>La liste n’a pas pu être chargée.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
      } @else if (summary(); as s) {
        @if (s.campaigns) {
          <div class="cp-kpis">
            <ds-kpi-card [value]="s.active" label="Campagnes en cours" [delta]="'sur ' + plural(s.campaigns, 'campagne', 'campagnes')"></ds-kpi-card>
            <ds-kpi-card [value]="s.leads" label="Leads"></ds-kpi-card>
            <ds-kpi-card [value]="s.qualified" label="Qualifiés" [delta]="share(s.qualified, s.leads) + ' % des leads'"></ds-kpi-card>
            <ds-kpi-card [value]="s.won" label="Gagnés" [delta]="share(s.won, s.leads) + ' % des leads'"></ds-kpi-card>
          </div>
          <ds-filter-bar label="des campagnes" [searchValue]="q()" searchPlaceholder="Nom de la campagne" [filters]="filters()" [activeFilter]="state() ?? ''"
            (searchChange)="typed.next($event)" (filterChange)="go({ etat: $event || null, page: null })">
            <select class="ds-field__input ds-field__select cp-select" aria-label="Canal" (change)="pick($event)">
              <option value="" [selected]="!channel()">Tous les canaux</option>
              @for (c of used(); track c.value) { <option [value]="c.value" [selected]="channel() === c.value">{{ c.label }}</option> }
            </select>
          </ds-filter-bar>
        }
        @if (loading()) {
          <ds-skeleton variant="rect" height="160px"></ds-skeleton>
        } @else if (!campaigns().length) {
          @if (q() || state() || channel()) {
            <p class="pro-muted" role="status">Aucun résultat pour cette recherche.</p>
          } @else {
            @if (canEdit) {
              <ds-empty-state appWriteAction title="Aucune campagne pour l’instant." [icon]="icon" description="Une campagne regroupe les leads venus d’une même action : un salon, des portes ouvertes, un parrainage."
                ctaLabel="Nouvelle campagne" (ctaClick)="create()"></ds-empty-state>
            } @else {
              <ds-empty-state title="Aucune campagne pour l’instant." [icon]="icon" [description]="managersOnly"></ds-empty-state>
            }
          }
        } @else {
          <div class="cp-table-wrap" tabindex="0" role="region" aria-label="Campagnes">
            <table class="ds-table-stack cp-table cp-table--wide">
              <thead><tr><th scope="col">Campagne</th><th scope="col">Période</th><th scope="col" class="cp-num">Leads</th><th scope="col" class="cp-num">Qualifiés</th><th scope="col" class="cp-num">Gagnés</th><th scope="col">Leads gagnés</th><th scope="col">État</th></tr></thead>
              <tbody>
                @for (c of campaigns(); track c.id) {
                  <tr>
                    <th scope="row">
                      <div>
                        <a [routerLink]="['/pro/campagnes', c.id]">{{ c.name }}</a>
                        @if (c.channel || (canEdit && c.goalMetric && c.goalTarget)) {
                          <div class="cp-under">
                            @if (c.channel) { <ds-badge status="neutral" size="sm">{{ channelOf(c.channel) }}</ds-badge> }
                            @if (canEdit && c.goalMetric && c.goalTarget) { <span class="cp-sub">Objectif : {{ goal(c.goalMetric, c.goalTarget) }}</span> }
                          </div>
                        }
                      </div>
                    </th>
                    <td data-label="Période" class="cp-muted">{{ dates(c) || '—' }}</td>
                    <td data-label="Leads" class="cp-num cp-strong">{{ c.leads }}</td>
                    <td data-label="Qualifiés" class="cp-num">{{ c.qualified }}</td>
                    <td data-label="Gagnés" class="cp-num">{{ c.won }}</td>
                    <td data-label="Leads gagnés">
                      <span class="cp-rate">
                        <span class="cp-bar" aria-hidden="true"><span class="cp-bar__q" [style.width.%]="share(c.qualified, c.leads)"></span><span class="cp-bar__w" [style.width.%]="share(c.won, c.leads)"></span></span>
                        <span class="cp-strong">{{ c.leads ? share(c.won, c.leads) + ' %' : '—' }}</span>
                      </span>
                    </td>
                    <td data-label="État"><ds-badge [status]="view[c.state].badge" size="sm">{{ view[c.state].label }}</ds-badge></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <p class="cp-legend">
            <span><i class="cp-key cp-key--q" aria-hidden="true"></i>qualifiés</span>
            <span><i class="cp-key cp-key--w" aria-hidden="true"></i>gagnés, sur les leads de la campagne</span>
            @if (!canEdit) { <span>Chiffres comptés sur les dossiers que vous voyez.</span> }
          </p>
          @if (pages() > 1) {
            <nav class="pro-pages" aria-label="Pages">
              <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="go({ page: page() - 1 || null })">Précédent</ds-button>
              <span>Page {{ page() + 1 }} sur {{ pages() }}</span>
              <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="go({ page: page() + 1 })">Suivant</ds-button>
            </nav>
          }
        }
      } @else {
        <div aria-busy="true"><ds-skeleton variant="rect" height="160px"></ds-skeleton><span class="sr-only">Chargement des campagnes</span></div>
      }
    </div>
  `,
  styles: [CAMPAIGN_STYLES, `
    .cp-select { width: auto; min-width: 180px; max-width: 100%; height: 40px; }
  `],
})
export class CampaignsComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  readonly campaigns = signal<Campaign[]>([]);
  readonly summary = signal<CampaignSummary | null>(null);
  readonly q = signal('');
  readonly state = signal<CampaignState | null>(null);
  readonly channel = signal<CampaignChannel | null>(null);
  readonly page = signal(0);
  readonly pages = signal(0);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly typed = new Subject<string>();
  /** Canaux qu'au moins une campagne porte, dans l'ordre du formulaire. */
  readonly used = computed(() => CAMPAIGN_CHANNELS.filter((c) => this.summary()?.channels.includes(c.value)));
  /** Filtres par état, avec le nombre de campagnes qui répondent à la recherche et au canal. */
  readonly filters = computed<DsFilterOption[]>(() => {
    const s = this.summary();
    return s ? [
      { value: '', label: 'Toutes', count: s.matching }, { value: 'ACTIVE', label: 'En cours', count: s.matchingActive },
      { value: 'UPCOMING', label: 'À venir', count: s.matchingUpcoming }, { value: 'ENDED', label: 'Terminées', count: s.matchingEnded },
    ] : [];
  });
  readonly view = STATE_VIEW;
  readonly managersOnly = MANAGERS_ONLY;
  readonly icon = SEND_ICON;
  readonly dates = campaignDates;
  readonly channelOf = channelLabel;
  readonly goal = goalText;
  readonly plural = plural;
  readonly share = share;
  private request = 0;

  constructor() {
    const destroyed = inject(DestroyRef);
    this.typed.pipe(debounceTime(300), takeUntilDestroyed(destroyed)).subscribe((q) => this.go({ q: q.trim() || null, page: null }));
    this.route.queryParamMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      const state = p.get('etat') as CampaignState | null;
      const channel = p.get('canal') as CampaignChannel | null;
      this.q.set(p.get('q') ?? '');
      this.state.set(state && STATES.includes(state) ? state : null);
      this.channel.set(CAMPAIGN_CHANNELS.some((c) => c.value === channel) ? channel : null);
      this.page.set(Math.max(0, Number(p.get('page')) || 0));
      this.load();
    });
  }

  pick(event: Event): void {
    this.go({ canal: (event.target as HTMLSelectElement).value || null, page: null });
  }

  go(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' });
  }

  create(): void {
    void this.router.navigate(['/pro/campagnes/nouvelle']);
  }

  load(): void {
    const mine = ++this.request;
    this.loading.set(true);
    this.failed.set(false);
    forkJoin({
      list: this.api.campaigns(this.q(), this.page(), 20, this.state(), this.channel()),
      summary: this.api.campaignSummary(this.q(), this.channel()),
    }).subscribe({
      next: (r) => {
        if (mine !== this.request) return;
        this.campaigns.set(r.list.content);
        this.pages.set(r.list.totalPages);
        this.summary.set(r.summary);
        this.loading.set(false);
      },
      error: () => { if (mine === this.request) { this.loading.set(false); this.failed.set(true); } },
    });
  }
}
