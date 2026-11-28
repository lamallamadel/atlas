import { ChangeDetectionStrategy, Component, Input, OnInit, inject, signal } from '@angular/core';
import { DsBadgeComponent, DsCardComponent, DsSkeletonComponent, DsSwitchComponent, DsToastService } from '../../design-system';
import {
  AgencyPerformance,
  MarketplaceApiService,
  PERFORMANCE_META,
  PerformanceIndicator,
  compareToPeers,
  formatIndicator,
} from '../../services/marketplace-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';

/**
 * Indice de performance de l'agence, vu par elle-même : chaque indicateur mesuré dans Atlas,
 * comparé à la médiane des agences de ses villes, et le choix de le montrer aux propriétaires.
 */
@Component({
  selector: 'app-agency-performance-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsCardComponent, DsSkeletonComponent, DsSwitchComponent],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <div class="pc">
        <div class="pc-head">
          <h2 class="pc-title">Indice de performance</h2>
          @if (perf(); as p) {
            <ds-badge size="sm" [status]="p.published ? 'success' : 'neutral'">{{ p.published ? 'Publié' : 'Privé' }}</ds-badge>
          }
        </div>
        <p class="pc-muted">Mesuré dans Atlas sur {{ perf()?.windowDays ?? 365 }} jours, à partir de vos dossiers et de vos mandats. Personne ne peut le déclarer à votre place.</p>

        @if (perf(); as p) {
          <ul class="pc-list" role="list">
            @for (i of p.indicators; track i.metric) {
              <li class="pc-item">
                <div class="pc-item__main">
                  <span class="pc-label">{{ meta[i.metric].label }}</span>
                  <span class="pc-hint">{{ meta[i.metric].hint }}</span>
                </div>
                <div class="pc-item__value">
                  <span class="pc-value">{{ format(i) }}</span>
                  <span class="pc-sample">
                    @if (i.sample === 0) { pas encore mesuré }
                    @else if (!i.reliable) { {{ i.sample }} mesure{{ i.sample > 1 ? 's' : '' }} : pas encore montré }
                    @else { {{ i.sample }} mesures }
                  </span>
                  @if (peerLabel(i); as peer) {
                    <span class="pc-peer" [class.pc-peer--better]="compare(i) === 'better'" [class.pc-peer--worse]="compare(i) === 'worse'">{{ peer }}</span>
                  }
                </div>
              </li>
            }
          </ul>

          <div class="pc-publish">
            <ds-switch
              label="Montrer mon indice aux propriétaires"
              description="Sur vos propositions et dans les recommandations, uniquement les indicateurs mesurés au moins {{ p.minSample }} fois. Vous pouvez le retirer à tout moment."
              [checked]="p.published"
              [disabled]="!canPublish || busy()"
              (checkedChange)="publish($event)">
            </ds-switch>
            @if (!canPublish) { <p class="pc-muted">Seuls l'administrateur et les managers de l'agence décident de la publication.</p> }
          </div>
        } @else if (failed()) {
          <p class="pc-muted">Indice indisponible pour le moment.</p>
        } @else {
          <ds-skeleton variant="rect" width="100%" height="220px"></ds-skeleton>
        }
      </div>
    </ds-card>
  `,
  styles: [`
    .pc { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .pc-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3); }
    .pc-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .pc-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pc-list { display: flex; flex-direction: column; margin: 0; padding: 0; list-style: none; }
    .pc-item { display: flex; justify-content: space-between; gap: var(--ds-space-4); padding: var(--ds-space-3) 0; border-bottom: 1px solid var(--ds-border); }
    .pc-item:last-child { border-bottom: 0; }
    .pc-item__main { display: flex; flex-direction: column; gap: var(--ds-space-1); min-width: 0; }
    .pc-label { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .pc-hint { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .pc-item__value { display: flex; flex-direction: column; align-items: flex-end; gap: 2px; flex: none; text-align: right; }
    .pc-value { font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-marine); font-variant-numeric: tabular-nums; }
    .pc-sample, .pc-peer { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .pc-peer--better { color: var(--ds-success); font-weight: 600; }
    .pc-peer--worse { color: var(--ds-warning); font-weight: 600; }
    .pc-publish { display: flex; flex-direction: column; gap: var(--ds-space-2); padding-top: var(--ds-space-2); border-top: 1px solid var(--ds-border); }
  `],
})
export class AgencyPerformanceCardComponent implements OnInit {
  private readonly api = inject(MarketplaceApiService);
  private readonly toast = inject(DsToastService);

  @Input() canPublish = false;

  readonly perf = signal<AgencyPerformance | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly meta = PERFORMANCE_META;
  readonly compare = compareToPeers;

  ngOnInit(): void {
    this.api.performance().subscribe({
      next: p => this.perf.set(p),
      error: () => this.failed.set(true),
    });
  }

  format(i: PerformanceIndicator): string {
    return formatIndicator(i.metric, i.value);
  }

  peerLabel(i: PerformanceIndicator): string | null {
    if (i.peerMedian === null) return null;
    return `médiane de vos villes : ${formatIndicator(i.metric, i.peerMedian)}`;
  }

  publish(published: boolean): void {
    this.busy.set(true);
    this.api.publishPerformance(published).subscribe({
      next: p => {
        this.busy.set(false);
        this.perf.set(p);
        this.toast.success(published ? 'Indice montré aux propriétaires' : 'Indice redevenu privé');
      },
      error: err => {
        this.busy.set(false);
        this.toast.error(serverMessage(err, 'Le réglage n’a pas été enregistré'));
      },
    });
  }
}
