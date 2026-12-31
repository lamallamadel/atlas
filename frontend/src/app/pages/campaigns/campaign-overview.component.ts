import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, KpiCardComponent } from '../../design-system';
import { Campaign, CampaignOverview } from '../../services/people-api.service';
import { statusBadge } from '../../utils/people-view';
import { CampaignGoalComponent } from './campaign-goal.component';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { NO_LEAD, NO_LEAD_HOW, frDate, plural, projectLabel, sendText, share, SEND_ICON, stepLabel } from './campaign-view';

/** Vue d'ensemble d'une campagne : chiffres clés, ce que ses leads sont devenus, et qui les suit. */
@Component({
  selector: 'app-campaign-overview',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, KpiCardComponent, CampaignGoalComponent],
  template: `
    @if (!campaign().leads && !overview().contacts) {
      @if (manager()) { <app-campaign-goal [campaign]="campaign()"></app-campaign-goal> }
      <ds-empty-state [title]="noLead" [description]="noLeadHow" [icon]="icon" ctaLabel="Inscrire un contact" (ctaClick)="open.emit('contacts')"></ds-empty-state>
    } @else {
      <div class="cp-kpis">
        <ds-kpi-card [value]="campaign().leads" label="Leads"></ds-kpi-card>
        <ds-kpi-card [value]="campaign().qualified" label="Qualifiés" [delta]="share(campaign().qualified, campaign().leads) + ' % des leads'"></ds-kpi-card>
        <ds-kpi-card [value]="campaign().won" label="Gagnés" [delta]="share(campaign().won, campaign().leads) + ' % des leads'"></ds-kpi-card>
        <ds-kpi-card [value]="overview().contacts" [label]="overview().contacts > 1 ? 'Contacts inscrits' : 'Contact inscrit'"></ds-kpi-card>
      </div>
      @if (!manager()) { <p class="cp-hint">Chiffres comptés sur les dossiers que vous voyez.</p> }
      <div class="cp-cols">
        <ds-card [pad]="true">
          <h2 class="cp-title">Ce qu’ils sont devenus</h2>
          @if (steps().length) {
            <ul class="cp-steps" aria-label="Leads par étape">
              @for (s of steps(); track s.key) {
                <li><span>{{ s.label }}</span><span class="cp-bar" aria-hidden="true"><span [class]="s.bar" [style.width.%]="s.width"></span></span><span class="cp-num cp-strong">{{ s.leads }}</span></li>
              }
            </ul>
          } @else { <p class="pro-muted">{{ noLead }}</p> }
        </ds-card>
        <div class="cp-column">
          @if (manager()) {
            <app-campaign-goal [campaign]="campaign()"></app-campaign-goal>
            @if (overview().agents.length) {
              <ds-card [pad]="true">
                <h2 class="cp-title">Par agent</h2>
                <div class="cp-scroll">
                  <table class="cp-table cp-table--flush">
                    <thead><tr><th scope="col">Agent</th><th scope="col" class="cp-num">Leads</th><th scope="col" class="cp-num">Qualifiés</th><th scope="col" class="cp-num">Gagnés</th></tr></thead>
                    <tbody>
                      @for (a of overview().agents; track $index) {
                        <tr><th scope="row"><span class="cp-who">@if (a.name) { <ds-avatar [name]="a.name" size="sm" aria-hidden="true"></ds-avatar> }{{ a.name ?? 'Sans agent' }}</span></th>
                          <td class="cp-num cp-strong">{{ a.leads }}</td><td class="cp-num">{{ a.qualified }}</td><td class="cp-num">{{ a.won }}</td></tr>
                      }
                    </tbody>
                  </table>
                </div>
              </ds-card>
            }
            <ds-card [pad]="true">
              <div class="cp-stack">
                <h2 class="cp-title cp-title--flat">Relance par WhatsApp</h2>
                <p>@if (overview().lastSend; as last) { Dernière relance le {{ day(last.sentAt) }} : {{ sent(last) }}. } @else { Aucune relance envoyée pour cette campagne. }</p>
                <p class="pro-muted">{{ plural(overview().contacts, 'contact inscrit', 'contacts inscrits') }}.</p>
                <div><ds-button variant="ghost" size="sm" prefixIcon="send" (dsClick)="open.emit('relance')">Préparer une relance</ds-button></div>
              </div>
            </ds-card>
          } @else {
            <ds-card [pad]="true">
              <h2 class="cp-title">Derniers leads</h2>
              <ul class="cp-list">
                @for (l of overview().latest; track l.dossierId) {
                  <li><span class="cp-grow"><span class="cp-strong">{{ l.client ?? 'Sans nom' }}</span><span class="pro-muted">{{ project(l.caseType) }}</span></span>
                    <ds-badge [status]="badge(l.statusCode ?? l.status)" size="sm">{{ step(l.statusCode, l.status) }}</ds-badge></li>
                } @empty { <li class="pro-muted">Aucun de vos dossiers ne vient de cette campagne.</li> }
              </ul>
              <div class="cp-more"><ds-button variant="ghost" size="sm" (dsClick)="open.emit('leads')">Tous les leads</ds-button></div>
            </ds-card>
          }
        </div>
      </div>
    }
  `,
  styles: [CAMPAIGN_STYLES, `
    :host { display: grid; gap: 18px; }
    .cp-scroll { overflow-x: auto; }
    .cp-table--flush thead th:first-child, .cp-table--flush tbody th { padding-left: 0; }
    .cp-table--flush thead th:last-child, .cp-table--flush td:last-child { padding-right: 0; }
    .cp-more { margin-top: var(--ds-space-3); }
  `],
})
export class CampaignOverviewComponent {
  readonly campaign = input.required<Campaign>();
  readonly overview = input.required<CampaignOverview>();
  readonly manager = input(false);
  /** Onglet à ouvrir. */
  readonly open = output<string>();
  /** Une barre par étape, à l'échelle de la plus chargée : cuivre pour « Gagné », grise pour « Perdu ». */
  readonly steps = computed(() => {
    const steps = this.overview().steps.filter((s) => s.leads);
    const max = Math.max(1, ...steps.map((s) => s.leads));
    return steps.map((s, i) => ({
      key: s.statusCode ?? `step-${i}`, label: stepLabel(s.statusCode, s.status), leads: s.leads, width: (s.leads / max) * 100,
      bar: /LOST/.test(s.statusCode ?? s.status ?? '') ? 'cp-bar__l' : /WON/.test(s.statusCode ?? s.status ?? '') ? 'cp-bar__w' : 'cp-bar__q',
    }));
  });
  readonly noLead = NO_LEAD;
  readonly noLeadHow = NO_LEAD_HOW;
  readonly icon = SEND_ICON;
  readonly badge = statusBadge;
  readonly step = stepLabel;
  readonly project = projectLabel;
  readonly day = frDate;
  readonly sent = sendText;
  readonly plural = plural;
  readonly share = share;
}
