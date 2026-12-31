import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { forkJoin } from 'rxjs';
import { DsBadgeComponent, DsButtonComponent, DsSkeletonComponent, DsTab, DsTabsComponent, PageHeaderComponent } from '../../design-system';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { Campaign, CampaignOverview, PeopleApiService } from '../../services/people-api.service';
import { campaignDates, campaignFigures } from '../../utils/people-view';
import { CampaignContactsComponent } from './campaign-contacts.component';
import { CampaignLeadsComponent } from './campaign-leads.component';
import { CampaignMessageComponent } from './campaign-message.component';
import { CampaignOverviewComponent } from './campaign-overview.component';
import { CampaignSettingsComponent } from './campaign-settings.component';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { MANAGERS_ONLY, STATE_VIEW, channelLabel } from './campaign-view';

type Tab = 'apercu' | 'leads' | 'contacts' | 'relance' | 'reglages';
const TABS: Tab[] = ['apercu', 'leads', 'contacts', 'relance', 'reglages'];

/** Fiche d'une campagne : vue d'ensemble, leads, contacts inscrits, puis relance et réglages pour les managers. */
@Component({
  selector: 'app-campaign-detail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DsBadgeComponent, DsButtonComponent, DsSkeletonComponent, DsTabsComponent, PageHeaderComponent,
    CampaignContactsComponent, CampaignLeadsComponent, CampaignMessageComponent, CampaignOverviewComponent, CampaignSettingsComponent,
  ],
  template: `
    <div class="pro-page ds-form-stack">
      @if (campaign(); as c) {
        <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Campagne" [titleAccent]="c.name" [count]="figures(c)">
          @if (canEdit) { <ds-button slot="actions" variant="ghost" (dsClick)="copy(c)">Dupliquer</ds-button> }
        </ds-page-header>
        <div class="cp-meta">
          @if (c.channel) { <ds-badge status="neutral">{{ channelOf(c.channel) }}</ds-badge> }
          @if (dates(c); as d) { <span>{{ d }}</span> }
          <ds-badge [status]="view[c.state].badge">{{ view[c.state].label }}</ds-badge>
        </div>
        <ds-tabs label="Campagne" [tabs]="tabs()" [activeTab]="tab()" (tabChange)="open($event)"></ds-tabs>
        @if (!canEdit && (tab() === 'relance' || tab() === 'reglages')) {
          <div class="cp-note" role="status"><p>{{ managersOnly }}</p><ds-button variant="ghost" size="sm" (dsClick)="open('apercu')">Vue d’ensemble</ds-button></div>
        } @else {
          @switch (tab()) {
            @case ('leads') { <app-campaign-leads [campaignId]="c.id" [manager]="canEdit"></app-campaign-leads> }
            @case ('contacts') { <app-campaign-contacts [campaignId]="c.id" (changed)="enrolled.set($event)"></app-campaign-contacts> }
            @case ('relance') { <app-campaign-message [campaignId]="c.id" [contacts]="enrolled()" (open)="open($event)" (sentOut)="refresh()"></app-campaign-message> }
            @case ('reglages') { <app-campaign-settings [campaign]="c" (saved)="campaign.set($event)"></app-campaign-settings> }
            @default {
              @if (overview(); as o) { <app-campaign-overview [campaign]="c" [overview]="o" [manager]="canEdit" (open)="open($event)"></app-campaign-overview> }
            }
          }
        }
      } @else if (failed()) {
        <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Campagne" titleAccent="introuvable"></ds-page-header>
      } @else {
        <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Votre" titleAccent="campagne"></ds-page-header>
        <div aria-busy="true"><ds-skeleton variant="rect" height="200px"></ds-skeleton><span class="sr-only">Chargement de la campagne</span></div>
      }
    </div>
  `,
  styles: [CAMPAIGN_STYLES, `
    .cp-meta { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); font-size: 13.5px; color: var(--ds-text-muted); }
  `],
})
export class CampaignDetailComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  readonly campaign = signal<Campaign | null>(null);
  readonly overview = signal<CampaignOverview | null>(null);
  /** Nombre de contacts inscrits, tenu à jour par l'onglet des contacts. */
  readonly enrolled = signal(0);
  readonly tab = signal<Tab>('apercu');
  readonly failed = signal(false);
  readonly tabs = computed<DsTab[]>(() => [
    { value: 'apercu', label: 'Vue d’ensemble' },
    { value: 'leads', label: 'Leads', badge: this.campaign()?.leads ?? 0 },
    { value: 'contacts', label: 'Contacts inscrits', badge: this.enrolled() },
    ...(this.canEdit ? [{ value: 'relance', label: 'Relance' }, { value: 'reglages', label: 'Réglages' }] : []),
  ]);
  readonly view = STATE_VIEW;
  readonly managersOnly = MANAGERS_ONLY;
  readonly figures = campaignFigures;
  readonly dates = campaignDates;
  readonly channelOf = channelLabel;
  private id = 0;

  constructor() {
    const destroyed = inject(DestroyRef);
    this.route.paramMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      this.id = Number(p.get('id'));
      this.campaign.set(null);
      this.overview.set(null);
      this.failed.set(false);
      this.refresh();
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      const tab = p.get('onglet') as Tab | null;
      const next = tab && TABS.includes(tab) ? tab : 'apercu';
      // Revenir sur la vue d'ensemble relit les chiffres : un contact a pu être inscrit, une relance envoyée.
      if (next === 'apercu' && this.tab() !== 'apercu' && this.campaign()) this.refresh();
      this.tab.set(next);
    });
  }

  open(tab: string): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: tab === 'apercu' ? null : tab }, queryParamsHandling: 'merge' });
  }

  copy(c: Campaign): void {
    void this.router.navigate(['/pro/campagnes/nouvelle'], { queryParams: { copie: c.id } });
  }

  refresh(): void {
    const id = this.id;
    forkJoin({ campaign: this.api.campaign(id), overview: this.api.campaignOverview(id) }).subscribe({
      next: (r) => {
        if (id !== this.id) return;
        this.campaign.set(r.campaign);
        this.overview.set(r.overview);
        this.enrolled.set(r.overview.contacts);
      },
      error: () => { if (id === this.id && !this.campaign()) this.failed.set(true); },
    });
  }
}
