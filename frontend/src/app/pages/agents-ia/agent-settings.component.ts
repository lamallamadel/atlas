import { ChangeDetectionStrategy, ChangeDetectorRef, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, catchError, combineLatest, map, of, startWith, switchMap, tap } from 'rxjs';
import {
  DsBadgeComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSelectComponent, DsSkeletonComponent, DsSwitchComponent, DsTab,
  DsTabsComponent, DsTimelineEvent, PageHeaderComponent, TimelineComponent,
} from '../../design-system';
import { AgentCard, AgentKey, AgentsApiService, AgentsView, agentOfPath, agentPath } from '../../services/agents-api.service';
import { AGENT_STATES, AGENT_STATE_LINES, AGENT_TEXTS, agentNotes, hardBlocked, historyEvents, lastChange } from '../../utils/agents-view';
import { AgentPortalTrialComponent } from './agent-portal-trial.component';
import { AgentSwitchService } from './agent-switch.service';
import { AGENT_STYLES } from './agents-ia.styles';

type Tab = 'reglages' | 'essai' | 'historique';

/**
 * Page d'un agent IA (SF-33) : ses réglages, son essai (UC-AGT2) et son historique.
 * L'administrateur allume et éteint ; le manager lit et lance l'essai ; l'accès support lit.
 * Au lot 1, un agent IA ne se règle que par son interrupteur : le plafond, les langues et
 * l'interrupteur de l'IA arrivent avec le lot de chaque agent IA, le jeu d'essai avec le lot 7.
 */
@Component({
  selector: 'app-agent-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, RouterLink, DsBadgeComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSelectComponent, DsSkeletonComponent,
    DsSwitchComponent, DsTabsComponent, PageHeaderComponent, TimelineComponent, AgentPortalTrialComponent,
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
            <div class="ag-note" role="note">
              <p>Pour l’instant, cet agent IA se règle par son interrupteur. Son plafond, ses langues et l’interrupteur de l’IA arrivent avec la suite des agents IA.</p>
            </div>
          }
        }
      } @else {
        <ds-page-header eyebrow="Agents IA" eyebrowLink="/pro/agents-ia" titleBefore="Agent" titleAccent="IA"></ds-page-header>
        <ds-card aria-busy="true"><ds-skeleton variant="rect" height="260px"></ds-skeleton></ds-card>
      }
    </div>
  `,
  styles: [AGENT_STYLES, `
    .ag-link--button { border: 0; background: none; font: inherit; cursor: pointer; }
  `],
})
export class AgentSettingsComponent {
  private readonly api = inject(AgentsApiService);
  private readonly switches = inject(AgentSwitchService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly destroyed = inject(DestroyRef);
  private readonly refresh = new Subject<void>();

  readonly states = AGENT_STATES;
  readonly lines = AGENT_STATE_LINES;
  readonly texts = AGENT_TEXTS;
  readonly notes = agentNotes;
  readonly hard = hardBlocked;
  readonly changed = lastChange;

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
    { value: 'historique', label: 'Historique' },
  ]);
  readonly tab = computed<Tab>(() => {
    const t = this.asked();
    return this.tabs().some((x) => x.value === t) ? (t as Tab) : 'reglages';
  });
  readonly others = computed(() => (this.view()?.agents ?? []).map((a) => ({ value: a.key, label: a.name })));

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
