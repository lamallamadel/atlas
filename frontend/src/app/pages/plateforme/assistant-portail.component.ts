import { ChangeDetectionStrategy, ChangeDetectorRef, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsDialogService, DsEmptyStateComponent, DsInputComponent,
  DsProgressBarComponent, DsSkeletonComponent, DsSwitchComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import {
  AgencyAssistantVolume, JournalEntry, NeutralityRow, PlatformApiService, PortalAssistantChange, PortalAssistantNeutrality,
  PortalAssistantSettings, PortalAssistantVolumes,
} from '../../services/platform-api.service';
import { count } from '../../utils/agents-view';
import { AGENT_STYLES } from '../agents-ia/agents-ia.styles';

/** Bornes du serveur (PortalAssistantCommonSettings). */
export const COMMON_CAP_MIN = 100;
export const COMMON_CAP_MAX = 20_000;
export const COMMON_BUDGET_MAX = 100_000;

/** La saisie d'un champ numérique, si c'est un entier entre les deux bornes ; sinon `null`. */
export function wholeNumber(raw: number | string | null | undefined, min: number, max: number): number | null {
  const n = typeof raw === 'number' ? raw : Number(String(raw ?? '').trim() || NaN);
  return Number.isInteger(n) && n >= min && n <= max ? n : null;
}

const ASSISTANT: Record<AgencyAssistantVolume['assistant'], { label: string; status: 'success' | 'warning' | 'neutral' }> = {
  ON: { label: 'Allumé', status: 'success' },
  ON_NO_AI: { label: 'Allumé sans IA', status: 'warning' },
  OFF: { label: 'Éteint', status: 'neutral' },
};

/** Écart signé, en points : « +23 points », « −4 points », « 0 point ». */
export function gapLabel(gap: number): string {
  const n = Math.abs(gap);
  return `${gap > 0 ? '+' : gap < 0 ? '−' : ''}${n} point${n > 1 ? 's' : ''}`;
}

/**
 * Console → Assistant du portail (SF-33) : l'équipe Atlas allume ou éteint l'assistant du portail commun, règle son plafond de conversations
 * par jour et le budget d'IA du mois (EX-AGT-110) ; elle y lit la neutralité entre annonceurs (EX-AGT-111) et, par agence, des volumes et des
 * coûts, jamais un contenu (EX-AGT-112). Ces réglages ne touchent pas les domaines des agences ; chaque changement est au journal.
 */
@Component({
  selector: 'app-plateforme-assistant-portail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent,
    DsProgressBarComponent, DsSkeletonComponent, DsSwitchComponent, PageHeaderComponent,
  ],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Assistant du" titleAccent="portail"
        description="L’assistant du portail commun parle au nom du portail et cherche parmi toutes les annonces publiées. Chaque agence garde son propre interrupteur, dans son espace.">
        @if (settings(); as s) {
          <div slot="actions">
            <ds-switch #sw [label]="s.enabled ? 'Allumé' : 'Éteint'" ariaLabel="Allumer l’assistant du portail commun"
              [checked]="s.enabled" [disabled]="switching()" (checkedChange)="toggle($event, sw)"></ds-switch>
          </div>
        }
      </ds-page-header>

      @if (settings(); as s) {
        <div class="ag-status" data-testid="portal-assistant-status">
          <ds-badge [status]="s.running ? 'success' : 'neutral'">{{ s.enabled ? 'Allumé' : 'Éteint' }}</ds-badge>
          <p class="pro-muted">
            @if (s.saved && s.changedAt) {
              Dernier changement : {{ s.changedAt | date: 'dd/MM/yyyy à HH:mm' }}{{ s.changedBy ? ', par ' + s.changedBy : '' }}
            } @else {
              Aucun changement enregistré : les réglages du serveur s’appliquent
            }
          </p>
        </div>

        @if (!s.serverEnabled) {
          <div class="ag-note ag-note--warning" role="note" data-testid="portal-assistant-server-off">
            <p>L’assistant du portail est coupé sur ce serveur : la fenêtre n’est proposée nulle part, ni sur le portail commun ni sur le domaine des agences.
              L’interrupteur et les réglages de cette page s’appliqueront dès que le serveur l’autorisera.</p>
          </div>
        }
        @if (!s.enabled) {
          <div class="ag-note" role="note" data-testid="portal-assistant-off">
            <p>L’assistant du portail commun est éteint. La fenêtre n’est plus proposée sur le portail commun ; elle reste sur le domaine des agences
              qui l’ont allumée, et le formulaire de contact de chaque fiche ne change pas.</p>
          </div>
        }

        <ds-card [pad]="true">
          <section class="ag-section" aria-labelledby="pa-settings">
            <h2 class="ag-h2" id="pa-settings">Réglages du portail commun</h2>
            <form class="pa-form" (ngSubmit)="save()">
              <div class="pa-field">
                <ds-input label="Conversations par jour, au plus" type="number" name="dailyCap" [ngModel]="cap()" (ngModelChange)="capDraft.set($event)"
                  [disabled]="saving()" [error]="capError()"></ds-input>
                <p class="pro-muted">Au-delà, la fenêtre n’est plus proposée ; le formulaire de contact reste.</p>
              </div>
              <div class="pa-field">
                <ds-input label="Budget d’IA du mois, en DH" type="number" name="monthlyBudget" [ngModel]="budget()" (ngModelChange)="budgetDraft.set($event)"
                  [disabled]="saving()" [error]="budgetError()"></ds-input>
                @if (settings()?.budgetReached) { <p role="status">Budget atteint. L’assistant continue sans IA.</p> }
                <p class="pro-muted">Réservé ce mois : {{ (settings()?.reservedCentimes ?? 0) / 100 }} DH. Une fois le budget atteint, l’assistant continue sans IA. Un essai réussi est requis avant toute réponse avec IA.</p>
                <ds-button variant="ghost" [loading]="testing()" (dsClick)="testPortal()">Lancer le jeu d’essai Atlas</ds-button>
                <p role="status">{{ trialReport() }}</p>
              </div>
              <div class="pa-today">
                <div class="ag-meter"><span>Conversations ouvertes aujourd’hui</span><strong>{{ number(s.openedToday) }} sur {{ number(s.dailyCap) }}</strong></div>
                <ds-progress-bar label="Conversations ouvertes aujourd’hui" [value]="percent()" [variant]="percent() >= 100 ? 'warning' : 'primary'"></ds-progress-bar>
              </div>
              @if (error(); as msg) {
                <p class="pf-error" role="alert">{{ msg }}</p>
              }
              <div>
                <ds-button variant="marine" size="md" nativeType="submit" [loading]="saving()" [disabled]="!changed() || !!capError() || !!budgetError()">Enregistrer</ds-button>
              </div>
            </form>
          </section>
        </ds-card>

        <ds-card [pad]="true">
          <section class="ag-section" aria-labelledby="pa-period">
            <h2 class="ag-h2" id="pa-period">30 derniers jours</h2>
            @if (volumesFailed()) {
              <p class="pf-error" role="alert">Les volumes n’ont pas pu être lus.</p>
              <div><ds-button variant="ghost" size="sm" (dsClick)="loadVolumes()">Réessayer</ds-button></div>
            } @else if (volumes(); as v) {
              <dl class="ag-kpis" data-testid="portal-assistant-period">
                <div><dd>{{ number(v.common.conversations) }}</dd><dt>Conversations ouvertes</dt></div>
                <div><dd>{{ number(v.common.handoffs) }}</dd><dt>Visiteurs transmis</dt></div>
                <div><dd>{{ number(v.common.refused) }}</dd><dt>Échecs</dt></div>
              </dl>
              <p class="pro-muted">Une conversation est comptée à l’ouverture de la fenêtre, sans donnée personnelle. Un échec est un passage de main refusé.
                Aucune IA ne répond encore sur le portail commun : il n’a pas de coût d’IA à afficher.</p>
            } @else {
              <ds-skeleton variant="text" width="60%"></ds-skeleton>
            }
          </section>
        </ds-card>

        <ds-card [pad]="true">
          <section class="ag-section" aria-labelledby="pa-neutrality">
            <div class="ag-status">
              <h2 class="ag-h2" id="pa-neutrality">Neutralité entre annonceurs</h2>
              @if (neutrality(); as n) {
                <ds-badge [status]="!n.measured ? 'neutral' : n.beyond ? 'error' : 'success'" data-testid="portal-assistant-neutrality-state">
                  {{ !n.measured ? 'Pas assez de visiteurs transmis pour mesurer' : n.beyond ? 'Écart au-delà du seuil' : 'Dans le seuil' }}
                </ds-badge>
              }
            </div>
            <p>Sur les mêmes recherches, la part des visiteurs transmis à chaque annonceur doit suivre sa part d’annonces.
              Seuil : 20 points d’écart, sur 30 jours. Cette mesure n’est lue que par l’équipe Atlas.</p>
            @if (neutralityFailed()) {
              <p class="pf-error" role="alert">La mesure de neutralité n’a pas pu être lue.</p>
              <div><ds-button variant="ghost" size="sm" (dsClick)="loadNeutrality()">Réessayer</ds-button></div>
            } @else if (neutrality(); as n) {
              @for (r of beyond(); track r.advertiser) {
                <div class="ag-note ag-note--error" role="note" data-testid="portal-assistant-neutrality-gap">
                  <p>{{ r.name }} reçoit {{ r.handoffShare }} % des visiteurs transmis pour {{ r.citedShare }} % des annonces :
                    {{ points(r.gap) }} d’écart. Une entrée « À traiter » est ouverte. L’ordre de la recherche est à vérifier ; rien n’est corrigé de lui-même.</p>
                  <a class="ag-link" routerLink="/plateforme">Voir « À traiter »</a>
                </div>
              }
              @if (n.rows.length === 0) {
                <p class="pro-muted">Aucune annonce n’a encore été citée par l’assistant du portail commun sur la période.</p>
              } @else {
                @if (!n.measured) {
                  <p class="pro-muted">{{ number(n.handoffs) }} visiteur{{ n.handoffs > 1 ? 's' : '' }} transmis sur la période : il en faut au moins {{ n.minHandoffs }}
                    pour que les parts se comparent. Aucune alerte n’est ouverte avant.</p>
                }
                <div class="pf-wrap">
                  <table class="pf-table">
                    <caption class="sr-only">Part des annonces et part des visiteurs transmis, par annonceur, sur 30 jours</caption>
                    <thead><tr>
                      <th scope="col">Annonceur</th><th scope="col" class="pa-num">Part des annonces</th>
                      <th scope="col" class="pa-num">Part des visiteurs transmis</th><th scope="col" class="pa-num">Écart</th>
                    </tr></thead>
                    <tbody>
                      @for (r of n.rows; track r.advertiser) {
                        <tr>
                          <th scope="row"><span class="pf-name">{{ r.name }}</span></th>
                          <td class="pa-num">{{ r.citedShare }} %</td>
                          <td class="pa-num">{{ r.handoffShare }} %</td>
                          <td class="pa-num">
                            {{ signed(r.gap) }}
                            @if (r.beyond) { <ds-badge status="error" size="sm">Au-delà du seuil</ds-badge> }
                          </td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }
            } @else {
              <ds-skeleton variant="text" width="60%"></ds-skeleton>
            }
          </section>
        </ds-card>

        <ds-card [pad]="true">
          <section class="ag-section" aria-labelledby="pa-agencies">
            <h2 class="ag-h2" id="pa-agencies">Agences : volumes et coûts</h2>
            <p>L’équipe Atlas lit des volumes et des coûts, jamais le contenu d’une conversation, d’un dossier ou d’un plan.
              Elle n’allume pas l’agent IA d’une agence et n’accepte pas l’annexe IA à sa place : cette table ne porte aucun interrupteur.
              Le contenu ne se lit qu’en accès support, en lecture seule.</p>
            <p class="pro-muted">Le coût se lit en requêtes d’IA, toutes fonctions de l’agence confondues : aucun tarif en dirhams n’est encore arrêté.
              Les conversations sont celles de son domaine ; les visiteurs transmis viennent de son domaine et du portail commun.</p>
            @if (volumesFailed()) {
              <p class="pf-error" role="alert">Les volumes des agences n’ont pas pu être lus.</p>
              <div><ds-button variant="ghost" size="sm" (dsClick)="loadVolumes()">Réessayer</ds-button></div>
            } @else if (volumes(); as v) {
              @if (v.agencies.length === 0) {
                <p class="pro-muted">Aucune agence n’a d’assistant allumé ni de chiffre sur la période.</p>
              } @else {
                <div class="pf-wrap">
                  <table class="pf-table" data-testid="portal-assistant-agencies">
                    <caption class="sr-only">Volumes et coûts de l’assistant du portail par agence, sur 30 jours</caption>
                    <thead><tr>
                      <th scope="col">Agence</th><th scope="col">Assistant du portail</th><th scope="col" class="pa-num">Conversations</th>
                      <th scope="col" class="pa-num">Visiteurs transmis</th><th scope="col" class="pa-num">Échecs</th><th scope="col" class="pa-num">Requêtes d’IA</th>
                    </tr></thead>
                    <tbody>
                      @for (a of v.agencies; track a.orgId) {
                        <tr>
                          <th scope="row"><a class="pf-link pf-name" [routerLink]="['/plateforme/organisations', a.orgId]">{{ a.name }}</a></th>
                          <td><ds-badge [status]="assistant[a.assistant].status" size="sm">{{ assistant[a.assistant].label }}</ds-badge></td>
                          <td class="pa-num">{{ number(a.conversations) }}</td>
                          <td class="pa-num">{{ number(a.handoffs) }}</td>
                          <td class="pa-num">{{ number(a.refused) }}</td>
                          <td class="pa-num">
                            {{ number(a.aiRequests) }}
                            @if (a.aiFailures > 0) { <span class="pf-id">dont {{ number(a.aiFailures) }} en échec</span> }
                          </td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
                @if (v.total > v.agencies.length) {
                  <p class="pro-muted">Les {{ v.agencies.length }} premières agences sur {{ number(v.total) }}.</p>
                }
                <p class="pro-muted">L’accès support s’ouvre depuis la fiche de l’agence, avec un motif, et s’inscrit au journal.</p>
              }
            } @else {
              <ds-skeleton variant="text" width="60%"></ds-skeleton>
            }
          </section>
        </ds-card>

        <ds-card [pad]="true">
          <section class="ag-section" aria-labelledby="pa-journal">
            <h2 class="ag-h2" id="pa-journal">Journal de la plateforme</h2>
            @if (journalFailed()) {
              <p class="pf-error" role="alert">Les derniers changements n’ont pas pu être lus.</p>
              <div><ds-button variant="ghost" size="sm" (dsClick)="loadJournal()">Réessayer</ds-button></div>
            } @else if (journal(); as lines) {
              @if (lines.length === 0) {
                <p>Aucun changement n’a encore été enregistré depuis cette page.</p>
              } @else {
                <div class="pf-wrap">
                  <table class="pf-table">
                    <caption class="sr-only">Derniers changements de l’assistant du portail commun</caption>
                    <thead><tr><th scope="col">Date</th><th scope="col">Auteur</th><th scope="col">Changement</th></tr></thead>
                    <tbody>
                      @for (e of lines; track e.id) {
                        <tr>
                          <td class="pf-nowrap">{{ e.occurredAt | date: 'dd/MM/yyyy HH:mm' }}</td>
                          <td><span class="pf-name">{{ e.actorName }}</span></td>
                          <td>{{ e.target || '—' }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }
              <a class="pf-link" routerLink="/plateforme/journal">Ouvrir le journal de la plateforme</a>
            } @else {
              <ds-skeleton variant="text" width="60%"></ds-skeleton>
            }
          </section>
        </ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Les réglages de l’assistant n’ont pas pu être chargés" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else {
        <ds-card [pad]="true" aria-busy="true"><ds-skeleton variant="rect" height="220px"></ds-skeleton></ds-card>
      }
    </div>
  `,
  styles: [AGENT_STYLES, `
    .pa-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 280px), 1fr)); gap: var(--ds-space-4); align-items: start; }
    .pa-field { display: grid; gap: var(--ds-space-1); min-width: 0; }
    .pa-field p { margin: 0; font-size: 13px; line-height: 1.5; }
    .pa-today, .pa-form > .pf-error, .pa-form > div:last-child { grid-column: 1 / -1; }
    .pa-today { max-width: 560px; }
    .pa-num { white-space: nowrap; font-variant-numeric: tabular-nums; }
    .pa-num ds-badge { margin-inline-start: var(--ds-space-2); }
    .pf-table th[scope=row] { font-weight: 400; }
  `],
})
export class AssistantPortailComponent {
  private readonly api = inject(PlatformApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly destroyed = inject(DestroyRef);

  readonly number = count;
  readonly settings = signal<PortalAssistantSettings | null>(null);
  readonly failed = signal(false);
  readonly switching = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly journal = signal<JournalEntry[] | null>(null);
  readonly journalFailed = signal(false);
  readonly neutrality = signal<PortalAssistantNeutrality | null>(null);
  readonly neutralityFailed = signal(false);
  readonly volumes = signal<PortalAssistantVolumes | null>(null);
  readonly volumesFailed = signal(false);
  readonly assistant = ASSISTANT;
  readonly signed = gapLabel;
  /** Écart sans signe, pour la phrase : « 23 points ». */
  readonly points = (gap: number) => gapLabel(Math.abs(gap)).replace('+', '');
  readonly beyond = computed<NeutralityRow[]>(() => (this.neutrality()?.rows ?? []).filter((r) => r.beyond));

  /** Saisie en cours ; `undefined` tant que le champ n'a pas été touché. */
  readonly capDraft = signal<number | string | null | undefined>(undefined);
  readonly testing = signal(false);
  readonly trialReport = signal('');
  testPortal(): void {
    if (this.testing()) return;
    this.testing.set(true);
    this.api.testPortalAssistant().subscribe({
      next: rows => {
        this.testing.set(false);
        const failed = rows.filter(row => !row.passed);
        this.trialReport.set(failed.length ? 'IA bloquée. Échec : ' + failed.map(r => r.question).join(' · ') : rows.length + ' questions réussies.');
      },
      error: () => { this.testing.set(false); this.trialReport.set('Essai indisponible. Vérifiez la configuration IA de la plateforme.'); },
    });
  }
  readonly budgetDraft = signal<number | string | null | undefined>(undefined);

  readonly cap = computed(() => (this.capDraft() === undefined ? (this.settings()?.dailyCap ?? null) : this.capDraft()) ?? null);
  readonly budget = computed(() => (this.budgetDraft() === undefined ? (this.settings()?.monthlyBudget ?? null) : this.budgetDraft()) ?? null);

  private readonly capAsked = computed(() => wholeNumber(this.cap(), COMMON_CAP_MIN, COMMON_CAP_MAX));
  private readonly budgetAsked = computed(() => wholeNumber(this.budget(), 0, COMMON_BUDGET_MAX));
  /** Champ du budget laissé vide : rien n'est envoyé, le budget reste ce qu'il est. */
  private readonly budgetEmpty = computed(() => String(this.budget() ?? '').trim() === '');

  readonly capError = computed(() => {
    if (this.capDraft() === undefined || this.capAsked() !== null) return null;
    const n = Number(String(this.cap() ?? '').trim() || NaN);
    return n > COMMON_CAP_MAX
      ? 'Le plafond ne dépasse pas 20 000 conversations par jour.'
      : 'Indiquez un plafond d’au moins 100 conversations par jour.';
  });

  readonly budgetError = computed(() => {
    if (this.budgetDraft() === undefined || this.budgetAsked() !== null) return null;
    // Vide : permis tant qu'aucun budget n'est enregistré ; un budget enregistré ne s'efface pas.
    if (this.budgetEmpty() && this.settings()?.monthlyBudget === null) return null;
    const n = Number(String(this.budget() ?? '').trim() || NaN);
    return n > COMMON_BUDGET_MAX ? 'Le budget ne dépasse pas 100 000 DH.' : 'Indiquez un budget en DH.';
  });

  private readonly capChanged = computed(() => this.capAsked() !== null && this.capAsked() !== this.settings()?.dailyCap);
  private readonly budgetChanged = computed(() => this.budgetAsked() !== null && !this.budgetEmpty() && this.budgetAsked() !== this.settings()?.monthlyBudget);
  readonly changed = computed(() => this.capChanged() || this.budgetChanged());

  readonly percent = computed(() => {
    const s = this.settings();
    if (!s || s.dailyCap <= 0) return 100;
    return Math.min(100, Math.round((s.openedToday / s.dailyCap) * 100));
  });

  constructor() {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.portalAssistant().pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (s) => {
        this.settings.set(s);
        this.loadJournal();
        this.loadNeutrality();
        this.loadVolumes();
      },
      error: () => this.failed.set(true),
    });
  }

  loadNeutrality(): void {
    this.neutralityFailed.set(false);
    this.api.portalAssistantNeutrality().pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (n) => this.neutrality.set(n),
      error: () => this.neutralityFailed.set(true),
    });
  }

  loadVolumes(): void {
    this.volumesFailed.set(false);
    this.api.portalAssistantVolumes().pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (v) => this.volumes.set(v),
      error: () => this.volumesFailed.set(true),
    });
  }

  loadJournal(): void {
    this.journalFailed.set(false);
    this.api.journal({ action: 'PORTAL_ASSISTANT_SET', page: 0 }).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (p) => this.journal.set(p.content.slice(0, 5)),
      error: () => this.journalFailed.set(true),
    });
  }

  /** Allumer est immédiat ; éteindre retire la fenêtre du portail commun et se confirme. */
  toggle(on: boolean, sw: DsSwitchComponent): void {
    const current = this.settings();
    if (!current) return;
    const back = () => {
      this.cdr.detectChanges();
      sw.checked = current.enabled;
      this.cdr.detectChanges();
    };
    if (on) {
      this.switch(true, back);
      return;
    }
    this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '460px',
      data: {
        title: 'Éteindre l’assistant du portail commun\u00a0?',
        message: 'La fenêtre ne sera plus proposée sur le portail commun. Les agences gardent leur assistant sur leur domaine, et le formulaire de contact de chaque fiche reste. Le changement est inscrit au journal de la plateforme.',
        confirmLabel: 'Éteindre', cancelLabel: 'Laisser allumé', icon: 'alert-circle',
      },
    }).closed.pipe(takeUntilDestroyed(this.destroyed)).subscribe((yes) => {
      if (yes) this.switch(false, back);
      else back();
    });
  }

  private switch(on: boolean, back: () => void): void {
    this.switching.set(true);
    this.api.setPortalAssistant({ enabled: on }).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (s) => {
        this.switching.set(false);
        this.settings.set(s);
        this.toasts.success(`L’assistant du portail commun est ${on ? 'allumé' : 'éteint'}. Le changement est au journal de la plateforme.`);
        this.loadJournal();
      },
      error: () => {
        this.switching.set(false);
        this.toasts.error(`L’assistant du portail commun n’a pas pu être ${on ? 'allumé' : 'éteint'}. Recommencez.`);
        back();
      },
    });
  }

  save(): void {
    if (!this.changed() || this.capError() || this.budgetError() || this.saving()) return;
    const change: PortalAssistantChange = {
      ...(this.capChanged() ? { dailyCap: this.capAsked()! } : {}),
      ...(this.budgetChanged() ? { monthlyBudget: this.budgetAsked()! } : {}),
    };
    this.saving.set(true);
    this.error.set(null);
    this.api.setPortalAssistant(change).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (s) => {
        this.saving.set(false);
        this.settings.set(s);
        this.capDraft.set(undefined);
        this.budgetDraft.set(undefined);
        this.toasts.success('Réglages enregistrés. Le changement est au journal de la plateforme.');
        this.loadJournal();
      },
      error: () => {
        this.saving.set(false);
        this.error.set('Les réglages n’ont pas été enregistrés. Vérifiez les deux valeurs, puis recommencez.');
      },
    });
  }
}
