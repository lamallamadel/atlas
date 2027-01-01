import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent, DsBadgeStatus, DsButtonComponent, DsCardComponent, DsDialogService, DsIconComponent, DsInputComponent,
  DsSelectComponent, DsSelectOption, DsSkeletonComponent, DsToastService,
} from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { ValuationPdfDialogComponent, ValuationPdfDialogData } from '../../components/valuation-pdf-dialog.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { FeatureService } from '../../services/feature.service';
import { AgencyRequest } from '../../services/marketplace-api.service';
import {
  Valuation, ValuationApiService, ValuationDefaults, ValuationFloorBand, ValuationReliability, ValuationRequest, ValuationScope,
  VALUATION_FEATURE,
} from '../../services/valuation-api.service';
import { CONDITION_OPTIONS, categoryCode, categoryLabel } from '../../utils/annonce-referentials';
import {
  VALUATION_DISPLAYED_PRICES, VALUATION_FLOOR_LABELS, VALUATION_RELIABILITY_LABELS,
} from '../../utils/valuation-pdf';

const RELIABILITY_STATUS: Record<ValuationReliability, DsBadgeStatus> = { GOOD: 'success', MEDIUM: 'warning', LOW: 'error' };
const NOT_GIVEN = 'Non précisé';

const amount = (v: number | null | undefined): string =>
  v === null || v === undefined ? '' : new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(v);

/** La fourchette qu'un agent reprend dans sa proposition. */
export interface TakenRange {
  valuationId: number;
  low: number;
  high: number;
}

/**
 * Bloc « Estimation » d'une demande de mandat (SF-33, lot 4.3, EX-AGT-091 et 092). Le bien vient de
 * la demande ; l'agent saisit l'étage et l'état, Atlas calcule la fourchette sur les annonces
 * comparables. « Reprendre la fourchette » remplit les deux montants de la proposition : rien ne part
 * vers le propriétaire avant « Envoyer la proposition ». Module fermé, niveau qui ne l'inclut pas, ou
 * agent éteint sans estimation déjà faite : le bloc n'est pas montré. Agent éteint après usage : la
 * dernière estimation reste lisible et peut encore être reprise.
 */
@Component({
  selector: 'app-marketplace-valuation',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent, DsSelectComponent,
    DsSkeletonComponent, WriteActionDirective,
  ],
  template: `
    @if (state() === 'loading') {
      <ds-card [pad]="true" elevation="xs" aria-busy="true"><ds-skeleton variant="rect" height="160px"></ds-skeleton></ds-card>
    } @else if (state() === 'ready') {
      <ds-card [pad]="true" elevation="xs">
        <section class="mk-box" aria-labelledby="mk-valuation">
          <div class="mk-line">
            <h2 class="mk-title" id="mk-valuation">Estimation</h2>
            @if (reliability(); as rel) { <ds-badge size="sm" [status]="rel.status">{{ rel.label }}</ds-badge> }
          </div>
          @if (!running()) {
            <p class="mk-note"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span><strong>Estimation du bien est éteint pour votre agence.</strong> Les estimations déjà faites restent lisibles.</span></p>
          }
          <dl class="mk-facts">
            <dt>Bien</dt><dd>{{ property() }}</dd>
            <dt>Lieu</dt><dd>{{ place() }}</dd>
          </dl>
          @if (running()) {
            <form class="mk-form" aria-label="Estimer le bien de cette demande" (ngSubmit)="estimate()" novalidate>
              @if (needsDistrict() || needsSurface()) {
                <div class="mk-two">
                  @if (needsDistrict()) { <ds-input label="Quartier" name="va-district" [(ngModel)]="district" [disabled]="busy()"></ds-input> }
                  @if (needsSurface()) { <ds-input label="Surface, en m²" name="va-surface" type="number" [(ngModel)]="surface" [disabled]="busy()" [error]="surfaceError()"></ds-input> }
                </div>
              }
              <div class="mk-two">
                <ds-select label="Étage" name="va-floor" [options]="floors" [(ngModel)]="floorBand" [disabled]="busy()"></ds-select>
                <ds-select label="État" name="va-condition" [options]="conditions" [(ngModel)]="condition" [disabled]="busy()"></ds-select>
              </div>
              <p class="mk-muted">Le type, la transaction, la ville{{ needsDistrict() ? '' : ', le quartier' }}{{ needsSurface() ? '' : ' et la surface' }} viennent de la demande du propriétaire.</p>
              <div class="mk-actions">
                <ds-button appWriteAction variant="marine" nativeType="submit" [loading]="busy()">{{ shown() ? 'Estimer à nouveau' : 'Estimer ce bien' }}</ds-button>
              </div>
            </form>
          }
          <div class="mk-box" aria-live="polite">
            @if (shown(); as v) {
              @if (v.median !== null && v.median !== undefined) {
                <h3 class="mk-sub" id="mk-valuation-range">{{ v.transaction === 'RENT' ? 'Fourchette de loyer' : 'Fourchette de prix' }}, en {{ v.currency }}</h3>
                <ul class="mk-figures" aria-labelledby="mk-valuation-range">
                  <li><strong>{{ nb(v.low) }}</strong>Basse</li>
                  <li><strong>{{ nb(v.median) }}</strong>Médiane</li>
                  <li><strong>{{ nb(v.high) }}</strong>Haute</li>
                </ul>
                <p class="mk-muted">{{ basis(v) }}</p>
                <p class="mk-note"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span><strong>{{ mention }}</strong> Le propriétaire ne lit rien de cette estimation tant que vous n’avez pas envoyé votre proposition.</span></p>
                <div class="mk-actions">
                  <ds-button appWriteAction variant="marine" prefixIcon="chevron-down" (dsClick)="take(v)">Reprendre la fourchette</ds-button>
                  @if (running()) {
                    <ds-button appWriteAction variant="ghost" prefixIcon="file-pdf" [loading]="opening()" (dsClick)="openPdf(v)">Aperçu de l’avis de valeur en PDF</ds-button>
                  }
                </div>
                @if (taken()) { <p class="mk-muted" role="status">Fourchette reprise dans votre proposition. Vous pouvez encore changer les montants.</p> }
              } @else {
                <p><strong>Pas assez d’annonces comparables pour donner un chiffre.</strong></p>
                <p class="mk-muted">{{ insufficient(v) }}</p>
                @if (running() && v.scope === 'DISTRICT') {
                  <div class="mk-actions">
                    <ds-button appWriteAction variant="marine" [loading]="busy()" (dsClick)="estimate('CITY')">Élargir à la ville</ds-button>
                  </div>
                }
              }
            }
          </div>
        </section>
      </ds-card>
    }
  `,
  styleUrls: ['./marketplace-panels.scss'],
})
export class MarketplaceValuationComponent {
  readonly request = input.required<AgencyRequest>();
  /** L'agent reprend la fourchette dans sa proposition. */
  readonly rangeTaken = output<TakenRange>();

  private readonly api = inject(ValuationApiService);
  private readonly features = inject(FeatureService);
  private readonly toast = inject(DsToastService);
  private readonly dialog = inject(DsDialogService);

  readonly mention = VALUATION_DISPLAYED_PRICES;

  /** `hidden` : module fermé, niveau qui ne l'inclut pas, agent éteint sans estimation, demande non rendue. */
  readonly state = signal<'loading' | 'ready' | 'hidden'>('loading');
  readonly running = signal(true);
  readonly busy = signal(false);
  readonly opening = signal(false);
  readonly taken = signal(false);
  readonly shown = signal<Valuation | null>(null);
  readonly defaults = signal<ValuationDefaults>({});
  readonly surfaceError = signal<string | null>(null);

  district = '';
  surface: number | string | null = null;
  floorBand: ValuationFloorBand | '' = '';
  condition = '';

  readonly floors: DsSelectOption[] = [
    { value: '', label: NOT_GIVEN },
    ...(Object.keys(VALUATION_FLOOR_LABELS) as ValuationFloorBand[]).map(value => ({ value, label: VALUATION_FLOOR_LABELS[value] })),
  ];
  readonly conditions: DsSelectOption[] = [{ value: '', label: NOT_GIVEN }, ...CONDITION_OPTIONS];

  readonly needsDistrict = computed(() => !this.defaults().district);
  readonly needsSurface = computed(() => !this.defaults().surface);
  readonly property = computed(() => {
    const d = this.defaults();
    const type = categoryLabel(categoryCode(d.category)) || d.category || 'Bien';
    const surface = d.surface ? `${amount(d.surface)} m²` : null;
    return [type, d.transaction === 'RENT' ? 'à louer' : 'à vendre', surface].filter(Boolean).join(' · ');
  });
  readonly place = computed(() => [this.defaults().district, this.defaults().city].filter(Boolean).join(', '));
  readonly reliability = computed(() => {
    const r = this.shown()?.reliability;
    return r ? { label: VALUATION_RELIABILITY_LABELS[r], status: RELIABILITY_STATUS[r] } : null;
  });

  constructor() {
    const id = computed(() => this.request().id);
    effect(() => {
      const requestId = id();
      untracked(() => this.load(requestId));
    });
  }

  private load(requestId: number): void {
    this.shown.set(null);
    this.taken.set(false);
    this.surfaceError.set(null);
    if (!this.features.isEnabled(VALUATION_FEATURE)) {
      this.state.set('hidden');
      return;
    }
    this.state.set('loading');
    this.api.requestPage(requestId).subscribe({
      next: page => {
        if (this.request().id !== requestId) return;
        // Agent éteint et rien d'estimé : le bloc n'a rien à montrer.
        if (!page.running && !page.latest) {
          this.state.set('hidden');
          return;
        }
        const d = page.defaults ?? {};
        this.defaults.set(d);
        this.running.set(page.running);
        this.shown.set(page.latest ?? null);
        this.district = page.latest?.district ?? '';
        this.surface = d.surface ?? page.latest?.surface ?? null;
        this.floorBand = page.latest?.floorBand ?? '';
        this.condition = page.latest?.condition ?? '';
        this.state.set('ready');
      },
      // Refusé (niveau, module, rôle) ou en panne : la proposition se rédige sans le bloc.
      error: () => { if (this.request().id === requestId) this.state.set('hidden'); },
    });
  }

  estimate(scope?: ValuationScope): void {
    if (this.busy()) return;
    const body: ValuationRequest = { floorBand: this.floorBand, condition: this.condition };
    if (this.needsSurface()) {
      const surface = Number(this.surface);
      this.surfaceError.set(this.surface === null || this.surface === '' || !(surface > 0) ? 'Indiquez la surface pour estimer ce bien.' : null);
      if (this.surfaceError()) return;
      body.surface = surface;
    }
    if (this.needsDistrict()) body.district = this.district.trim();
    if (scope) body.scope = scope;
    const requestId = this.request().id;
    this.busy.set(true);
    this.api.estimateRequest(requestId, body).subscribe({
      next: v => {
        this.busy.set(false);
        if (this.request().id !== requestId) return;
        this.shown.set(v);
        this.taken.set(false);
        if (v.median === null || v.median === undefined) this.toast.info('Pas assez d’annonces comparables pour donner un chiffre.');
        else this.toast.success('Estimation calculée. Le propriétaire n’en lit rien tant que la proposition n’est pas envoyée.');
      },
      error: err => {
        this.busy.set(false);
        this.toast.error(serverMessage(err, 'L’estimation n’a pas pu être calculée.'));
        if (err?.status === 409 || err?.status === 404) this.load(requestId);
      },
    });
  }

  take(v: Valuation): void {
    if (v.low === null || v.low === undefined || v.high === null || v.high === undefined) return;
    this.taken.set(true);
    this.rangeTaken.emit({ valuationId: v.id, low: v.low, high: v.high });
  }

  /** Ouvre l'aperçu de l'avis de valeur : un document que l'agence remet elle-même. */
  openPdf(v: Valuation): void {
    if (this.opening()) return;
    this.opening.set(true);
    this.api.pdfContent(v.id).subscribe({
      next: content => {
        this.opening.set(false);
        this.dialog.open<boolean, ValuationPdfDialogData>(ValuationPdfDialogComponent, { data: { content }, width: '720px' });
      },
      error: err => {
        this.opening.set(false);
        this.toast.error(serverMessage(err, 'L’avis de valeur n’a pas pu être préparé.'));
      },
    });
  }

  nb(v: number | null | undefined): string {
    return amount(v);
  }

  private zone(v: Valuation): string {
    return v.scope === 'CITY' || !v.district ? `la ville de ${v.city}` : `le quartier ${v.district}`;
  }

  basis(v: Valuation): string {
    return `${v.comparablesCount} annonces comparables dans ${this.zone(v)} · règles version ${v.rulesVersion}`;
  }

  insufficient(v: Valuation): string {
    const found = v.comparablesCount === 0 ? 'Aucune annonce comparable' : v.comparablesCount === 1 ? 'Une annonce comparable' : 'Deux annonces comparables';
    return `${found} dans ${this.zone(v)}. Il en faut au moins trois : saisissez vous-même les deux montants de votre proposition, ou élargissez la zone.`;
  }
}
