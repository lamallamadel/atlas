import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AiOverview, AiProposal, AiProposalsApiService, FollowUpDraft } from '../../services/ai-proposals-api.service';
import type { BuyerMatch } from '../../services/annonce-buyer-matches-api.service';
import type { AssistantAction } from '../../services/assistant-api.service';
import { AuthService } from '../../services/auth.service';
import { CriteriaSuggestion, DossierMatchingApiService } from '../../services/dossier-matching-api.service';
import { FollowUpOverview, FollowUpPlansApiService } from '../../services/follow-up-plans-api.service';
import { EVIDENCE_LEVELS } from '../../utils/ai-view';
import { AnnoncePitchComposerComponent } from '../annonce-pitch-composer.component';
import { AssistantActionCardComponent } from '../assistant-action-card.component';
import { DossierCriteriaFormComponent, suggestionLines } from '../dossier-workspace/dossier-criteria-form.component';
import { FollowUpPlanCardComponent } from '../follow-up-plan/follow-up-plan-card.component';

const KINDS: Record<AiProposal['kind'], string> = { CRITERIA: 'Critères de recherche', FOLLOW_UP: 'Relance' };

/**
 * Onglet « IA » d'un dossier (SF-27, A13) : ce qu'Atlas a préparé seul et les cartes d'Atlas IA de
 * l'utilisateur. Reprendre une proposition ouvre l'écran habituel, rempli ; l'agent enregistre ou envoie.
 */
@Component({
  selector: 'app-dossier-ai',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    AnnoncePitchComposerComponent, AssistantActionCardComponent, DatePipe, DossierCriteriaFormComponent, DsBadgeComponent,
    DsButtonComponent, DsCardComponent, DsSkeletonComponent, FollowUpPlanCardComponent, RouterLink, WriteActionDirective,
  ],
  template: `
    <div class="ai" data-testid="dossier-ai">
      @if (followUp(); as f) {
        @if (f.plan; as plan) {
          <app-follow-up-plan-card [plan]="plan" [enabled]="f.enabled" (changed)="loadPlan(dossierId())"></app-follow-up-plan-card>
        }
      }
      @if (failed()) {
        <p class="ai-muted" role="alert">Les propositions n’ont pas pu être lues.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="load(dossierId())">Réessayer</ds-button>
      } @else if (overview(); as o) {
        @if (!o.enabled) {
          <p class="ai-muted">
            L’IA est coupée pour votre agence : Atlas ne prépare rien ici.
            @if (admin) { <a routerLink="/pro/parametres/mcp" [queryParams]="{ onglet: 'ia' }">Régler l’IA de l’agence</a> }
            @else { Votre administrateur peut l’allumer. }
          </p>
        }

        <section aria-labelledby="ai-waiting">
          <h2 class="ai-title" id="ai-waiting">En attente</h2>
          @for (p of waiting(); track p.id) {
            <ds-card [pad]="true" elevation="xs">
              <article class="ai-item">
                <h3>{{ kinds[p.kind] }}</h3>
                <p class="ai-muted">{{ p.reason }} · {{ p.createdAt | date: 'dd/MM/yyyy à HH:mm' }}</p>
                @if (p.kind === 'CRITERIA') {
                  <dl class="ai-lines">
                    @for (l of lines(p); track l.field) {
                      <div>
                        <dt>{{ l.label }}</dt>
                        <dd>{{ l.value }} @if (l.level; as lv) { <ds-badge size="sm" [status]="levels[lv].badge">{{ levels[lv].label }}</ds-badge> }
                          @if (l.evidence) { <q>{{ l.evidence }}</q> }</dd>
                      </div>
                    }
                  </dl>
                } @else if (draft(p).message; as m) {
                  <p class="ai-draft">{{ m }}</p>
                }
                <div class="ai-actions">
                  @if (p.kind === 'CRITERIA') {
                    <ds-button appWriteAction size="sm" variant="marine" [disabled]="busy()" (dsClick)="decide(p, true)">Reprendre dans le formulaire</ds-button>
                  } @else if (p.annonceId) {
                    <ds-button appWriteAction size="sm" variant="marine" [disabled]="busy()" (dsClick)="decide(p, true)">Relire et envoyer</ds-button>
                  } @else {
                    <ds-button appWriteAction size="sm" variant="marine" [disabled]="busy()" (dsClick)="decide(p, true)">C’est fait</ds-button>
                  }
                  <ds-button appWriteAction size="sm" variant="ghost" [disabled]="busy()" (dsClick)="decide(p, false)">Écarter</ds-button>
                </div>
              </article>
            </ds-card>
          } @empty {
            <p class="ai-muted">Rien en attente. Atlas propose ici les critères lus dans les nouveaux messages, et {{ followUp()?.enabled ? 'un plan de suivi' : 'une relance' }} après 3 jours sans nouvelles.</p>
          }
          @for (a of cards(false); track a.id) {
            <app-assistant-action-card [action]="a" (changed)="updateCard($event)"></app-assistant-action-card>
          }
        </section>

        @if (criteria(); as c) {
          <ds-card [pad]="true">
            <h2 class="ai-title">Projet du client</h2>
            <app-dossier-criteria-form [dossierId]="dossierId()" [prefill]="c" (saved)="criteria.set(null)"></app-dossier-criteria-form>
          </ds-card>
        }
        @if (composer(); as c) {
          <ds-card [pad]="true">
            <h2 class="ai-title">Relance</h2>
            <app-annonce-pitch-composer [annonceId]="c.annonceId" [match]="c.match" purpose="FOLLOW_UP" [prepared]="c.message"
              (sent)="composer.set(null)" (closed)="composer.set(null)"></app-annonce-pitch-composer>
          </ds-card>
        }

        @if (decided().length || cards(true).length) {
          <section aria-labelledby="ai-done">
            <h2 class="ai-title" id="ai-done">Déjà traité</h2>
            <ul class="ai-done">
              @for (p of decided(); track p.id) {
                <li>
                  <span>{{ kinds[p.kind] }} · {{ p.createdAt | date: 'dd/MM/yyyy' }}</span>
                  <ds-badge size="sm" [status]="p.status === 'ACCEPTED' ? 'success' : 'neutral'">{{ p.status === 'ACCEPTED' ? 'Reprise' : 'Écartée' }}</ds-badge>
                </li>
              }
              @for (a of cards(true); track a.id) {
                <li>
                  <span>{{ a.summary }}</span>
                  <ds-badge size="sm" [status]="a.status === 'FAITE' ? 'success' : 'neutral'">{{ a.status === 'FAITE' ? 'Faite' : 'Annulée' }}</ds-badge>
                </li>
              }
            </ul>
          </section>
        }
      } @else {
        <ds-skeleton height="160px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .ai, section { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ai { gap: var(--ds-space-5); }
    .ai-title { margin: 0; font-size: 1.125rem; font-weight: 600; color: var(--ds-text); }
    .ai-item h3 { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .ai-muted { margin: 4px 0 0; font-size: 14px; line-height: 1.5; color: var(--ds-text-muted); max-width: 72ch; }
    .ai-lines { display: grid; gap: var(--ds-space-2); margin: var(--ds-space-3) 0 0; }
    .ai-lines dt { font-size: 12px; color: var(--ds-text-muted); }
    .ai-lines dd { margin: 0; font-weight: 600; color: var(--ds-text); overflow-wrap: anywhere; }
    .ai-lines q { display: block; font-weight: 400; font-size: 14px; color: var(--ds-text-muted); }
    .ai-draft { margin: var(--ds-space-3) 0 0; white-space: pre-line; color: var(--ds-text); max-width: 72ch; }
    .ai-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .ai-done { list-style: none; margin: 0; padding: 0; }
    .ai-done li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--ds-space-2); padding: 10px 0; border-top: 1px solid var(--ds-divider); color: var(--ds-text); }
  `],
})
export class DossierAiComponent {
  readonly dossierId = input.required<number>();

  private readonly api = inject(AiProposalsApiService);
  private readonly matching = inject(DossierMatchingApiService);
  private readonly toast = inject(DsToastService);

  readonly admin = inject(AuthService).hasRole('ADMIN');
  readonly kinds = KINDS;
  readonly levels = EVIDENCE_LEVELS;
  private readonly plans = inject(FollowUpPlansApiService);
  readonly overview = signal<AiOverview | null>(null);
  /** `null` : module fermé pour l'agence ou lecture échouée ; la carte du plan n'existe pas. */
  readonly followUp = signal<FollowUpOverview | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly criteria = signal<CriteriaSuggestion | null>(null);
  readonly composer = signal<{ annonceId: number; match: BuyerMatch; message: string } | null>(null);
  readonly waiting = computed(() => (this.overview()?.proposals ?? []).filter((p) => p.status === 'PROPOSED'));
  readonly decided = computed(() => (this.overview()?.proposals ?? []).filter((p) => p.status !== 'PROPOSED'));

  constructor() {
    effect(() => this.load(this.dossierId()));
    effect(() => this.loadPlan(this.dossierId()));
  }

  loadPlan(id: number): void {
    this.plans.of(id).subscribe({ next: (f) => this.followUp.set(f), error: () => this.followUp.set(null) });
  }

  load(id: number): void {
    this.failed.set(false);
    this.api.list(id).subscribe({ next: (o) => this.overview.set(o), error: () => this.failed.set(true) });
  }

  cards(finished: boolean): AssistantAction[] {
    return (this.overview()?.actions ?? []).filter((a) => (a.status !== 'PROPOSEE') === finished);
  }

  lines(p: AiProposal) {
    return suggestionLines(p.content as CriteriaSuggestion);
  }

  draft(p: AiProposal): FollowUpDraft {
    return p.content as FollowUpDraft;
  }

  updateCard(card: AssistantAction): void {
    this.overview.update((o) => o && { ...o, actions: o.actions.map((a) => (a.id === card.id ? card : a)) });
  }

  decide(p: AiProposal, accept: boolean): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.decide(this.dossierId(), p.id, accept).subscribe({
      next: (done) => {
        this.busy.set(false);
        this.overview.update((o) => o && { ...o, proposals: o.proposals.map((x) => (x.id === done.id ? done : x)) });
        if (accept) this.open(p);
      },
      error: () => {
        this.busy.set(false);
        this.toast.error('La décision n’a pas pu être enregistrée.');
        this.load(this.dossierId());
      },
    });
  }

  private open(p: AiProposal): void {
    if (p.kind === 'CRITERIA') {
      this.criteria.set(p.content as CriteriaSuggestion);
      return;
    }
    const annonceId = p.annonceId;
    if (annonceId === null) return;
    this.matching.choose(this.dossierId(), annonceId).subscribe({
      next: (match) => this.composer.set({ annonceId, match, message: this.draft(p).message ?? '' }),
      error: () => this.toast.error('L’envoi n’a pas pu s’ouvrir. Relancez ce client depuis l’onglet Suivi.'),
    });
  }
}
