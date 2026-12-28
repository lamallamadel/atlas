import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { DsCardComponent, DsFilterChipComponent, DsSkeletonComponent } from '../../design-system';
import { AiSettingsApiService, AiUsageRow } from '../../services/ai-settings-api.service';
import { aiFunctionLabel } from '../../utils/ai-view';

/** Appels aux modèles par agence et par fonction (SF-27, A6). Jamais le contenu. */
@Component({
  selector: 'app-ai-usage',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DecimalPipe, DsCardComponent, DsFilterChipComponent, DsSkeletonComponent],
  template: `
    <ds-card [pad]="true">
      <h2 class="t">Usage de l’IA</h2>
      <p class="m">Appels par agence et par fonction. Atlas garde le nom des champs envoyés, jamais leur contenu.</p>
      <div class="f" role="group" aria-label="Période">
        @for (d of periods; track d) { <ds-filter-chip [active]="days() === d" (toggled)="load(d)">{{ d }} jours</ds-filter-chip> }
      </div>
      @if (failed()) {
        <p role="alert">L’usage n’a pas pu être lu.</p>
      } @else if (rows(); as list) {
        @if (list.length) {
          <div class="w" tabindex="0" role="region" aria-label="Usage de l’IA par agence">
            <table>
              <thead><tr><th scope="col">Agence</th><th scope="col">Fonction</th><th scope="col">Fournisseur</th><th scope="col" class="n">Appels</th><th scope="col" class="n">Échecs</th><th scope="col" class="n">Jetons lus</th><th scope="col" class="n">Jetons écrits</th><th scope="col" class="n">Durée moyenne</th></tr></thead>
              <tbody>
                @for (r of list; track r.orgId + r.function + r.provider) {
                  <tr>
                    <th scope="row">{{ r.orgId }}</th><td>{{ label(r.function) }}</td><td>{{ r.provider }}</td>
                    <td class="n">{{ r.calls | number }}</td><td class="n">{{ r.failures | number }}</td>
                    <td class="n">{{ r.tokensIn | number }}</td><td class="n">{{ r.tokensOut | number }}</td><td class="n">{{ r.averageMs / 1000 | number: '1.1-1' }} s</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else { <p class="m">Aucun appel sur cette période.</p> }
      } @else { <ds-skeleton height="96px"></ds-skeleton> }
    </ds-card>
  `,
  styles: [`
    .t { margin: 0 0 var(--ds-space-2); font-size: 1.125rem; font-weight: 600; }
    .m { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); }
    .f { display: flex; gap: var(--ds-space-2); margin-bottom: var(--ds-space-3); }
    .w { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; font-size: 14px; }
    th, td { padding: 8px 12px 8px 0; text-align: left; border-bottom: 1px solid var(--ds-divider); white-space: nowrap; }
    thead th { color: var(--ds-text-muted); font-weight: 600; }
    .n { text-align: right; font-variant-numeric: tabular-nums; }
  `],
})
export class AiUsageComponent implements OnInit {
  private readonly api = inject(AiSettingsApiService);

  readonly periods = [7, 30, 90];
  readonly label = aiFunctionLabel;
  readonly days = signal(30);
  readonly rows = signal<AiUsageRow[] | null>(null);
  readonly failed = signal(false);

  ngOnInit(): void {
    this.load(30);
  }

  load(days: number): void {
    this.days.set(days);
    this.failed.set(false);
    this.api.usage(days).subscribe({ next: (r) => this.rows.set(r), error: () => this.failed.set(true) });
  }
}
