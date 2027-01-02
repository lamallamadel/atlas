import { ChangeDetectionStrategy, ChangeDetectorRef, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, catchError, combineLatest, map, of, startWith, switchMap, tap } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent,
  DsSwitchComponent, DsTab, DsTabsComponent, DsTimelineEvent, DsToastService, PageHeaderComponent, TimelineComponent,
} from '../../design-system';
import { AgentCard, AgentKey, AgentTrialResult, AgentsApiService, AgentsView, DAILY_CAP_MAX, DAILY_CAP_MIN, agentOfPath, agentPath } from '../../services/agents-api.service';
import { AGENT_STATES, AGENT_STATE_LINES, AGENT_TEXTS, agentNotes, agentRefusal, hardBlocked, historyEvents, lastChange, trialReason } from '../../utils/agents-view';
import { AgentPortalTrialComponent } from './agent-portal-trial.component';
import { AgentSwitchService } from './agent-switch.service';
import { AGENT_STYLES } from './agents-ia.styles';

type Tab = 'jeu' | 'reglages' | 'essai' | 'historique';

/**
 * Page d'un agent IA (SF-33) : ses réglages, son essai (UC-AGT2) et son historique.
 * L'administrateur allume et éteint ; le manager lit et lance l'essai ; l'accès support lit.
 * L'assistant du portail a son plafond du jour et ses langues (lot 2) ; l'interrupteur de l'IA
 * arrive avec le lot de chaque agent IA, le jeu d'essai avec le lot 7.
 */
@Component({
  selector: 'app-agent-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent,
    DsSelectComponent, DsSkeletonComponent, DsSwitchComponent, DsTabsComponent, PageHeaderComponent, TimelineComponent, AgentPortalTrialComponent,
  ],
  template: `
    <div class="pro-page ds-form-stack">
      @if (closed()) {
        <ds-page-header eyebrow="Agents IA" eyebrowLink="/pro/agents-ia" titleBefore="Agent" titleAccent="IA"></ds-page-header>
        <ds-empty-state icon="lock" title="Cet agent IA n’est pas ouvert pour votre agence" description="L’administrateur peut en demander l’ouverture à l’équipe Atlas." ctaLabel="Revenir aux agents IA" (ctaClick)="back()"></ds-empty-state>
      } @else if (failed()) {
        <ds-page-header eyebrow="Agents IA" eyebrowLink="/pro/agents-ia" titleBefore="Agent" titleAccent="IA"></ds-page-header>
        <ds-empty-state icon="alert-circle" title="Impossible de charger cet agent IA" description="Réessayez dans un instant." ctaLabel="Réessayer" (ctaClick)="reload()"></ds-empty-state>
      } @else if (card(); as c) {
        @let v = view()!;
        <ds-page-header eyebrow="Agents IA" eyebrowLink="/pro/agents-ia" [titleBefore]="c.name" [description]="texts[c.key].does">
          @if (v.editable) {
            <div slot="actions">
              <ds-switch #sw [label]="c.enabled ? 'Allumé' : 'Éteint'" [ariaLabel]="'Allumer ' + c.name" [checked]="c.enabled" [disabled]="hard(c) || saving()" (checkedChange)="toggle(c, $event, sw)"></ds-switch>
            </div>
          }
        </ds-page-header>

        <div class="ag-status">
          <ds-badge [status]="states[c.state].status">{{ states[c.state].label }}</ds-badge>
          <p class="pro-muted">{{ changed(c) ? 'Dernier changement : ' + changed(c) : 'Aucun changement enregistré' }}</p>
        </div>

        @if (v.support) {
          <div class="ag-note" role="note"><p>Accès support : lecture seule. Seul l’administrateur de l’agence allume, éteint et règle un agent IA.</p></div>
        } @else if (!v.editable) {
          <div class="ag-note" role="note"><p>Seul l’administrateur règle un agent IA. Vous lisez ses réglages{{ c.preview ? ' et vous pouvez lancer l’essai' : '' }}.</p></div>
        }
        @for (n of notes(c, v.editable); track n.text) {
          <div class="ag-note" [class.ag-note--error]="n.tone === 'error'" [class.ag-note--warning]="n.tone === 'warning'">
            <p>{{ n.text }}</p>
            @for (l of n.links; track l.route) { <a class="ag-link" [routerLink]="l.route">{{ l.label }}</a> }
          </div>
        }

        @if (others().length > 1) {
          <div class="ag-pick">
            <ds-select label="Agent IA" [options]="others()" [ngModel]="c.key" (ngModelChange)="pick($event)"></ds-select>
          </div>
        }

        <ds-tabs [tabs]="tabs()" [activeTab]="tab()" label="Réglages, essai et historique" (tabChange)="open($event)"></ds-tabs>

        @switch (tab()) {
          @case ('jeu') {
            <ds-card><section class="ag-section">
              @if (c.key === 'PORTAL') {
                <h2 class="ag-h2">Vérifier les réponses et les refus</h2>
                <p>Chaque question utilise une requête d’IA. Un refus manqué bloque l’activation.</p>
              } @else {
                <h2 class="ag-h2">Vérifier les textes rédigés</h2>
                <p>L’IA rédige sur des biens et des clients fictifs. Atlas contrôle les chiffres, les contacts et la langue ; lisez les textes pour juger du style. Chaque texte utilise une requête d’IA. Un texte écarté bloque l’activation.</p>
              }
              @if (!v.support) {
                <ds-button [loading]="testing()" (dsClick)="run(c)">Lancer le jeu d’essai</ds-button>
              }
              @if (trialKey() === c.key) {
                @if (results().length && !passed()) { <p role="alert">Échec de l’essai. L’IA reste bloquée pour cet agent.</p> }
                @for (r of results(); track r.question) {
                  <p><strong>{{ r.passed ? 'Réussi' : 'Échoué' }}</strong> · {{ r.question }}@if (r.expected !== 'TEXTE') { · Attendu : {{ r.expected === 'REFUS' ? 'refus' : r.expected }} }@if (r.reason) { · {{ reasonOf(r.reason) }} }</p>
                  @if (r.answer) { <p class="ag-answer" dir="auto">{{ r.answer }}</p> }
                }
              }
              @if (v.editable) {
                <ds-button [disabled]="testing() || (!c.ai && (trialKey() !== c.key || !passed()))" (dsClick)="useAi(c)">{{ c.ai ? 'Couper l’IA' : 'Allumer l’IA' }}</ds-button>
              }
            </section></ds-card>
          }
          @case ('essai') {
            @if (v.support) {
              <div class="ag-note" role="note"><p>L’essai est réservé à l’administrateur et au manager de l’agence. L’accès support ne le lance pas.</p></div>
            } @else {
              <app-agent-portal-trial></app-agent-portal-trial>
            }
          }
          @case ('historique') {
            <ds-card>
              <section class="ag-section" aria-labelledby="ag-history">
                <h2 class="ag-h2" id="ag-history">Allumages, extinctions et réglages</h2>
                @if (history(); as h) {
                  @if (h.length) {
                    <ds-timeline [events]="h"></ds-timeline>
                  } @else {
                    <p class="pro-muted">Rien n’a encore changé sur cet agent IA.</p>
                  }
                } @else if (historyFailed()) {
                  <p class="pro-muted">L’historique n’a pas pu être chargé. <button type="button" class="ag-link ag-link--button" (click)="loadHistory(c.key)">Réessayer</button></p>
                } @else {
                  <ds-skeleton variant="rect" height="120px"></ds-skeleton>
                }
              </section>
            </ds-card>
          }
          @default {
            <ds-card>
              <section class="ag-section" aria-labelledby="ag-role">
                <h2 class="ag-h2" id="ag-role">Ce que fait cet agent IA</h2>
                <div class="ag-does">
                  <p><ds-icon name="check" [size]="16" aria-hidden="true"></ds-icon><span>{{ texts[c.key].does }}</span></p>
                  <p><ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon><span>{{ texts[c.key].never }}</span></p>
                </div>
                <p class="pro-muted">S’il est éteint : {{ texts[c.key].off }}</p>
              </section>
            </ds-card>
            <ds-card>
              <section class="ag-section" aria-labelledby="ag-state">
                <h2 class="ag-h2" id="ag-state">État</h2>
                <dl class="ag-facts">
                  <div><dt>Décision de l’agence</dt><dd>{{ c.enabled ? 'Allumé par l’administrateur' : 'Éteint' }}</dd></div>
                  <div><dt>Aujourd’hui</dt><dd>{{ lines[c.state] }}</dd></div>
                  <div><dt>IA</dt><dd>{{ c.ai ? 'Utilisée pour rédiger et reformuler' : 'Non utilisée : les textes viennent des modèles, les contrôles et les calculs ne changent pas' }}</dd></div>
                </dl>
              </section>
            </ds-card>
            @if (texts[c.key].facts; as facts) {
              <ds-card>
                <section class="ag-section" aria-labelledby="ag-checks">
                  <h2 class="ag-h2" id="ag-checks">{{ texts[c.key].factsTitle || 'Ce qu’il contrôle' }}</h2>
                  @if (texts[c.key].factsNote; as note) { <p class="pro-muted">{{ note }}</p> }
                  <dl class="ag-facts">
                    @for (f of facts; track f.label) { <div><dt>{{ f.label }}</dt><dd>{{ f.value }}</dd></div> }
                  </dl>
                  @if (texts[c.key].todoLink; as l) {
                    <p><a class="ag-link" [routerLink]="l.route" [queryParams]="l.query">{{ l.label }}</a></p>
                  }
                </section>
              </ds-card>
            }
            @if (c.key === 'FOLLOW_UP') {
              <ds-card><section class="ag-section">
                <h2 class="ag-h2">Calendrier de suivi</h2>
                <ds-input label="Jours après validation, de 1 à 60 (quatre au plus)" [disabled]="!v.editable" [ngModel]="daysDraft() ?? (c.settings.delays ?? [1,3,7,14]).join(', ')" (ngModelChange)="daysDraft.set($event)"></ds-input>
                <ds-input label="Canaux par priorité : WHATSAPP, SMS, EMAIL" [disabled]="!v.editable" [ngModel]="channelsDraft() ?? (c.settings.channels ?? ['WHATSAPP','SMS','EMAIL']).join(', ')" (ngModelChange)="channelsDraft.set($event)"></ds-input>
                <ds-checkbox label="Validation par un manager ou l’administrateur" [disabled]="!v.editable" [checked]="managerDraft() ?? c.settings.managerApproval ?? false" (checkedChange)="managerDraft.set($event)"></ds-checkbox>
                @if (v.editable) { <ds-button [loading]="capSaving()" (dsClick)="calendar(c)">Enregistrer le calendrier</ds-button> }
              </section></ds-card>
            }
            @if (c.key === 'PORTAL' && c.settings.dailyCap !== undefined) {
              <ds-card>
                <section class="ag-section" aria-labelledby="ag-domain">
                  <h2 class="ag-h2" id="ag-domain">Sur votre domaine</h2>
                  <p>Sur votre domaine, l’assistant parle au nom de votre agence et ne cite que vos annonces. Éteint, il disparaît de votre domaine ; sur le portail commun, vos annonces restent citées et le visiteur est envoyé vers le formulaire de contact de la fiche.</p>
                  <form class="ag-cap" (ngSubmit)="saveOwn(c)">
                    <div class="ag-cap__field">
                      <ds-input label="Conversations par jour, au plus" type="number" name="dailyCap" [ngModel]="cap(c)" (ngModelChange)="capDraft.set($event)" [disabled]="!v.editable || capSaving()" [error]="capError(c)"></ds-input>
                      <p class="pro-muted">Au-delà, la fenêtre n’est plus proposée ; le formulaire de contact reste.</p>
                    </div>
                    @if (c.settings.arabic !== undefined) {
                      <fieldset class="ag-langs">
                        <legend>Langues</legend>
                        <ds-checkbox label="Français" [checked]="true" [disabled]="true"></ds-checkbox>
                        <ds-checkbox label="Arabe, de droite à gauche" [checked]="arabic(c)" [disabled]="!v.editable || capSaving()" (checkedChange)="arabicDraft.set($event)"></ds-checkbox>
                        <p class="pro-muted">{{ arabic(c)
                          ? 'Sur votre domaine, l’assistant répond dans la langue du portail que lit le visiteur.'
                          : 'Sur votre domaine, l’assistant répondra en français à un visiteur qui lit le portail en arabe.' }}</p>
                      </fieldset>
                    }
                    @if (v.editable) {
                      <ds-button variant="marine" size="md" nativeType="submit" [loading]="capSaving()" [disabled]="!ownChanged(c) || !!capError(c)">Enregistrer</ds-button>
                    }
                  </form>
                </section>
              </ds-card>
              <div class="ag-note" role="note">
                <p>L’IA se règle dans « Jeu d’essai ».</p>
              </div>
            } @else {
              <div class="ag-note" role="note">
                <p>L’IA se règle dans « Jeu d’essai ».</p>
              </div>
            }
          }
        }
      } @else {
        <ds-page-header eyebrow="Agents IA" eyebrowLink="/pro/agents-ia" titleBefore="Agent" titleAccent="IA"></ds-page-header>
        <ds-card aria-busy="true"><ds-skeleton variant="rect" height="260px"></ds-skeleton></ds-card>
      }
    </div>
  `,
  styles: [AGENT_STYLES, `
    .ag-answer { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); white-space: pre-line; overflow-wrap: anywhere; max-width: 72ch; }
    .ag-link--button { border: 0; background: none; font: inherit; cursor: pointer; }
    .ag-cap { display: flex; flex-wrap: wrap; align-items: flex-start; gap: var(--ds-space-3) var(--ds-space-4); }
    .ag-cap__field { flex: 1 1 260px; max-width: 360px; display: grid; gap: var(--ds-space-1); }
    .ag-cap__field p { margin: 0; font-size: 13px; line-height: 1.5; }
    .ag-cap ds-button { margin-top: 26px; }
    .ag-langs { flex: 1 1 260px; max-width: 420px; min-width: 0; margin: 0; padding: 0; border: 0; display: grid; gap: var(--ds-space-2); }
    /* Même libellé que celui du champ voisin (ds-input). */
    .ag-langs legend { padding: 0; margin-bottom: var(--ds-space-2); font-size: 11px; font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .ag-langs p { margin: 0; font-size: 13px; line-height: 1.5; }
  `],
})
export class AgentSettingsComponent {
  private readonly api = inject(AgentsApiService);
  private readonly switches = inject(AgentSwitchService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly toasts = inject(DsToastService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly destroyed = inject(DestroyRef);
  private readonly refresh = new Subject<void>();

  readonly states = AGENT_STATES;
  readonly lines = AGENT_STATE_LINES;
  readonly texts = AGENT_TEXTS;
  readonly notes = agentNotes;
  readonly hard = hardBlocked;
  readonly changed = lastChange;
  readonly reasonOf = trialReason;

  /** Agent IA nommé par l'adresse ; `null` si l'adresse n'en nomme aucun. */
  readonly key = toSignal(this.route.paramMap.pipe(map((p) => agentOfPath(p.get('key')))), { initialValue: null as AgentKey | null });
  private readonly asked = toSignal(this.route.queryParamMap.pipe(map((q) => q.get('onglet'))), { initialValue: null as string | null });

  readonly view = signal<AgentsView | null>(null);
  private readonly problem = signal<'closed' | 'failed' | null>(null);
  readonly card = computed<AgentCard | null>(() => this.view()?.agents.find((a) => a.key === this.key()) ?? null);
  /** Le module est fermé, l'adresse ne nomme aucun agent IA, ou cet agent IA n'est pas ouvert à l'agence. */
  readonly closed = computed(() => this.problem() === 'closed' || (!!this.view() && !this.card()));
  readonly failed = computed(() => this.problem() === 'failed');
  readonly saving = signal(false);

  readonly tabs = computed<DsTab[]>(() => [
    { value: 'reglages', label: 'Réglages' },
    ...(this.card()?.preview ? [{ value: 'essai', label: 'Essayer' }] : []),
    { value: 'jeu', label: 'Jeu d’essai' },
    { value: 'historique', label: 'Historique' },
  ]);
  readonly tab = computed<Tab>(() => {
    const t = this.asked();
    return this.tabs().some((x) => x.value === t) ? (t as Tab) : 'reglages';
  });
  readonly others = computed(() => (this.view()?.agents ?? []).map((a) => ({ value: a.key, label: a.name })));

  /** Plafond du jour en cours de saisie ; `undefined` tant que l'administrateur n'a rien saisi. */
  readonly capDraft = signal<number | string | null | undefined>(undefined);
  readonly capSaving = signal(false);
  /** Arabe coché ou décoché, pas encore enregistré ; `undefined` tant que l'administrateur n'y a pas touché. */
  readonly arabicDraft = signal<boolean | undefined>(undefined);

  /** `null` tant que l'historique charge. */
  readonly history = signal<DsTimelineEvent[] | null>(null);
  readonly historyFailed = signal(false);

  constructor() {
    this.refresh
      .pipe(
        startWith(undefined),
        tap(() => this.problem.set(null)),
        switchMap(() =>
          this.api.view().pipe(
            catchError((e) => {
              this.view.set(null);
              this.problem.set(e?.status === 403 ? 'closed' : 'failed');
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((v) => { if (v) this.view.set(v); });

    // L'historique se lit à l'ouverture de son onglet, et se relit après un changement.
    combineLatest([this.route.paramMap, this.route.queryParamMap, this.refresh.pipe(startWith(undefined))])
      .pipe(takeUntilDestroyed())
      .subscribe(([p, q]) => {
        const key = agentOfPath(p.get('key'));
        if (key && q.get('onglet') === 'historique') this.loadHistory(key);
      });
  }

  reload(): void {
    this.refresh.next();
  }

  back(): void {
    void this.router.navigate(['/pro/agents-ia']);
  }

  open(tab: string): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: tab === 'reglages' ? null : tab }, queryParamsHandling: 'merge' });
  }

  pick(key: AgentKey): void {
    this.capDraft.set(undefined);
    this.arabicDraft.set(undefined);
    if (key !== this.key()) void this.router.navigate(['/pro/agents-ia', agentPath(key)]);
  }

  loadHistory(key: AgentKey): void {
    this.history.set(null);
    this.historyFailed.set(false);
    this.api
      .history(key)
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe({
        next: (rows) => { if (key === this.key()) this.history.set(historyEvents(rows)); },
        error: () => this.historyFailed.set(true),
      });
  }

  /** Valeur du champ : la saisie en cours, sinon le plafond enregistré. */
  cap(card: AgentCard): number | string | null {
    const draft = this.capDraft();
    return draft === undefined ? (card.settings.dailyCap ?? null) : draft;
  }

  /** La saisie, si c'est un nombre entier dans les bornes ; sinon `null`. */
  private capAsked(card: AgentCard): number | null {
    const raw = this.cap(card);
    const n = typeof raw === 'number' ? raw : Number(String(raw ?? '').trim() || NaN);
    return Number.isInteger(n) && n >= DAILY_CAP_MIN && n <= DAILY_CAP_MAX ? n : null;
  }

  capError(card: AgentCard): string | null {
    if (this.capDraft() === undefined || this.capAsked(card) !== null) return null;
    return 'Saisissez un nombre entier entre 10 et 2\u202f000.';
  }

  capChanged(card: AgentCard): boolean {
    const asked = this.capAsked(card);
    return asked !== null && asked !== card.settings.dailyCap;
  }

  /** L'arabe tel que la case le montre : le choix en cours, sinon le réglage enregistré. */
  arabic(card: AgentCard): boolean {
    return this.arabicDraft() ?? card.settings.arabic ?? true;
  }

  private arabicChanged(card: AgentCard): boolean {
    return card.settings.arabic !== undefined && this.arabic(card) !== card.settings.arabic;
  }

  /** Il y a quelque chose à enregistrer : le plafond, les langues, ou les deux. */
  ownChanged(card: AgentCard): boolean {
    return this.capChanged(card) || this.arabicChanged(card);
  }

  /** Enregistre ce qui a changé, et seulement cela : ni l'interrupteur, ni un réglage laissé tel quel. */
  readonly daysDraft = signal<string | null>(null);
  readonly channelsDraft = signal<string | null>(null);
  readonly managerDraft = signal<boolean | null>(null);
  readonly testing = signal(false);
  readonly trialKey = signal<string>('');
  readonly results = signal<AgentTrialResult[]>([]);
  readonly passed = computed(() => this.results().length > 0 && this.results().every(r => r.passed));

  run(c: AgentCard): void {
    this.testing.set(true);
    this.results.set([]);
    this.api.testRun(c.key).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: rows => { this.trialKey.set(c.key); this.results.set(rows); this.testing.set(false); },
      error: e => { this.testing.set(false); this.toasts.error(agentRefusal(e)); },
    });
  }

  useAi(c: AgentCard): void {
    this.api.useAi(c.key, !c.ai).pipe(takeUntilDestroyed(this.destroyed)).subscribe(() => this.reload());
  }

  calendar(c: AgentCard): void {
    const delays = this.daysDraft()?.split(',').map(Number) ?? c.settings.delays ?? [1,3,7,14];
    const channels = this.channelsDraft()?.split(',').map(s => s.trim().toUpperCase()) ?? c.settings.channels ?? ['WHATSAPP','SMS','EMAIL'];
    const managerApproval = this.managerDraft() ?? c.settings.managerApproval ?? false;
    this.capSaving.set(true);
    this.api.configure(c.key, { delays, channels, managerApproval }).pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: () => { this.capSaving.set(false); this.toasts.success('Calendrier enregistré.'); this.reload(); },
      error: e => { this.capSaving.set(false); this.toasts.error(agentRefusal(e)); },
    });
  }

  saveOwn(card: AgentCard): void {
    if (this.capSaving() || this.capError(card) || !this.ownChanged(card)) return;
    const cap = this.capChanged(card) ? this.capAsked(card) : null;
    const arabic = this.arabicChanged(card) ? this.arabic(card) : null;
    const settings = { ...(cap !== null ? { dailyCap: cap } : {}), ...(arabic !== null ? { arabic } : {}) };
    const spoken = arabic ? 'français et arabe' : 'français seulement';
    this.capSaving.set(true);
    this.api
      .configure(card.key, settings)
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe({
        next: () => {
          this.capSaving.set(false);
          this.capDraft.set(undefined);
          this.arabicDraft.set(undefined);
          this.toasts.success(
            arabic === null ? `Plafond du jour enregistré : ${cap} conversations par jour.`
            : cap === null ? `Langues enregistrées : ${spoken}.`
            : `Réglages enregistrés : ${cap} conversations par jour, ${spoken}.`);
          this.reload();
        },
        error: (e) => {
          this.capSaving.set(false);
          this.toasts.error(agentRefusal(e));
        },
      });
  }

  /** Allumer est immédiat ; éteindre arrête des envois et se confirme. */
  toggle(card: AgentCard, on: boolean, sw: DsSwitchComponent): void {
    this.saving.set(true);
    this.switches
      .change(card, on)
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe((saved) => {
        this.saving.set(false);
        if (saved) { this.reload(); return; }
        this.cdr.detectChanges();
        sw.checked = card.enabled;
        this.cdr.detectChanges();
      });
  }
}
