import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent,
  DsBadgeStatus,
  DsButtonComponent,
  DsCardComponent,
  DsDialogService,
  DsEmptyStateComponent,
  DsInputComponent,
  DsSelectComponent,
  DsSelectOption,
  DsSkeletonComponent,
  DsToastService,
} from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import {
  Valuation,
  ValuationApiService,
  ValuationCorrection,
  ValuationFloorBand,
  ValuationPitchRejection,
  ValuationReliability,
  ValuationRequest,
  ValuationScope,
  ValuationTransaction,
} from '../services/valuation-api.service';
import { CATEGORY_OPTIONS, CONDITION_OPTIONS, categoryCode, categoryLabel, conditionLabel } from '../utils/annonce-referentials';
import {
  VALUATION_DISPLAYED_PRICES,
  VALUATION_FLOOR_LABELS as FLOOR_LABELS,
  VALUATION_RELIABILITY_LABELS,
  valuationReliabilityNote,
} from '../utils/valuation-pdf';
import { serverMessage } from './annonce-publication-panel.component';
import { ValuationPdfDialogComponent, ValuationPdfDialogData } from './valuation-pdf-dialog.component';

const RELIABILITY_STATUS: Record<ValuationReliability, DsBadgeStatus> = { GOOD: 'success', MEDIUM: 'warning', LOW: 'error' };

/** Ce que le texte de l'IA contenait, pour dire pourquoi il a été écarté (EX-AGT-087). */
const REJECTIONS: Record<ValuationPitchRejection, string> = {
  AMOUNT: 'il citait un montant absent du calcul',
  ADVERTISER: 'il citait un autre annonceur',
  CONTACT: 'il contenait un lien, une adresse ou un numéro de téléphone',
  LENGTH: 'il était trop long',
};

const NOT_GIVEN = 'Non précisé';

const amount = (v: number | null | undefined): string =>
  v === null || v === undefined ? '' : new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(v);

/** « −5 % », « +1,5 % » ; zéro se dit « aucune correction ». */
export function valuationPercent(percent: number): string {
  if (!percent) return 'aucune correction';
  const value = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 }).format(Math.abs(percent));
  return `${percent > 0 ? '+' : '−'} ${value} %`;
}

/**
 * Onglet « Estimation » de la fiche d'annonce (SF-33, lot 4). L'agent confirme le bien, Atlas calcule
 * une fourchette à partir des annonces comparables. Sous trois comparables, aucun chiffre : l'agent
 * peut élargir à la ville. D'une annonce d'un autre annonceur, l'écran ne montre que le quartier, la
 * surface et le prix au m². Avec un chiffre, l'estimation porte un argumentaire : le texte d'Atlas,
 * ou celui d'un modèle quand il ne cite rien d'autre que le calcul. L'avis de valeur se télécharge
 * en PDF, aux couleurs de l'agence.
 */
@Component({
  selector: 'app-annonce-valuation-panel',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent,
    DsInputComponent, DsSelectComponent, DsSkeletonComponent, WriteActionDirective,
  ],
  template: `
    @if (loading()) {
      <ds-card [pad]="true" elevation="xs" aria-busy="true"><ds-skeleton variant="rect" height="220px"></ds-skeleton></ds-card>
    } @else if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <p class="va-note" role="alert">L’estimation n’a pas pu être chargée.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
      </ds-card>
    } @else if (!readable()) {
      <ds-card [pad]="true" elevation="xs">
        <p class="va-note">L’estimation de cette annonce est visible par son agent, un manager ou l’administrateur.</p>
      </ds-card>
    } @else {
      @if (!running()) {
        <p class="va-note va-note--off"><strong>Estimation du bien est éteint pour votre agence.</strong> Les estimations déjà faites restent lisibles.</p>
      }
      <div class="va-cols">
        <div class="va-col">
          @if (running()) {
            <ds-card [pad]="true" elevation="xs">
              <form class="va-form" aria-labelledby="va-form-title" (ngSubmit)="estimate()" novalidate>
                <h2 class="va-title" id="va-form-title">Le bien</h2>
                <div class="va-grid va-grid--2">
                  <ds-select label="Type" name="category" [options]="categories" [(ngModel)]="category" [disabled]="busy()"></ds-select>
                  <ds-select label="Transaction" name="transaction" [options]="transactions" [(ngModel)]="transaction" [disabled]="busy()"></ds-select>
                </div>
                <div class="va-grid va-grid--2">
                  <ds-input label="Ville" name="city" [(ngModel)]="city" [disabled]="busy()" [error]="cityError()"></ds-input>
                  <ds-input label="Quartier" name="district" [(ngModel)]="district" [disabled]="busy()"></ds-input>
                </div>
                <div class="va-grid va-grid--2">
                  <ds-input label="Surface, en m²" name="surface" type="number" [(ngModel)]="surface" [disabled]="busy()" [error]="surfaceError()"></ds-input>
                  <ds-select label="État" name="condition" [options]="conditions" [(ngModel)]="condition" [disabled]="busy()"></ds-select>
                </div>
                <ds-select label="Étage" name="floorBand" [options]="floors" [(ngModel)]="floorBand" [disabled]="busy()"></ds-select>
                <p class="va-muted">Ces valeurs viennent de l’annonce. Les changer ici ne modifie pas l’annonce.</p>
                <div class="va-actions">
                  <ds-button appWriteAction variant="marine" size="md" nativeType="submit" [loading]="busy()">Estimer ce bien</ds-button>
                </div>
              </form>
            </ds-card>
          }
          @if (shown(); as v) {
            @if (v.comparables.length) {
              <ds-card elevation="xs">
                <section aria-labelledby="va-comps">
                  <div class="va-head">
                    <h2 class="va-title" id="va-comps">Annonces comparables <span class="va-muted">({{ v.comparablesCount }})</span></h2>
                    <p class="va-muted">{{ comparablesNote(v) }} Pour une annonce d’un autre annonceur, Atlas ne montre que le quartier, la surface et le prix au m².</p>
                  </div>
                  <div class="va-table-wrap">
                    <table class="va-table">
                      <caption class="sr-only">Annonces comparables</caption>
                      <thead><tr>
                        <th scope="col">Quartier</th><th scope="col" class="va-num">Surface</th>
                        <th scope="col" class="va-num">Prix au m²</th><th scope="col">Annonceur</th>
                      </tr></thead>
                      <tbody>
                        @for (c of v.comparables; track $index) {
                          <tr>
                            <td>{{ c.district || '—' }}</td>
                            <td class="va-num">{{ nb(c.surface) }} m²</td>
                            <td class="va-num">{{ money(c.pricePerM2, v) }}</td>
                            <td>
                              @if (c.own && c.annonceId) {
                                <a class="va-link" [routerLink]="['/pro/annonces', c.annonceId]" [attr.aria-label]="'Votre agence : ' + (c.title || 'annonce ' + c.annonceId)">Votre agence</a>
                              } @else if (c.own) { Votre agence }
                              @else { <span class="va-muted">Autre annonceur</span> }
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  </div>
                </section>
              </ds-card>
            }
          }
        </div>
        <div class="va-col" aria-live="polite">
          @if (shown(); as v) {
            @if (v.median !== null && v.median !== undefined) {
              <ds-card [pad]="true" elevation="xs">
                <section class="va-result" aria-labelledby="va-result">
                  <div class="va-result__top">
                    <h2 class="va-title" id="va-result">{{ running() ? 'Estimation' : 'Dernière estimation' }}</h2>
                    @if (reliability(v); as r) {
                      <span class="va-rel">
                        <ds-badge [status]="r.status" size="sm">{{ r.label }}</ds-badge>
                        <span class="va-muted">{{ reliabilityNote(v) }}</span>
                      </span>
                    }
                  </div>
                  <div>
                    <p class="va-eyebrow" id="va-range">{{ v.transaction === 'RENT' ? 'Fourchette de loyer' : 'Fourchette de prix' }}, en {{ v.currency }}</p>
                    <dl class="va-range" aria-labelledby="va-range">
                      <div><dd>{{ nb(v.low) }}</dd><dt>Basse</dt></div>
                      <div class="va-range__mid"><dd>{{ nb(v.median) }}</dd><dt>Médiane</dt></div>
                      <div><dd>{{ nb(v.high) }}</dd><dt>Haute</dt></div>
                    </dl>
                  </div>
                  <p class="va-m2"><strong>{{ money(v.pricePerM2, v) }} par m²</strong></p>
                  <p class="va-note va-note--off"><strong>{{ mention }}</strong></p>
                  <div>
                    <h3 class="va-subtitle">Corrections appliquées</h3>
                    <dl class="va-facts">
                      @for (c of v.corrections; track c.code) {
                        <div><dt>{{ correctionLabel(c) }}</dt><dd>{{ correctionText(c, v) }}</dd></div>
                      }
                    </dl>
                  </div>
                  <p class="va-muted">{{ keptNote(v) }} · calcul du {{ v.createdAt | date: 'dd/MM/yyyy à HH:mm' }}@if (v.createdByName) { par {{ v.createdByName }} }. Relue plus tard, l’estimation reste identique, même si une annonce comparable est retirée.</p>
                </section>
              </ds-card>
              @if (v.pitch) {
                <ds-card [pad]="true" elevation="xs">
                  <section class="va-result" aria-labelledby="va-pitch">
                    <div class="va-result__top">
                      <h2 class="va-title" id="va-pitch">Argumentaire</h2>
                      <ds-badge [status]="v.pitchByAi ? 'info' : 'neutral'" size="sm" [showDot]="false">{{ v.pitchByAi ? 'Rédigé par l’IA à partir du calcul' : 'Texte sans IA' }}</ds-badge>
                    </div>
                    @if (rejection(v); as why) {
                      <p class="va-note va-note--warn"><strong>Le texte de l’IA a été écarté :</strong> {{ why }}. Le texte sans IA est gardé.</p>
                    }
                    <p class="va-pitch">{{ v.pitch }}</p>
                    <p class="va-muted">{{ v.pitchByAi ? 'L’IA rédige le texte, jamais un chiffre : chaque montant vient du calcul.' : 'Texte construit par Atlas à partir du calcul, sans appel à un modèle.' }}</p>
                  </section>
                </ds-card>
              }
              @if (running()) {
                <div class="va-actions">
                  <ds-button appWriteAction variant="marine" size="md" prefixIcon="file-pdf" [loading]="opening()" (dsClick)="openPdf(v)">Aperçu de l’avis de valeur en PDF</ds-button>
                </div>
              }
            } @else {
              <ds-card [pad]="true" elevation="xs">
                <ds-empty-state icon="gauge" title="Pas assez d’annonces comparables pour donner un chiffre." [description]="insufficientNote(v)"></ds-empty-state>
                @if (running() && v.scope === 'DISTRICT') {
                  <div class="va-actions va-actions--center">
                    <ds-button appWriteAction variant="marine" size="md" [loading]="busy()" (dsClick)="widen(v)">Élargir à la ville</ds-button>
                  </div>
                }
              </ds-card>
            }
          } @else if (running()) {
            <ds-card [pad]="true" elevation="xs">
              <ds-empty-state icon="gauge" title="Aucune estimation pour cette annonce"
                description="Vérifiez le bien, puis lancez le calcul. Il faut au moins trois annonces comparables pour donner un chiffre."></ds-empty-state>
            </ds-card>
          } @else {
            <ds-card [pad]="true" elevation="xs">
              <ds-empty-state icon="gauge" title="Aucune estimation pour cette annonce"
                description="Aucune estimation n’a été faite pour cette annonce."></ds-empty-state>
            </ds-card>
          }
        </div>
      </div>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .va-cols { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 340px), 1fr)); gap: var(--ds-space-4); align-items: start; }
    .va-col { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; container-type: inline-size; }
    .va-form, .va-result { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .va-grid { display: grid; gap: var(--ds-space-3); }
    .va-grid--2 { grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr)); }
    .va-title { font-size: var(--ds-text-base); font-weight: 600; margin: 0; color: var(--ds-text); }
    .va-subtitle { font-size: var(--ds-text-sm); font-weight: 600; margin: 0 0 var(--ds-space-2); color: var(--ds-text); }
    .va-muted { margin: 0; font-size: var(--ds-text-xs); font-weight: 400; color: var(--ds-text-muted); }
    .va-note { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .va-note--off { padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .va-note--warn { padding: var(--ds-space-3); border: 1px solid var(--ds-warning); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); }
    .va-note strong { color: var(--ds-text); }
    .va-pitch { margin: 0; font-size: var(--ds-text-sm); line-height: 1.6; color: var(--ds-text); white-space: pre-line; }
    .va-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-3); }
    .va-actions--center { justify-content: center; margin-top: var(--ds-space-3); }
    .va-result__top { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2) var(--ds-space-3); }
    .va-rel { display: inline-flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .va-eyebrow { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: .04em; text-transform: uppercase; color: var(--ds-text-muted); }
    .va-range { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--ds-space-2); margin: 0; }
    .va-range > div { display: flex; flex-direction: column; gap: 2px; padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); min-width: 0; }
    .va-range dd { margin: 0; font-size: var(--ds-text-lg); font-weight: 700; color: var(--ds-text); font-variant-numeric: tabular-nums; white-space: nowrap; }
    .va-range dt { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .va-range__mid { background: var(--ds-surface-2); }
    /* Colonne étroite : une ligne par chiffre, pour qu'aucun montant ne se coupe. */
    @container (max-width: 460px) {
      .va-range { grid-template-columns: minmax(0, 1fr); }
      .va-range > div { flex-direction: row-reverse; align-items: baseline; justify-content: space-between; gap: var(--ds-space-3); }
    }
    .va-m2 { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .va-facts { margin: 0; display: grid; gap: var(--ds-space-2); font-size: var(--ds-text-sm); }
    .va-facts > div { display: grid; grid-template-columns: minmax(70px, 110px) 1fr; gap: var(--ds-space-3); }
    .va-facts dt { color: var(--ds-text-muted); }
    .va-facts dd { margin: 0; color: var(--ds-text); }
    .va-head { padding: var(--ds-space-4) var(--ds-space-4) var(--ds-space-2); display: grid; gap: var(--ds-space-1); }
    .va-table-wrap { overflow-x: auto; }
    .va-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .va-table th, .va-table td { padding: var(--ds-space-2) var(--ds-space-4); text-align: start; border-top: 1px solid var(--ds-border); color: var(--ds-text); white-space: nowrap; }
    .va-table th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); }
    .va-table .va-num { text-align: end; font-variant-numeric: tabular-nums; }
    .va-link { color: var(--ds-primary); font: inherit; font-weight: 500; }
    .sr-only { position: absolute; width: 1px; height: 1px; margin: -1px; padding: 0; overflow: hidden; clip: rect(0, 0, 0, 0); white-space: nowrap; border: 0; }
  `],
})
export class AnnonceValuationPanelComponent implements OnInit {
  readonly annonceId = input.required<number>();
  /** Une estimation vient d'être calculée. */
  readonly estimated = output<Valuation>();

  private readonly api = inject(ValuationApiService);
  private readonly toast = inject(DsToastService);
  private readonly dialog = inject(DsDialogService);

  readonly mention = VALUATION_DISPLAYED_PRICES;

  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly running = signal(true);
  readonly readable = signal(true);
  readonly busy = signal(false);
  /** L'aperçu de l'avis de valeur se charge. */
  readonly opening = signal(false);
  readonly shown = signal<Valuation | null>(null);
  readonly surfaceError = signal<string | null>(null);
  readonly cityError = signal<string | null>(null);

  category = '';
  transaction: ValuationTransaction = 'SALE';
  city = '';
  district = '';
  surface: number | string | null = null;
  floorBand: ValuationFloorBand | '' = '';
  condition = '';

  readonly categories: DsSelectOption[] = [{ value: '', label: NOT_GIVEN }, ...CATEGORY_OPTIONS];
  readonly transactions: DsSelectOption[] = [{ value: 'SALE', label: 'Vente' }, { value: 'RENT', label: 'Location' }];
  readonly floors: DsSelectOption[] = [
    { value: '', label: NOT_GIVEN },
    ...(Object.keys(FLOOR_LABELS) as ValuationFloorBand[]).map(value => ({ value, label: FLOOR_LABELS[value] })),
  ];
  readonly conditions: DsSelectOption[] = [{ value: '', label: NOT_GIVEN }, ...CONDITION_OPTIONS];

  readonly hasFigure = computed(() => this.shown()?.median !== null && this.shown()?.median !== undefined);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.loading.set(true);
    this.api.page(this.annonceId()).subscribe({
      next: page => {
        this.running.set(page.running);
        this.readable.set(page.readable);
        this.shown.set(page.latest ?? null);
        const d = page.latest ?? page.defaults ?? {};
        this.category = categoryCode(d.category);
        this.transaction = d.transaction ?? 'SALE';
        this.city = d.city ?? '';
        this.district = d.district ?? '';
        this.surface = d.surface ?? null;
        this.floorBand = d.floorBand ?? '';
        this.condition = d.condition ?? '';
        this.loading.set(false);
      },
      error: () => { this.loading.set(false); this.failed.set(true); },
    });
  }

  estimate(scope?: ValuationScope): void {
    if (this.busy()) return;
    const surface = Number(this.surface);
    this.surfaceError.set(this.surface === null || this.surface === '' || !(surface > 0) ? 'Indiquez la surface pour estimer ce bien.' : null);
    this.cityError.set(this.city.trim() ? null : 'Indiquez la ville pour estimer ce bien.');
    if (this.surfaceError() || this.cityError()) return;
    const request: ValuationRequest = {
      category: this.category,
      transaction: this.transaction,
      city: this.city.trim(),
      district: this.district.trim(),
      surface,
      floorBand: this.floorBand,
      condition: this.condition,
    };
    if (scope) request.scope = scope;
    this.busy.set(true);
    this.api.estimate(this.annonceId(), request).subscribe({
      next: v => {
        this.busy.set(false);
        this.shown.set(v);
        this.estimated.emit(v);
        if (v.median === null || v.median === undefined) this.toast.info('Pas assez d’annonces comparables pour donner un chiffre.');
        else this.toast.success('Estimation calculée. Ses comparables et la version des règles sont gardés.');
      },
      error: err => {
        this.busy.set(false);
        this.toast.error(serverMessage(err, 'L’estimation n’a pas pu être calculée.'));
        if (err?.status === 409) this.load();
      },
    });
  }

  /** Ouvre l'aperçu de l'avis de valeur ; le PDF se télécharge depuis l'aperçu. */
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

  /** Pourquoi le texte de l'IA a été écarté, ou null. */
  rejection(v: Valuation): string | null {
    return v.pitchRejection ? REJECTIONS[v.pitchRejection] ?? 'il ne suivait pas le calcul' : null;
  }

  /** Même bien, à l'échelle de la ville. */
  widen(v: Valuation): void {
    this.city = v.city;
    this.estimate('CITY');
  }

  nb(v: number | null | undefined): string {
    return amount(v);
  }

  money(v: number | null | undefined, of: Valuation): string {
    return `${amount(v)} ${of.currency}`;
  }

  reliability(v: Valuation): { label: string; status: DsBadgeStatus } | null {
    return v.reliability ? { label: VALUATION_RELIABILITY_LABELS[v.reliability], status: RELIABILITY_STATUS[v.reliability] } : null;
  }

  zone(v: Valuation): string {
    return v.scope === 'CITY' || !v.district ? `la ville de ${v.city}` : `le quartier ${v.district}`;
  }

  reliabilityNote(v: Valuation): string {
    return valuationReliabilityNote(v);
  }

  keptNote(v: Valuation): string {
    return `Règles version ${v.rulesVersion} · ${v.comparablesCount} comparable${v.comparablesCount > 1 ? 's gardés' : ' gardé'} avec l’estimation`;
  }

  insufficientNote(v: Valuation): string {
    const found = v.comparablesCount === 0 ? 'Aucune annonce comparable' : v.comparablesCount === 1 ? 'Une annonce comparable' : 'Deux annonces comparables';
    return `${found} dans ${this.zone(v)}. Il en faut au moins trois : Atlas ne donne ni fourchette, ni médiane, ni fiabilité.`;
  }

  comparablesNote(v: Valuation): string {
    const type = categoryLabel(categoryCode(v.category)) || 'Biens';
    return `${type} ${v.transaction === 'RENT' ? 'à louer' : 'à vendre'}, une annonce par bien, publiées ou mises à jour depuis 12 mois au plus, dans ${this.zone(v)}.`;
  }

  correctionLabel(c: ValuationCorrection): string {
    return c.code === 'SURFACE' ? 'Surface' : c.code === 'FLOOR' ? 'Étage' : 'État';
  }

  correctionText(c: ValuationCorrection, v: Valuation): string {
    const effect = valuationPercent(c.percent);
    if (c.code === 'SURFACE') return `${amount(v.surface)} m² pour une médiane de ${amount(c.reference)} m² : ${effect}`;
    const what = c.code === 'FLOOR' ? FLOOR_LABELS[c.value as ValuationFloorBand] : conditionLabel(c.value);
    return `${what || NOT_GIVEN} : ${effect}`;
  }
}
