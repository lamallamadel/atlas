import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent, DsDialogService, DsProgressBarComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import type { DossierMandateTerms } from '../../services/dossier-api.service';
import { DossierMandateTermsApiService, DossierMandateTermsView } from '../../services/dossier-mandate-terms-api.service';
import {
  TERMS_WORDING, TermsFact, TermsGauge, conditionFacts, longDay, marketNote, pricingFacts, pricingGauge,
} from '../../utils/dossier-mandate-terms-view';
import { DossierMandateTermsDialogComponent, DossierMandateTermsDialogData } from './dossier-mandate-terms-dialog.component';

/**
 * « Prix et positionnement » d'un mandat de vente, « Conditions de location » d'un mandat de
 * location (SF-03 EX-CRM-070 à 074).
 *
 * Vente : le prix, les honoraires, le net vendeur, l'estimation de l'agence et la place du prix dans cette
 * fourchette ; le repère de prix dit le même chiffre que la suggestion « Revoir le prix avec le
 * vendeur ». Location : les conditions de l'annonce du bien, lues et modifiées sur elle. La carte
 * renseigne, elle ne bloque aucune étape.
 */
@Component({
  selector: 'app-dossier-mandate-terms',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsButtonComponent, DsCardComponent, DsProgressBarComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <section class="dt" aria-labelledby="dt-title">
          <h2 class="dt-title" id="dt-title">{{ fallbackTitle() }}</h2>
          <p class="dt-muted" role="alert">Cette carte n’a pas pu être chargée.</p>
          <div><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
        </section>
      </ds-card>
    } @else if (!terms()) {
      <ds-skeleton variant="rect" width="100%" height="140px" [animate]="true"></ds-skeleton>
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <section class="dt" aria-labelledby="dt-title">
          <h2 class="dt-title" id="dt-title">{{ wording().title }}</h2>
          @if (facts().length) {
            <dl class="dt-list">
              @for (f of facts(); track f.label) {
                <div>
                  <dt>{{ f.label }}</dt>
                  <dd>{{ f.value }}</dd>
                  @if (f.note) { <dd class="dt-note">{{ f.note }}</dd> }
                </div>
              }
            </dl>
          }
          @if (gauge(); as g) {
            <div class="dt-gauge">
              <div class="dt-gauge__head"><span class="dt-muted">{{ g.label }}</span>&ngsp;<strong class="dt-figure">{{ g.value }}</strong></div>
              <ds-progress-bar [label]="g.label + ' : ' + g.value" [value]="g.percent" [variant]="g.variant"></ds-progress-bar>
              <p class="dt-muted" [class.dt-warning]="g.variant === 'warning'">{{ g.note }}</p>
            </div>
          }
          @if (market()) { <p class="dt-muted" [class.dt-warning]="wellAbove()">{{ market() }}</p> }
          @if (hint()) { <p class="dt-muted">{{ hint() }}</p> }
          @if (feesHint()) { <p class="dt-muted">{{ feesHint() }}</p> }
          @if (filledBy()) { <p class="dt-muted">{{ filledBy() }}</p> }
          @if (feesBy()) { <p class="dt-muted">{{ feesBy() }}</p> }
          @if (listingLink(); as id) {
            <p class="dt-muted">Ces conditions sont celles de l’annonce du bien.</p>
            <a class="dt-link" [routerLink]="['/pro/annonces', id]">Voir l’annonce</a>
          }
          @if (canEdit()) {
            <div>
              @if (started()) {
                <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="editLabel()" (dsClick)="edit()">Modifier</ds-button>
              } @else {
                <ds-button appWriteAction variant="marine" size="sm" (dsClick)="edit()">{{ fillLabel() }}</ds-button>
              }
            </div>
          }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; min-width: 0; }
    .dt { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .dt-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .dt-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); overflow-wrap: anywhere; }
    .dt-warning { color: var(--ds-text); font-weight: 600; }
    .dt-list { display: flex; flex-direction: column; gap: 10px; margin: 0; }
    dt { font-size: 12px; color: var(--ds-text-muted); }
    dd { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.4; color: var(--ds-text); overflow-wrap: anywhere; }
    dd.dt-note { font-size: 12px; font-weight: 400; line-height: 1.5; color: var(--ds-text-muted); }
    .dt-gauge { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .dt-gauge__head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2); }
    .dt-figure { font-size: 14px; font-weight: 700; color: var(--ds-text); }
    .dt-link { align-self: flex-start; justify-content: flex-start; text-align: start; font-size: 14px; font-weight: 600; color: var(--ds-marine); }
    .dt-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
  `],
})
export class DossierMandateTermsComponent {
  private readonly api = inject(DossierMandateTermsApiService);
  private readonly dialogs = inject(DsDialogService);

  readonly dossierId = input.required<number>();
  /** Type du dossier : vente ou location. La carte se relit s'il change. */
  readonly caseType = input<string | null | undefined>(null);
  /** Mandat de la fiche : ses honoraires servent au net vendeur tant que la carte n'en donne pas elle-même. */
  readonly mandate = input<DossierMandateTerms | null | undefined>(null);
  /** L'estimation ou les conditions ont changé : l'historique a une ligne de plus. */
  readonly changed = output<void>();

  readonly terms = signal<DossierMandateTermsView | null>(null);
  readonly failed = signal(false);

  readonly fallbackTitle = computed(() => TERMS_WORDING[this.caseType() === 'CRM_MANDATE_RENT' ? 'RENT' : 'SALE'].title);
  readonly wording = computed(() => TERMS_WORDING[this.terms()?.kind ?? 'SALE']);

  readonly facts = computed<TermsFact[]>(() => {
    const t = this.terms();
    if (!t) return [];
    return t.kind === 'RENT' ? (t.conditions ? conditionFacts(t.conditions, t.currency) : []) : pricingFacts(t, this.mandate());
  });
  readonly gauge = computed<TermsGauge | null>(() => { const t = this.terms(); return t?.kind === 'SALE' ? pricingGauge(t) : null; });
  readonly market = computed(() => marketNote(this.terms()?.pricing));
  readonly wellAbove = computed(() => !!this.terms()?.pricing?.marketWellAbove);

  /** Vente : une estimation est connue. Location : au moins une condition est renseignée. */
  readonly filled = computed(() => {
    const t = this.terms();
    if (!t) return false;
    return t.kind === 'RENT' ? !!t.conditions && conditionFacts(t.conditions).length > 0 : t.pricing?.estimateLow != null;
  });
  /** Mandat de vente conclu hors d'Atlas : ses honoraires se saisissent dans le dossier (EX-CRM-086). */
  readonly feesEditable = computed(() => { const t = this.terms(); return t?.kind === 'SALE' && !!t.fees?.editable; });
  /** Honoraires à saisir : aucun n'est connu, ni sur un mandat signé sur Atlas, ni dans le dossier. */
  readonly feesMissing = computed(() => this.feesEditable() && !this.terms()?.fees?.source);
  /** Quelque chose est déjà saisi dans la carte : le bouton devient « Modifier ». */
  readonly started = computed(() => this.filled() || (this.feesEditable() && !this.feesMissing()));
  readonly editLabel = computed(() => this.feesEditable() ? 'Modifier l’estimation et les honoraires' : this.wording().edit);
  readonly fillLabel = computed(() => this.feesEditable() ? 'Renseigner l’estimation et les honoraires' : this.wording().fill);
  readonly feesHint = computed(() => this.feesMissing()
    ? 'Honoraires non renseignés : sans eux, le net vendeur ne se calcule pas. Pour un mandat signé sur papier ou conclu verbalement, saisissez-les ici.'
    : '');
  /** « Honoraires renseignés par Amine le 12 janvier 2027. » */
  readonly feesBy = computed(() => {
    const f = this.terms()?.fees;
    if (!f || f.source !== 'DOSSIER') return '';
    const parts = ['Honoraires renseignés', f.updatedBy ? `par ${f.updatedBy}` : '', f.updatedAt ? `le ${longDay(f.updatedAt)}` : ''].filter(Boolean);
    return parts.length > 1 ? `${parts.join(' ')}.` : '';
  });
  /** Une estimation se saisit toujours ; des conditions, seulement sur une annonce de location en vie. */
  readonly canEdit = computed(() => { const t = this.terms(); return !!t && (t.kind === 'SALE' || !!t.conditions?.editable); });

  /** Ce qui manque, en une phrase. */
  readonly hint = computed(() => {
    const t = this.terms();
    if (!t) return '';
    if (t.kind === 'RENT') {
      if (!t.conditions?.editable) {
        return this.filled()
          ? 'L’annonce du bien est archivée : ses conditions ne se modifient plus.'
          : 'Les conditions de location se renseignent sur l’annonce du bien : aucune annonce de location n’existe encore pour ce bien.';
      }
      return this.filled() ? '' : TERMS_WORDING.RENT.pitch;
    }
    if (!this.filled()) return TERMS_WORDING.SALE.pitch;
    return t.price == null ? 'Indiquez le prix sur le bien ou sur son annonce pour le situer dans l’estimation.' : '';
  });

  /** « Estimation renseignée par Amine le 12 janvier 2027. » */
  readonly filledBy = computed(() => {
    const p = this.terms()?.pricing;
    if (!p || p.estimateSource !== 'DOSSIER') return '';
    const parts = ['Estimation renseignée', p.updatedBy ? `par ${p.updatedBy}` : '', p.updatedAt ? `le ${longDay(p.updatedAt)}` : ''].filter(Boolean);
    return parts.length > 1 ? `${parts.join(' ')}.` : '';
  });

  /** Annonce dont viennent les conditions affichées. */
  readonly listingLink = computed(() => {
    const t = this.terms();
    return t?.kind === 'RENT' && this.filled() ? t.listingId : null;
  });

  constructor() {
    effect(() => {
      this.dossierId();
      this.caseType();
      untracked(() => { this.terms.set(null); this.load(); });
    });
  }

  load(): void {
    this.failed.set(false);
    const id = this.dossierId();
    this.api.read(id).subscribe({
      next: t => { if (this.dossierId() === id) this.terms.set(t); },
      error: () => { this.terms.set(null); this.failed.set(true); },
    });
  }

  edit(): void {
    const t = this.terms();
    if (!t) return;
    const data: DossierMandateTermsDialogData = { dossierId: this.dossierId(), terms: t };
    this.dialogs.open<DossierMandateTermsView>(DossierMandateTermsDialogComponent, { width: '520px', data }).closed.subscribe(saved => {
      if (!saved) return;
      this.terms.set(saved);
      this.changed.emit();
    });
  }
}
