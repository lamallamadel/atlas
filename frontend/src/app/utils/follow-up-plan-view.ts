import type { DsBadgeStatus, DsStage } from '../design-system';
import type { FollowUpChannel, FollowUpPlan, FollowUpPlanStatus, FollowUpStep } from '../services/follow-up-plans-api.service';

/** Textes et petits calculs de l'affichage d'un plan de suivi (SF-33, UC-AGT4). */

export const PLAN_BADGES: Record<FollowUpPlanStatus, { label: string; status: DsBadgeStatus }> = {
  PROPOSED: { label: 'Proposé', status: 'warning' },
  ACTIVE: { label: 'Actif', status: 'success' },
  PAUSED: { label: 'En pause', status: 'warning' },
  STOPPED: { label: 'Arrêté', status: 'neutral' },
  DONE: { label: 'Terminé', status: 'neutral' },
  DISMISSED: { label: 'Écarté', status: 'neutral' },
};

export const STEP_BADGES: Record<FollowUpStep['status'], { label: string; status: DsBadgeStatus }> = {
  PLANNED: { label: 'Prévue', status: 'info' },
  SENT: { label: 'Envoyée', status: 'success' },
  POSTPONED: { label: 'Reportée', status: 'warning' },
  SKIPPED: { label: 'Sautée', status: 'neutral' },
  FAILED: { label: 'Non envoyée', status: 'error' },
};

export const PLAN_CHANNELS: Record<FollowUpChannel, { label: string; by: string; icon: string }> = {
  WHATSAPP: { label: 'WhatsApp', by: 'par WhatsApp', icon: 'whatsapp' },
  EMAIL: { label: 'E-mail', by: 'par e-mail', icon: 'mail' },
  SMS: { label: 'SMS', by: 'par SMS', icon: 'send' },
};

export const PLAN_LANGUAGES: Record<FollowUpPlan['language'], string> = { fr: 'français', ar: 'arabe' };

/** Accord du client dont dépend l'étape (R-AGT-15, EX-AGT-069). */
export function stepConsent(step: FollowUpStep): string {
  return step.category === 'OTHER_LISTINGS' ? 'prospection' : 'suivi de la demande';
}

const list = (words: string[]) => (words.length < 2 ? words.join('') : `${words.slice(0, -1).join(', ')} et ${words[words.length - 1]}`);

/** « 4 messages : J+1, J+3 et J+7 par WhatsApp, J+14 par e-mail ». */
export function stepsSummary(steps: FollowUpStep[]): string {
  if (!steps.length) return 'Aucun message';
  const groups: { channel: FollowUpChannel; days: string[] }[] = [];
  for (const s of steps) {
    const last = groups[groups.length - 1];
    if (last?.channel === s.channel) last.days.push(`J+${s.delayDays}`);
    else groups.push({ channel: s.channel, days: [`J+${s.delayDays}`] });
  }
  const parts = groups.map((g) => `${list(g.days)} ${PLAN_CHANNELS[g.channel].by}`);
  return `${steps.length} message${steps.length > 1 ? 's' : ''} : ${parts.join(', ')}`;
}

/** « Sans réponse depuis 2 jours ». */
export function silentFor(since: string, now = new Date()): string {
  const days = Math.floor((now.getTime() - new Date(since).getTime()) / 86_400_000);
  if (days < 1) return 'Sans réponse depuis moins d’un jour';
  return `Sans réponse depuis ${days} jour${days > 1 ? 's' : ''}`;
}

/** Frise des étapes : parties, en cours (la prochaine d'un plan validé), à venir. */
export function planStages(plan: FollowUpPlan): DsStage[] {
  const next = plan.status === 'ACTIVE' || plan.status === 'PAUSED' ? plan.steps.findIndex((s) => s.status !== 'SENT' && s.status !== 'SKIPPED') : -1;
  return plan.steps.map((s, i) => ({
    label: `J+${s.delayDays}`,
    state: s.status === 'SENT' ? 'done' : i === next ? 'current' : 'upcoming',
  }));
}
