import type { FollowUpPlan, FollowUpStep } from '../services/follow-up-plans-api.service';

/** Plan de suivi d'essai : quatre étapes, la troisième propose d'autres biens, la dernière par e-mail. */
export function step(position: number, delayDays: number, p: Partial<FollowUpStep> = {}): FollowUpStep {
  return {
    position, delayDays, dueOn: '2027-01-0' + (2 + position), channel: 'WHATSAPP', category: 'FOLLOW_UP',
    templateName: 'lead_follow_up_' + position, text: 'Bonjour Salma, texte ' + position, status: 'PLANNED', ...p,
  };
}

export function plan(p: Partial<FollowUpPlan> = {}): FollowUpPlan {
  return {
    id: 7, dossierId: 12, clientName: 'Salma Berrada', agentName: 'Nadia', status: 'PROPOSED', language: 'fr',
    silentSince: '2026-12-28T10:00:00', createdAt: '2027-01-02T08:00:00', stopReason: null, stoppedByName: null, stoppedAt: null,
    steps: [
      step(1, 1), step(2, 3),
      step(3, 7, { category: 'OTHER_LISTINGS', templateName: 'lead_other_listings' }),
      step(4, 14, { channel: 'EMAIL', templateName: 'lead_follow_up_last' }),
    ],
    ...p,
  };
}
