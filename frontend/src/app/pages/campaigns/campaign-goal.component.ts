import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DsBadgeComponent, DsCardComponent, DsFactDirective, DsFactListComponent, DsGaugeComponent } from '../../design-system';
import { Campaign } from '../../services/people-api.service';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { cost, goalDone, goalText, mad, share } from './campaign-view';

/**
 * Objectif et budget d'une campagne. Ils se lisent sur tous les dossiers de la campagne : seuls
 * les managers et l'administrateur les voient.
 */
@Component({
  selector: 'app-campaign-goal',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsCardComponent, DsFactDirective, DsFactListComponent, DsGaugeComponent],
  template: `
    @if (goal() || campaign().budget) {
      <ds-card [pad]="true">
        <div class="cp-stack">
          <h2 class="cp-title cp-title--flat">{{ goal() && campaign().budget ? 'Objectif et budget' : goal() ? 'Objectif' : 'Budget' }}</h2>
          @if (goal(); as g) {
            <ds-gauge [label]="'Objectif : ' + g.text" [value]="g.done + ' sur ' + g.target + ' · ' + g.percent + ' %'" [percent]="g.percent" [variant]="g.reached ? 'success' : 'primary'" [hint]="g.hint"></ds-gauge>
            @if (g.reached) { <div><ds-badge status="success" size="sm">Objectif atteint</ds-badge></div> }
          }
          @if (campaign().budget; as b) {
            <ds-fact-list>
              <ng-template dsFact="Budget">{{ mad(b) }}</ng-template>
              <ng-template dsFact="Coût par lead">{{ cost(b, campaign().leads) }}</ng-template>
              <ng-template dsFact="Coût par lead gagné">{{ cost(b, campaign().won) }}</ng-template>
            </ds-fact-list>
          }
        </div>
      </ds-card>
    }
  `,
  styles: [CAMPAIGN_STYLES],
})
export class CampaignGoalComponent {
  readonly campaign = input.required<Campaign>();
  readonly goal = computed(() => {
    const c = this.campaign();
    if (!c.goalMetric || !c.goalTarget) return null;
    const done = goalDone(c, c.goalMetric), reached = done >= c.goalTarget;
    return {
      text: goalText(c.goalMetric, c.goalTarget), done, target: c.goalTarget, percent: share(done, c.goalTarget), reached,
      hint: reached ? null : c.state === 'ENDED' ? 'Campagne terminée sans atteindre l’objectif.' : `Il en manque ${c.goalTarget - done}.`,
    };
  });
  readonly mad = mad;
  readonly cost = cost;
}
