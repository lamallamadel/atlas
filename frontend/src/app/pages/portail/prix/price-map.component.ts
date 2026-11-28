import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { DsSelectComponent, DsSkeletonComponent } from '../../../design-system';
import type { DsSelectOption } from '../../../design-system';
import { PortailService, PriceMap, PriceStats } from '../../../services/portail.service';

/**
 * Échelle commune des fourchettes : du plus bas 1er quartile au plus haut 3e quartile, avec une
 * marge de 5 %. Une fourchette est une position, pas une longueur : l'échelle n'a pas à partir de 0.
 */
export function priceScale(rows: PriceStats[]): { lo: number; hi: number } {
  if (!rows.length) return { lo: 0, hi: 1 };
  const lo = Math.min(...rows.map(r => r.q1));
  const hi = Math.max(...rows.map(r => r.q3));
  const pad = Math.max((hi - lo) * 0.05, hi * 0.02, 1);
  return { lo: Math.max(0, lo - pad), hi: hi + pad };
}


/**
 * Carte des prix du portail : prix affichés au m², ville par ville, quartier par quartier, à
 * la vente ou à la location, pour un type de bien. Chaque ligne donne la médiane, la fourchette
 * des prix du milieu du marché (1er au 3e quartile) et le nombre d'annonces ; un quartier n'est
 * montré qu'à partir de quelques annonces.
 */
@Component({
  selector: 'app-price-map',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe, FormsModule, RouterLink, DsSelectComponent, DsSkeletonComponent],
  template: `
    <div class="pm-page">
      <header class="pm-head">
        <p class="pm-eyebrow">{{ 'Repères de marché' | t }}</p>
        <h1 class="pm-title">{{ 'Prix affichés au m²' | t }}</h1>
        <p class="pm-lead">{{ 'Calculés sur les annonces publiées dans Atlas, toutes agences et particuliers confondus. Ce sont des prix demandés, pas des prix de vente : les transactions se concluent souvent en dessous.' | t }}</p>
      </header>

      @if (map(); as m) {
        <div class="pm-filters">
          <ds-select [label]="'Ville' | t" name="city" [options]="cityOptions()" [ngModel]="m.city" (valueChange)="go({ ville: $event })"></ds-select>
          <ds-select [label]="'Type de bien' | t" name="category" [options]="categoryOptions()" [ngModel]="m.category ?? ''" (valueChange)="go({ type: $event })"></ds-select>
          <ds-select [label]="'Transaction' | t" name="tx" [options]="txOptions" [ngModel]="tx()" (valueChange)="setTx($event)"></ds-select>
        </div>

        @if (side().city; as c) {
          <div class="pm-hero">
            <div>
              <p class="pm-hero__value">{{ money(c.median) }}<span class="pm-hero__unit"> {{ 'MAD/m²' | t }}{{ tx() === 'location' ? (' par mois' | t) : '' }}</span></p>
              <p class="pm-hero__label">{{ 'Prix médian à {city} · {type} · {n} annonces' | t: { city: (m.city! | t), type: (m.category ?? 'tous types') | t, n: c.sample } }}</p>
            </div>
            <p class="pm-hero__range">{{ 'La moitié des annonces entre {q1} et {q3} MAD/m²' | t: { q1: money(c.q1), q3: money(c.q3) } }}</p>
          </div>
        }

        @if (side().districts.length) {
          <div class="pm-table-wrap">
            <table class="pm-table">
              <caption class="pm-caption">{{ 'Prix affichés au m² par quartier, {city}, {tx}' | t: { city: (m.city! | t), tx: (tx() === 'location' ? 'location (par mois)' : 'vente') | t } }}</caption>
              <thead>
                <tr><th scope="col">{{ 'Quartier' | t }}</th><th scope="col" class="pm-num">{{ 'Médiane' | t }}</th><th scope="col" class="pm-bar-col">{{ 'Fourchette (1er – 3e quartile)' | t }}<span class="pm-scale">{{ 'échelle {scale}' | t: { scale: scaleLabel() } }}</span></th><th scope="col" class="pm-num">{{ 'Annonces' | t }}</th><th scope="col"><span class="pm-sr">{{ 'Lien' | t }}</span></th></tr>
              </thead>
              <tbody>
                @for (d of rows(); track d.area) {
                  <tr [class.pm-row--city]="d.area === m.city">
                    <th scope="row" class="pm-area">{{ d.area === m.city ? ('Toute la ville' | t) : d.area }}</th>
                    <td class="pm-num pm-strong">{{ money(d.median) }}</td>
                    <td class="pm-bar-col">
                      <div class="pm-bar" aria-hidden="true" [attr.title]="money(d.q1) + ' – ' + money(d.q3) + ' MAD/m², médiane ' + money(d.median)">
                        <span class="pm-bar__band" [style.inset-inline-start.%]="pct(d.q1)" [style.width.%]="pct(d.q3) - pct(d.q1)"></span>
                        <span class="pm-bar__median" [style.inset-inline-start.%]="pct(d.median)"></span>
                      </div>
                      <span class="pm-range">{{ money(d.q1) }} – {{ money(d.q3) }}</span>
                    </td>
                    <td class="pm-num">{{ d.sample }}</td>
                    <td><a class="pm-link" [routerLink]="'/recherche'" [queryParams]="{ ville: m.city, quartier: d.area === m.city ? '' : d.area, tx: tx(), categorie: m.category ?? '' }" [attr.aria-label]="'Voir les annonces à {area}' | t: { area: d.area }">{{ 'Annonces' | t }}</a></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else {
          <p class="pm-empty">{{ "Pas encore assez d'annonces pour ce type de bien à {city} : un quartier apparaît à partir de {n} annonces." | t: { city: (m.city! | t), n: m.minSample } }}</p>
        }
        <p class="pm-note">{{ "Méthode : prix demandé divisé par la surface, une annonce par bien même s'il est publié par plusieurs agences, quartier de la fiche du bien. Quartiers affichés à partir de {n} annonces. Mis à jour à chaque visite." | t: { n: m.minSample } }}</p>
      } @else if (failed()) {
        <p class="pm-empty" role="alert">{{ 'Les prix ne sont pas disponibles pour le moment. Réessayez dans un instant.' | t }}</p>
      } @else {
        <ds-skeleton variant="rect" width="100%" height="360px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .pm-page { max-width: 1040px; margin: 0 auto; padding: var(--ds-space-12) var(--ds-space-6); display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .pm-eyebrow { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-primary); }
    .pm-title { margin: var(--ds-space-1) 0 var(--ds-space-2); font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); }
    .pm-lead { margin: 0; max-width: 720px; color: var(--ds-text-muted); }
    .pm-filters { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-4); }
    .pm-hero { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: flex-end; gap: var(--ds-space-4); padding: var(--ds-space-5); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .pm-scale { display: block; font-weight: 400; color: var(--ds-text-muted); }
    .pm-hero__value { margin: 0; line-height: 1; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); font-variant-numeric: tabular-nums; }
    .pm-hero__unit { font-family: var(--ds-font-body); font-size: var(--ds-text-base); color: var(--ds-text-muted); }
    .pm-hero__label, .pm-hero__range { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pm-table-wrap { overflow-x: auto; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .pm-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .pm-caption { padding: var(--ds-space-3) var(--ds-space-4); text-align: left; font-weight: 600; color: var(--ds-text); }
    .pm-table th, .pm-table td { padding: var(--ds-space-3) var(--ds-space-4); border-top: 1px solid var(--ds-border); text-align: left; vertical-align: middle; }
    .pm-table thead th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); }
    .pm-area { font-weight: 600; color: var(--ds-text); }
    .pm-row--city { background: var(--ds-bg); }
    .pm-row--city .pm-area { font-weight: 400; font-style: italic; }
    .pm-num { text-align: right !important; font-variant-numeric: tabular-nums; color: var(--ds-text); }
    .pm-strong { font-weight: 700; color: var(--ds-marine); }
    .pm-bar-col { min-width: 240px; }
    .pm-bar { position: relative; height: 12px; border-radius: 6px; background: var(--ds-surface-2, var(--ds-bg)); }
    .pm-bar__band { position: absolute; top: 0; bottom: 0; border-radius: 6px; background: var(--ds-marine); opacity: 0.25; }
    .pm-bar__median { position: absolute; top: -3px; bottom: -3px; width: 3px; margin-inline-start: -1.5px; border-radius: 2px; background: var(--ds-marine); }
    .pm-range { display: block; margin-top: var(--ds-space-1); font-size: var(--ds-text-xs); color: var(--ds-text-muted); font-variant-numeric: tabular-nums; }
    .pm-link { min-height: 0; padding: 0; font-weight: 600; color: var(--ds-marine); }
    .pm-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .pm-empty, .pm-note { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pm-note { font-size: var(--ds-text-xs); }
  `],
})
export class PriceMapComponent implements OnInit {
  private readonly portail = inject(PortailService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly map = signal<PriceMap | null>(null);
  readonly failed = signal(false);
  readonly tx = signal<'vente' | 'location'>('vente');
  readonly side = computed(() => {
    const m = this.map();
    return (this.tx() === 'location' ? m?.rent : m?.sale) ?? { city: null, districts: [] };
  });
  /** Toute la ville en tête, comme repère, puis les quartiers du plus cher au moins cher. */
  readonly rows = computed(() => [...(this.side().city ? [this.side().city!] : []), ...this.side().districts]);
  private readonly scale = computed(() => priceScale([...this.side().districts, ...(this.side().city ? [this.side().city!] : [])]));
  private readonly i18n = inject(PortalI18nService);
  readonly cityOptions = computed<DsSelectOption[]>(() => (this.map()?.cities ?? []).map(c => ({ value: c, label: this.i18n.t(c) })));
  readonly categoryOptions = computed<DsSelectOption[]>(() => [
    { value: '', label: this.i18n.t('Tous les types') },
    ...(this.map()?.categories ?? []).map(c => ({ value: c, label: this.i18n.t(c) })),
  ]);
  readonly txOptions: DsSelectOption[] = [{ value: 'vente', label: this.i18n.t('Vente') }, { value: 'location', label: this.i18n.t('Location') }];

  ngOnInit(): void {
    this.route.queryParamMap.subscribe(q => {
      this.tx.set(q.get('tx') === 'location' ? 'location' : 'vente');
      this.portail.priceMap(q.get('ville'), q.get('type')).subscribe({ next: m => { this.failed.set(false); this.map.set(m); }, error: () => this.failed.set(true) });
    });
  }

  go(change: { ville?: string; type?: string }): void {
    const m = this.map();
    const ville = change.ville ?? m?.city ?? null;
    // Changer de ville garde le type de bien s'il y est publié ; « Tous les types » s'écrit « tous ».
    const type = change.type !== undefined ? (change.type || 'tous') : (m?.category ?? 'tous');
    this.router.navigate([], { relativeTo: this.route, queryParams: { ville, type, tx: this.tx() } });
  }

  setTx(tx: string): void {
    this.router.navigate([], { relativeTo: this.route, queryParams: { tx }, queryParamsHandling: 'merge' });
  }

  pct(v: number): number {
    const { lo, hi } = this.scale();
    return Math.max(0, Math.min(100, ((v - lo) / (hi - lo)) * 100));
  }

  /** Bornes de l'échelle, affichées dans l'en-tête de colonne. */
  scaleLabel(): string {
    const { lo, hi } = this.scale();
    // En arabe, la lecture va de droite à gauche : la flèche aussi.
    return `${this.money(lo)} ${this.i18n.isArabic() ? '←' : '→'} ${this.money(hi)} ${this.i18n.t('MAD/m²')}`;
  }

  money(v: number): string {
    return this.i18n.num(v);
  }
}
