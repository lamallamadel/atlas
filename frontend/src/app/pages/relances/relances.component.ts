import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent,
  DsBadgeStatus,
  DsButtonComponent,
  DsCardComponent,
  DsEmptyStateComponent,
  DsFilterChipComponent,
  DsIconComponent,
  DsSkeletonComponent,
  DsToastService,
  PageHeaderComponent,
} from '../../design-system';
import { AnnonceBuyerMatchesApiService, BuyerMatch, ReplyIntent } from '../../services/annonce-buyer-matches-api.service';
import { TaskApiService } from '../../services/task-api.service';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { leadSourceLabel } from '../../utils/lead-source';
import { BuyerInboxApiService, BuyerInboxItem, BuyerInboxResponse, DayTask, InboxSection, toBuyerMatch, waitingCount } from '../../services/buyer-inbox-api.service';
import { REPLY_LABELS } from '../../components/annonce-buyer-matches.component';
import { AnnoncePitchComposerComponent } from '../../components/annonce-pitch-composer.component';
import { AnnonceVisitPlannerComponent } from '../../components/annonce-visit-planner.component';
import { FollowUpPlanDismissService } from '../../components/follow-up-plan/follow-up-plan-dismiss.service';
import { FollowUpInbox, FollowUpPlan, FollowUpPlansApiService } from '../../services/follow-up-plans-api.service';
import { silentFor, stepsSummary } from '../../utils/follow-up-plan-view';

export const SECTION_INFO: Record<InboxSection, { title: string; empty: string; icon: string }> = {
  FOLLOW_UP: { title: 'À relancer', empty: 'Aucune relance en attente.', icon: 'clock' },
  VISIT_TO_PLAN: { title: 'Visites à planifier', empty: 'Aucune visite demandée en attente.', icon: 'calendar' },
  RECENT_REPLY: { title: 'Réponses récentes', empty: 'Aucune réponse ces 7 derniers jours.', icon: 'whatsapp' },
  UPCOMING_VISIT: { title: 'Visites prévues', empty: 'Aucune visite prévue.', icon: 'check' },
};
/** Réponses aux biens proposés ; les visites prévues sont dans les rendez-vous de la semaine. */
export const SECTIONS: InboxSection[] = ['FOLLOW_UP', 'VISIT_TO_PLAN', 'RECENT_REPLY'];

/** « attend depuis 26 h », « depuis 3 j ». */
export function waitingLabel(since: string | null, now = new Date()): string | null {
  if (!since) return null;
  const hours = Math.floor((now.getTime() - new Date(since).getTime()) / 3_600_000);
  if (hours < 1) return "depuis moins d'une heure";
  return hours < 48 ? `depuis ${hours} h` : `depuis ${Math.floor(hours / 24)} j`;
}

type OpenPanel = { matchId: number; kind: 'follow-up' | 'plan' };

/**
 * Relances : tout ce qui attend l'agent, par ordre d'urgence. Nouveaux clients sans réponse, tâches
 * du jour, réponses aux biens proposés, plans de suivi à valider (SF-33), clients sans nouvelles,
 * puis les rendez-vous de la semaine.
 */
@Component({
  selector: 'app-relances',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe,
    NgTemplateOutlet,
    RouterLink,
    WriteActionDirective,
    DsBadgeComponent,
    DsButtonComponent,
    DsCardComponent,
    DsEmptyStateComponent,
    DsFilterChipComponent,
    DsIconComponent,
    DsSkeletonComponent,
    PageHeaderComponent,
    AnnoncePitchComposerComponent,
    AnnonceVisitPlannerComponent,
  ],
  templateUrl: './relances.component.html',
  styleUrls: ['./relances.component.scss'],
})
export class RelancesComponent implements OnInit {
  private readonly api = inject(BuyerInboxApiService);
  private readonly matchesApi = inject(AnnonceBuyerMatchesApiService);
  private readonly toast = inject(DsToastService);

  readonly sections = SECTIONS;
  readonly info = SECTION_INFO;
  readonly waitingLabel = waitingLabel;
  readonly toBuyerMatch = toBuyerMatch;

  private readonly tasksApi = inject(TaskApiService);
  readonly day = signal<BuyerInboxResponse | null>(null);
  readonly sourceLabel = leadSourceLabel;
  readonly tel = (phone: string) => `tel:${phone.replace(/\s+/g, '')}`;
  readonly items = signal<BuyerInboxItem[]>([]);
  readonly counts = signal<BuyerInboxResponse['counts']>({});
  readonly mine = signal(true);
  readonly loading = signal(true);
  readonly loadError = signal(false);
  readonly open = signal<OpenPanel | null>(null);
  readonly busyId = signal<number | null>(null);

  private readonly plansApi = inject(FollowUpPlansApiService);
  private readonly dismissal = inject(FollowUpPlanDismissService);
  /** `null` : module fermé pour l'agence, rôle sans accès ou lecture échouée ; le bloc n'existe pas. */
  readonly plans = signal<FollowUpInbox | null>(null);
  readonly busyPlan = signal<number | null>(null);
  readonly silentFor = silentFor;
  readonly stepsSummary = stepsSummary;

  readonly total = computed(() => {
    const d = this.day();
    return SECTIONS.reduce((n, s) => n + (this.counts()[s] ?? 0), 0)
      + (d?.unanswered?.length ?? 0) + (d?.tasks?.length ?? 0) + (d?.silent?.length ?? 0) + (d?.appointments?.length ?? 0)
      + (this.plans()?.plans.length ?? 0);
  });
  readonly urgent = computed(() => waitingCount(this.counts()));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(false);
    this.api.inbox(this.mine()).subscribe({
      next: (r) => {
        this.day.set(r);
        this.items.set(r.items);
        this.counts.set(r.counts);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadError.set(true);
      },
    });
    this.loadPlans();
  }

  /** Les plans se lisent à part : leur absence ne vide pas la liste du jour. */
  loadPlans(): void {
    this.plansApi.toValidate(this.mine()).subscribe({
      next: (r) => this.plans.set(r),
      error: () => this.plans.set(null),
    });
  }

  dismissPlan(p: FollowUpPlan): void {
    if (this.busyPlan() !== null) return;
    this.busyPlan.set(p.id);
    this.dismissal.dismiss(p).subscribe((outcome) => {
      this.busyPlan.set(null);
      if (outcome !== 'kept') this.loadPlans();
    });
  }

  setMine(mine: boolean): void {
    if (this.mine() === mine) return;
    this.mine.set(mine);
    this.open.set(null);
    this.load();
  }

  itemsOf(section: InboxSection): BuyerInboxItem[] {
    return this.items().filter((i) => i.section === section);
  }

  replyLabel(intent: ReplyIntent | null): { label: string; status: DsBadgeStatus } | null {
    return intent ? REPLY_LABELS[intent] ?? REPLY_LABELS.AUTRE : null;
  }

  /** Depuis quand le client attend (ou depuis quand il est silencieux). */
  waitingSince(i: BuyerInboxItem): string | null {
    if (i.section === 'FOLLOW_UP') {
      return i.followUpKind === 'AGENT_REPLY_DUE' ? i.replyAt : i.pitchedAt;
    }
    return i.section === 'VISIT_TO_PLAN' ? i.replyAt : null;
  }

  isOpen(i: BuyerInboxItem, kind: OpenPanel['kind']): boolean {
    const o = this.open();
    return !!o && o.matchId === i.matchId && o.kind === kind;
  }

  toggle(i: BuyerInboxItem, kind: OpenPanel['kind']): void {
    this.open.set(this.isOpen(i, kind) ? null : { matchId: i.matchId, kind });
  }

  match(i: BuyerInboxItem): BuyerMatch {
    return toBuyerMatch(i);
  }

  completeTask(t: DayTask): void {
    this.busyTask.set(t.id);
    this.tasksApi.complete(t.id).subscribe({
      next: () => { this.busyTask.set(null); this.load(); },
      error: () => { this.busyTask.set(null); this.toast.error('La tâche n’a pas pu être terminée'); },
    });
  }
  readonly busyTask = signal<number | null>(null);

  followUpDone(i: BuyerInboxItem): void {
    this.busyId.set(i.matchId);
    this.matchesApi.followUpDone(i.annonceId, i.matchId).subscribe({
      next: () => {
        this.busyId.set(null);
        this.load();
      },
      error: () => {
        this.busyId.set(null);
        this.toast.error("L'opération a échoué");
      },
    });
  }

  /** Après un envoi ou une planification : la ligne change de section. */
  done(): void {
    this.open.set(null);
    this.load();
  }
}
