import { ChangeDetectionStrategy, ChangeDetectorRef, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, of, startWith, switchMap, tap } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import {
  DsBadgeComponent, DsCardComponent, DsDialogService, DsEmptyStateComponent, DsIconComponent, DsProgressBarComponent, DsSkeletonComponent,
  DsSwitchComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import { AgentCard, AgentsApiService, AgentsView } from '../../services/agents-api.service';
import {
  AGENT_STATES, AGENT_TEXTS, agentNotes, agentRefusal, count, hardBlocked, lastChange, meterPercent, meterText, periodMonth, uncounted,
} from '../../utils/agents-view';

/**
 * Écran Agents IA de l'agence (SF-33, UC-AGT1) : une carte par agent IA ouvert, son état, ce qu'il
 * attend et la consommation du mois. L'administrateur allume et éteint ; le manager et l'accès
 * support lisent. Les réglages et l'essai de chaque agent IA arrivent avec la suite du lot 1.
 */
@Component({
  selector: 'app-agents-ia',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink, DsBadgeComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsProgressBarComponent, DsSkeletonComponent,
    DsSwitchComponent, PageHeaderComponent,
  ],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Administration" titleBefore="Agents" titleAccent="IA"
        description="Quatre tâches répétitives confiées à Atlas. Chaque agent IA prépare, un membre de l’agence valide : rien ne part vers un client et rien ne change une annonce sans un clic.">
      </ds-page-header>

      @if (closed()) {
        <ds-empty-state icon="lock" title="Les agents IA ne sont pas ouverts pour votre agence" description="L’administrateur peut en demander l’ouverture à l’équipe Atlas."></ds-empty-state>
      } @else if (failed()) {
        <ds-empty-state icon="alert-circle" title="Impossible de charger les agents IA" description="Réessayez dans un instant." ctaLabel="Réessayer" (ctaClick)="reload()"></ds-empty-state>
      } @else if (view(); as v) {
        @if (v.suspended) {
          <div class="ag-note ag-note--error" role="status"><p><strong>Votre agence est suspendue : aucun agent IA n’envoie de message.</strong> L’assistant du portail renvoie vos visiteurs au formulaire de contact.</p></div>
        } @else if (v.readOnly) {
          <div class="ag-note ag-note--warning" role="status">
            <p><strong>Votre abonnement est en lecture seule : les agents IA sont à l’arrêt.</strong> Ce qu’ils ont déjà produit reste lisible.</p>
            @if (v.editable) { <a class="ag-link" routerLink="/pro/parametres/abonnement">Voir l’abonnement</a> }
          </div>
        } @else if (v.aiQuotaReached) {
          <div class="ag-note ag-note--warning" role="status"><p><strong>Quota d’IA du mois atteint.</strong> Les agents IA continuent sans IA jusqu’au mois prochain : les textes viennent des modèles, les contrôles et les calculs ne changent pas.</p></div>
        }
        @if (v.support) {
          <div class="ag-note" role="note"><p>Accès support : vous lisez cet écran sans rien pouvoir y changer. Seul l’administrateur de l’agence allume, éteint et règle un agent IA.</p></div>
        } @else if (!v.editable) {
          <div class="ag-note" role="note"><p>Seul l’administrateur allume, éteint et règle un agent IA. Vous pouvez lire cet écran.</p></div>
        }

        <ds-card>
          <section aria-labelledby="ag-usage">
            <div class="ag-usage__head">
              <h2 id="ag-usage" class="ag-h2">Consommation de {{ month(v.consumption.period) }}</h2>
              <p class="pro-muted">{{ planLine(v) }}</p>
            </div>
            <div class="ag-usage">
              <div>
                <div class="ag-meter"><span>Requêtes d’IA</span><strong>{{ meter(v.consumption.aiRequests) }}</strong></div>
                @if (v.consumption.aiRequests.limit !== null) {
                  <ds-progress-bar label="Requêtes d’IA du mois" [value]="percent(v.consumption.aiRequests)" [variant]="v.aiQuotaReached ? 'warning' : 'primary'"></ds-progress-bar>
                }
              </div>
              <div>
                <div class="ag-meter"><span>Messages envoyés</span><strong>{{ v.consumption.messagesCounted ? meter(v.consumption.messages) : 'Non comptés' }}</strong></div>
                @if (v.consumption.messagesCounted) {
                  <ds-progress-bar label="Messages envoyés ce mois" [value]="percent(v.consumption.messages)" [variant]="percent(v.consumption.messages) >= 100 ? 'warning' : 'primary'"></ds-progress-bar>
                } @else {
                  <p class="pro-muted ag-meter__note">Vos messages partent par vos propres comptes : Atlas ne les compte pas.</p>
                }
              </div>
            </div>
          </section>
        </ds-card>

        <div class="ag-grid">
          @for (c of v.agents; track c.key) {
            <ds-card [pad]="false">
              <article class="ag-card" [class.ag-card--off]="c.state === 'OFF' || c.state === 'BLOCKED'" [attr.aria-labelledby]="'ag-' + c.key">
                <div class="ag-card__body">
                  <div class="ag-card__head">
                    <span class="ag-tile" aria-hidden="true"><ds-icon [name]="texts[c.key].icon" [size]="20"></ds-icon></span>
                    <div class="ag-card__title">
                      <h2 class="ag-h2" [id]="'ag-' + c.key">{{ c.name }}</h2>
                      <ds-badge [status]="states[c.state].status">{{ states[c.state].label }}</ds-badge>
                    </div>
                    @if (v.editable) {
                      <ds-switch #sw [ariaLabel]="'Allumer ' + c.name" [checked]="c.enabled" [disabled]="hard(c) || saving() === c.key" (checkedChange)="toggle(c, $event, sw)"></ds-switch>
                    }
                  </div>
                  <div class="ag-does">
                    <p><ds-icon name="check" [size]="16" aria-hidden="true"></ds-icon><span>{{ texts[c.key].does }}</span></p>
                    <p><ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon><span>{{ texts[c.key].never }}</span></p>
                  </div>
                  @for (n of notes(c, v.editable); track n.text) {
                    <div class="ag-note" [class.ag-note--error]="n.tone === 'error'" [class.ag-note--warning]="n.tone === 'warning'">
                      <p>{{ n.text }}</p>
                      @for (l of n.links; track l.route) { <a class="ag-link" [routerLink]="l.route">{{ l.label }}</a> }
                    </div>
                  }
                  <div>
                    <p class="ag-eyebrow">7 derniers jours</p>
                    <dl class="ag-kpis">
                      @for (f of c.figures; track f.code) {
                        <div><dd>{{ number(f.value) }}</dd><dt>{{ texts[c.key].figures[f.code] ?? f.code }}</dt></div>
                      }
                    </dl>
                    @if (none(c)) { <p class="pro-muted ag-kpis__note">Pas encore de chiffres pour cet agent IA.</p> }
                  </div>
                </div>
                @if (c.todo !== null) {
                  <div class="ag-card__foot">
                    @if (c.todo > 0) {
                      <span><strong>{{ number(c.todo) }}</strong> À traiter{{ texts[c.key].todo ? ' : ' + texts[c.key].todo : '' }}</span>
                    } @else {
                      <span class="pro-muted">Rien à traiter</span>
                    }
                  </div>
                }
                @if (changed(c); as who) { <p class="ag-card__last pro-muted">Dernier changement : {{ who }}</p> }
              </article>
            </ds-card>
          }
        </div>

        @if (v.atlasIa) {
          <ds-card>
            <article class="ag-atlas" aria-labelledby="ag-atlas">
              <span class="ag-tile ag-tile--ai" aria-hidden="true"><ds-icon name="sparkle" [size]="20"></ds-icon></span>
              <div class="ag-atlas__text">
                <h2 class="ag-h2" id="ag-atlas">Atlas IA</h2>
                <p class="pro-muted">L’assistant de l’espace Pro, ouvert à toute l’équipe. Il a ses propres réglages et partage le quota de requêtes d’IA de l’agence.</p>
              </div>
              @if (v.editable) { <a class="ag-link" routerLink="/pro/parametres/agence">Ouvrir les réglages d’Atlas IA</a> }
            </article>
          </ds-card>
        }
      } @else {
        <div class="ag-grid" aria-busy="true" aria-label="Chargement des agents IA">
          @for (i of [1, 2, 3, 4]; track i) { <ds-card><ds-skeleton variant="rect" height="220px"></ds-skeleton></ds-card> }
        </div>
      }
    </div>
  `,
  styles: [`
    .ag-h2 { margin: 0; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; color: var(--ds-text); overflow-wrap: anywhere; }
    .ag-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 340px), 1fr)); gap: var(--ds-space-4); align-items: start; }
    .ag-card { display: flex; flex-direction: column; }
    .ag-card__body { display: flex; flex-direction: column; gap: var(--ds-space-4); padding: var(--ds-space-6); }
    .ag-card__head { display: flex; align-items: flex-start; gap: var(--ds-space-3); }
    .ag-card__title { flex: 1 1 0; min-width: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
    .ag-card__foot, .ag-card__last { margin: 0; padding: var(--ds-space-3) var(--ds-space-6); border-top: 1px solid var(--ds-divider); }
    .ag-card__foot { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-size: 14px; }
    .ag-card--off .ag-tile { color: var(--ds-text-muted); }
    .ag-tile { flex: none; display: grid; place-items: center; width: 40px; height: 40px; border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); color: var(--ds-marine); }
    .ag-tile--ai { background: var(--ds-copper-hl); color: var(--ds-copper); }
    .ag-does { display: grid; gap: var(--ds-space-2); }
    .ag-does p { display: flex; gap: var(--ds-space-2); margin: 0; font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .ag-does ds-icon { flex: none; margin-top: 3px; color: var(--ds-text-muted); }
    .ag-note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .ag-note p { flex: 1 1 240px; margin: 0; }
    .ag-note--warning { border-color: var(--ds-warning); background: var(--ds-warning-hl); }
    .ag-note--error { border-color: var(--ds-error); background: var(--ds-error-hl); }
    .ag-link { padding: 0; color: var(--ds-marine); font-weight: 600; }
    .ag-eyebrow { margin: 0 0 var(--ds-space-2); font-size: 12px; font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ag-kpis { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--ds-space-3); margin: 0; }
    .ag-kpis div { display: flex; flex-direction: column; gap: 2px; }
    .ag-kpis dd { margin: 0; font-family: var(--ds-font-display); font-size: 24px; line-height: 1.2; color: var(--ds-text); font-variant-numeric: tabular-nums; }
    .ag-kpis dt { font-size: 13px; line-height: 1.4; color: var(--ds-text-muted); }
    .ag-kpis__note { margin: var(--ds-space-2) 0 0; }
    .ag-usage__head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2) var(--ds-space-4); margin-bottom: var(--ds-space-4); }
    .ag-usage__head p { margin: 0; }
    .ag-usage { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 260px), 1fr)); gap: var(--ds-space-4) var(--ds-space-6); }
    .ag-meter { display: flex; align-items: baseline; justify-content: space-between; gap: var(--ds-space-3); margin-bottom: var(--ds-space-2); font-size: 14px; color: var(--ds-text); }
    .ag-meter strong { font-variant-numeric: tabular-nums; }
    .ag-meter__note { margin: 0; }
    .ag-atlas { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3) var(--ds-space-4); }
    .ag-atlas__text { flex: 1 1 240px; min-width: 0; }
    .ag-atlas__text p { margin: 4px 0 0; }
  `],
})
export class AgentsIaComponent {
  private readonly api = inject(AgentsApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly destroyed = inject(DestroyRef);
  private readonly refresh = new Subject<void>();

  readonly states = AGENT_STATES;
  readonly texts = AGENT_TEXTS;
  readonly notes = agentNotes;
  readonly hard = hardBlocked;
  readonly none = uncounted;
  readonly number = count;
  readonly month = periodMonth;
  readonly meter = meterText;
  readonly percent = meterPercent;
  readonly changed = lastChange;

  readonly view = signal<AgentsView | null>(null);
  /** `closed` : le serveur a répondu que le module n'est pas ouvert (403). */
  private readonly problem = signal<'closed' | 'failed' | null>(null);
  readonly closed = computed(() => this.problem() === 'closed');
  readonly failed = computed(() => this.problem() === 'failed');
  /** Agent IA dont le changement est en cours d'enregistrement. */
  readonly saving = signal<string | null>(null);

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
  }

  reload(): void {
    this.refresh.next();
  }

  planLine(v: AgentsView): string {
    const seats = `${v.consumption.seats} ${v.consumption.seats > 1 ? 'utilisateurs' : 'utilisateur'}`;
    return `${v.consumption.plan ? 'Forfait ' + v.consumption.plan : 'Essai'} · ${seats} · remise à zéro le 1er du mois`;
  }

  /** Allumer est immédiat ; éteindre arrête des envois et se confirme. */
  toggle(card: AgentCard, on: boolean, sw: DsSwitchComponent): void {
    // L'interrupteur garde son propre état : on le fait relire avant de le remettre sur la décision
    // enregistrée, sinon une case décochée par le clic resterait décochée à l'écran.
    const back = () => { this.cdr.detectChanges(); sw.checked = card.enabled; this.cdr.detectChanges(); };
    const asked = on
      ? of(true)
      : this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
          width: '460px',
          data: {
            title: `Éteindre l’agent IA «\u00a0${card.name}\u00a0»\u00a0?`,
            message: `${AGENT_TEXTS[card.key].off} Ce que cet agent IA a déjà produit reste lisible : rien n’est supprimé.`,
            confirmLabel: 'Éteindre', cancelLabel: 'Laisser allumé', icon: 'alert-circle',
          },
        }).closed;
    asked
      .pipe(
        switchMap((yes) => {
          if (!yes) { back(); return EMPTY; }
          this.saving.set(card.key);
          return this.api.switch(card.key, on);
        }),
        takeUntilDestroyed(this.destroyed),
      )
      .subscribe({
        next: (saved) => {
          this.saving.set(null);
          this.toasts.success(this.said(saved));
          this.reload();
        },
        error: (e) => {
          this.saving.set(null);
          back();
          this.toasts.error(agentRefusal(e));
        },
      });
  }

  private said(card: AgentCard): string {
    if (card.state === 'OFF') return `${card.name} est éteint. Ses envois à venir sont arrêtés.`;
    if (card.state === 'WAITING') return `${card.name} est en attente : il démarrera dès que ses prérequis seront levés.`;
    return `${card.name} est allumé${card.state === 'ON' ? '' : ' sans IA'}.`;
  }
}
