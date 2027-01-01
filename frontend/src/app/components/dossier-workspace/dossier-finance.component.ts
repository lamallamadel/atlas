import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { DsButtonComponent, DsCardComponent, DsDialogService, DsProgressBarComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { ConfirmDeleteDialogComponent } from '../confirm-delete-dialog.component';
import { DOSSIER_FINANCE_FEATURE, DossierFinance, DossierFinanceApiService, DossierFinanceState } from '../../services/dossier-finance-api.service';
import { FeatureService } from '../../services/feature.service';
import { FINANCE_WORDING, FinanceFact, FinanceGauge, financingFacts, financingGauge, financingNote, solvencyFacts, solvencyGauge, solvencyNote } from '../../utils/dossier-finance-view';
import { serverText } from '../../utils/server-text';
import { DossierFinanceDialogComponent, DossierFinanceDialogData } from './dossier-finance-dialog.component';

/** « 12 janvier 2027 ». */
function day(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

/**
 * « Financement » d'un acquéreur, « Solvabilité » d'un locataire (SF-03 EX-CRM-064 à 068).
 *
 * Données personnelles financières : la carte n'affiche aucun montant tant qu'on ne l'a pas
 * demandé (« Afficher »), et chaque affichage est noté dans le journal de l'agence. Qui n'est ni
 * l'agent du dossier ni un manager voit que la carte existe, rien de plus. Les ratios viennent du
 * serveur ; la carte renseigne, elle ne bloque aucune étape.
 */
@Component({
  selector: 'app-dossier-finance',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  // Module éteint, ou type sans financement ni solvabilité : la carte ne prend aucune place.
  host: { '[style.display]': "hidden() ? 'none' : null" },
  imports: [DsButtonComponent, DsCardComponent, DsProgressBarComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <section class="df" aria-labelledby="df-title">
          <h2 class="df-title" id="df-title">Financement et solvabilité</h2>
          <p class="df-muted" role="alert">Cette carte n’a pas pu être chargée.</p>
          <div><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
        </section>
      </ds-card>
    } @else if (!hidden() && !state()) {
      <ds-skeleton variant="rect" width="100%" height="120px" [animate]="true"></ds-skeleton>
    } @else if (wording(); as w) {
      <ds-card [pad]="true" elevation="xs">
        <section class="df" aria-labelledby="df-title">
          <div class="df-head">
            <h2 class="df-title" id="df-title">{{ w.title }}</h2>
            @if (finance()) {
              <ds-button variant="ghost" size="sm" [ariaLabel]="'Masquer ' + w.article" (dsClick)="hide()">Masquer</ds-button>
            }
          </div>
          @if (!state()!.canView) {
            <p class="df-muted">Réservé à l’agent du dossier et aux managers.</p>
          } @else if (!state()!.filled) {
            <p class="df-muted">{{ w.pitch }}</p>
            <div><ds-button appWriteAction variant="marine" size="sm" (dsClick)="edit()">{{ w.fill }}</ds-button></div>
          } @else if (!finance()) {
            <p class="df-muted">{{ filledBy() }} Les montants sont masqués.</p>
            <div><ds-button variant="marine" size="sm" [loading]="revealing()" [ariaLabel]="'Afficher ' + w.article" (dsClick)="reveal()">Afficher</ds-button></div>
            <p class="df-muted">Chaque affichage est noté dans le journal de l’agence.</p>
          } @else {
            @if (facts().length) {
              <dl class="df-list">
                @for (f of facts(); track f.label) { <div><dt>{{ f.label }}</dt><dd>{{ f.value }}</dd></div> }
              </dl>
            }
            @if (gauge(); as g) {
              <div class="df-gauge">
                <div class="df-gauge__head"><span class="df-muted">{{ g.label }}</span>&ngsp;<strong class="df-figure">{{ g.value }}</strong></div>
                <ds-progress-bar [label]="g.label + ' : ' + g.value" [value]="g.percent" [variant]="g.variant"></ds-progress-bar>
                @if (g.note) { <p class="df-muted" [class.df-warning]="g.variant === 'warning'">{{ g.note }}</p> }
              </div>
            } @else if (note()) {
              <p class="df-muted">{{ note() }}</p>
            }
            <p class="df-muted">{{ filledBy() }}</p>
            <div class="df-actions">
              <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Modifier ' + w.article" [disabled]="erasing()" (dsClick)="edit()">Modifier</ds-button>
              <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Effacer ' + w.article" [loading]="erasing()" (dsClick)="erase()">Effacer</ds-button>
            </div>
          }
          @if (error()) { <p class="df-error" role="alert">{{ error() }}</p> }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; min-width: 0; }
    .df { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .df-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2); min-height: 32px; }
    .df-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .df-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); overflow-wrap: anywhere; }
    .df-warning { color: var(--ds-text); font-weight: 600; }
    .df-list { display: flex; flex-direction: column; gap: 10px; margin: 0; }
    dt { font-size: 12px; color: var(--ds-text-muted); }
    dd { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.4; color: var(--ds-text); overflow-wrap: anywhere; }
    .df-gauge { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .df-gauge__head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2); }
    .df-figure { font-size: 14px; font-weight: 700; color: var(--ds-text); }
    .df-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .df-error { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-error); }
  `],
})
export class DossierFinanceComponent {
  private readonly api = inject(DossierFinanceApiService);
  private readonly features = inject(FeatureService);
  private readonly dialogs = inject(DsDialogService);

  readonly dossierId = input.required<number>();
  /** Type du dossier : la carte se relit quand un prospect devient un achat ou une location. */
  readonly caseType = input<string | null | undefined>(null);
  /** Budget ou loyer maximum du projet : s'il change, les ratios affichés sont relus. */
  readonly budget = input<number | null | undefined>(null);
  /** Le financement ou la solvabilité a été enregistré ou effacé : l'historique a une ligne de plus. */
  readonly changed = output<void>();

  readonly state = signal<DossierFinanceState | null>(null);
  /** Les montants, une fois demandés ; absents, la carte reste masquée. */
  readonly finance = signal<DossierFinance | null>(null);
  readonly failed = signal(false);
  readonly revealing = signal(false);
  readonly erasing = signal(false);
  readonly error = signal('');

  /** Avant la réponse des modules, la carte n'appelle rien : éteinte, la route répondrait 403. */
  private readonly enabled = computed(() => this.features.ready() && this.features.isEnabled(DOSSIER_FINANCE_FEATURE));
  readonly hidden = computed(() => !this.failed() && (!this.enabled() || (this.state() !== null && !this.state()!.kind)));
  readonly wording = computed(() => { const kind = this.state()?.kind; return kind ? FINANCE_WORDING[kind] : null; });

  readonly facts = computed<FinanceFact[]>(() => {
    const f = this.finance();
    if (f?.financing) return financingFacts(f.financing);
    return f?.solvency ? solvencyFacts(f.solvency) : [];
  });
  readonly gauge = computed<FinanceGauge | null>(() => {
    const f = this.finance();
    if (f?.financing) return financingGauge(f.financing);
    return f?.solvency ? solvencyGauge(f.solvency) : null;
  });
  /** Sans jauge, la phrase dit ce qui manque pour la calculer. */
  readonly note = computed(() => {
    const f = this.finance();
    if (f?.financing) return financingNote(f.financing);
    return f?.solvency ? solvencyNote(f.solvency) : '';
  });
  /** « Renseigné par Amine le 12 janvier 2027. » */
  readonly filledBy = computed(() => {
    const s = this.finance() ?? this.state();
    const parts = ['Renseigné', s?.updatedBy ? `par ${s.updatedBy}` : '', s?.updatedAt ? `le ${day(s.updatedAt)}` : ''].filter(Boolean);
    return parts.length > 1 ? `${parts.join(' ')}.` : '';
  });

  constructor() {
    this.features.load();
    // Autre dossier, type précisé, module connu : on repart masqué.
    effect(() => {
      this.dossierId();
      this.caseType();
      const on = this.enabled();
      untracked(() => {
        this.state.set(null);
        this.finance.set(null);
        this.failed.set(false);
        this.error.set('');
        if (on) this.load();
      });
    });
    // Le budget du projet vient de changer : les ratios affichés ne sont plus les bons.
    effect(() => {
      this.budget();
      untracked(() => { if (this.finance()) this.reveal(); });
    });
  }

  load(): void {
    this.failed.set(false);
    this.error.set('');
    this.api.state(this.dossierId()).subscribe({
      next: s => this.state.set(s),
      error: () => { this.state.set(null); this.failed.set(true); },
    });
  }

  /** Lit les montants : le serveur en garde la trace. */
  reveal(): void {
    if (this.revealing()) return;
    this.revealing.set(true);
    this.error.set('');
    this.api.read(this.dossierId()).subscribe({
      next: f => { this.revealing.set(false); this.apply(f); },
      error: (err: HttpErrorResponse) => {
        this.revealing.set(false);
        this.finance.set(null);
        this.error.set(serverText(err.error?.detail, 'Les montants n’ont pas pu être affichés.'));
      },
    });
  }

  hide(): void {
    this.finance.set(null);
    this.error.set('');
  }

  edit(): void {
    const s = this.state();
    if (!s?.kind) return;
    const data: DossierFinanceDialogData = { dossierId: this.dossierId(), kind: s.kind, finance: this.finance() };
    this.dialogs.open<DossierFinance>(DossierFinanceDialogComponent, { width: '520px', data }).closed.subscribe(saved => {
      if (!saved) return;
      this.apply(saved);
      this.changed.emit();
    });
  }

  erase(): void {
    const w = this.wording();
    if (!w || this.erasing()) return;
    this.dialogs
      .open<boolean>(ConfirmDeleteDialogComponent, {
        data: {
          title: `Effacer ${w.article}`,
          message: 'Les données saisies sur cette carte seront effacées. L’historique du dossier garde la trace de l’effacement, sans aucun montant.',
          confirmLabel: 'Effacer',
        },
      })
      .closed.subscribe(confirmed => {
        if (!confirmed) return;
        this.erasing.set(true);
        this.error.set('');
        this.api.erase(this.dossierId()).subscribe({
          next: s => { this.erasing.set(false); this.finance.set(null); this.state.set(s); this.changed.emit(); },
          error: (err: HttpErrorResponse) => {
            this.erasing.set(false);
            this.error.set(serverText(err.error?.detail, 'L’effacement a échoué.'));
          },
        });
      });
  }

  /** Après une lecture ou un enregistrement : vide, la carte revient à son invitation. */
  private apply(f: DossierFinance): void {
    const s = this.state();
    if (s) this.state.set({ ...s, filled: f.filled, updatedAt: f.updatedAt, updatedBy: f.updatedBy });
    this.finance.set(f.filled ? f : null);
  }
}
