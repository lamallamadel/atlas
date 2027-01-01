import { ChangeDetectionStrategy, ChangeDetectorRef, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subject, catchError, of, startWith, switchMap, tap } from 'rxjs';
import {
  DsBadgeComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsProgressBarComponent, DsSkeletonComponent, DsSwitchComponent,
  PageHeaderComponent,
} from '../../design-system';
import { AgentCard, AgentsApiService, AgentsView, agentPath } from '../../services/agents-api.service';
import { AGENT_STATES, AGENT_TEXTS, agentNotes, count, hardBlocked, lastChange, meterPercent, meterText, periodMonth, uncounted } from '../../utils/agents-view';
import { AgentSwitchService } from './agent-switch.service';
import { AGENT_STYLES } from './agents-ia.styles';

/**
 * Écran Agents IA de l'agence (SF-33, UC-AGT1) : une carte par agent IA ouvert, son état, ce qu'il
 * attend et la consommation du mois. L'administrateur allume et éteint ; le manager et l'accès
 * support lisent. Chaque carte mène à la page de l'agent IA : ses réglages, son essai (administrateur
 * et manager, UC-AGT2) et son historique.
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
          <div class="ag-note" role="note"><p>Seul l’administrateur allume, éteint et règle un agent IA. Vous lisez cet écran et vous pouvez lancer l’essai d’un agent IA.</p></div>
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
                      @if (texts[c.key].todoLink; as l) {
                        <a class="ag-link" [routerLink]="l.route" [queryParams]="l.query" [attr.aria-label]="l.label + ' : ' + c.name">{{ l.label }}</a>
                      }
                    } @else {
                      <span class="pro-muted">Rien à traiter</span>
                    }
                  </div>
                }
                <div class="ag-actions">
                  @if (c.preview && !v.support) {
                    <a class="ag-link" [routerLink]="path(c)" [queryParams]="{ onglet: 'essai' }" [attr.aria-label]="'Essayer ' + c.name">
                      <ds-icon name="eye" [size]="16" aria-hidden="true"></ds-icon>Essayer
                    </a>
                  }
                  <a class="ag-link" [routerLink]="path(c)" [attr.aria-label]="(v.editable ? 'Régler ' : 'Voir les réglages de ') + c.name">{{ v.editable ? 'Régler' : 'Voir les réglages' }}</a>
                </div>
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
  styles: [AGENT_STYLES],
})
export class AgentsIaComponent {
  private readonly api = inject(AgentsApiService);
  private readonly switches = inject(AgentSwitchService);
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

  path(card: AgentCard): string[] {
    return ['/pro/agents-ia', agentPath(card.key)];
  }

  /** Allumer est immédiat ; éteindre arrête des envois et se confirme. */
  toggle(card: AgentCard, on: boolean, sw: DsSwitchComponent): void {
    this.saving.set(card.key);
    this.switches
      .change(card, on)
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe((saved) => {
        this.saving.set(null);
        if (saved) { this.reload(); return; }
        // L'interrupteur garde son propre état : on le fait relire avant de le remettre sur la décision
        // enregistrée, sinon une case décochée par le clic resterait décochée à l'écran.
        this.cdr.detectChanges();
        sw.checked = card.enabled;
        this.cdr.detectChanges();
      });
  }
}
