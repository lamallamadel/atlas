import { plan, step } from '../testing/follow-up-plan.fixtures';
import { planStages, silentFor, stepConsent, stepsSummary } from './follow-up-plan-view';

describe('affichage d’un plan de suivi', () => {
  it('résume les étapes par canal', () => {
    expect(stepsSummary(plan().steps)).toBe('4 messages : J+1, J+3 et J+7 par WhatsApp, J+14 par e-mail');
    expect(stepsSummary([step(1, 1), step(2, 3)])).toBe('2 messages : J+1 et J+3 par WhatsApp');
    expect(stepsSummary([step(1, 2, { channel: 'EMAIL' })])).toBe('1 message : J+2 par e-mail');
    expect(stepsSummary([])).toBe('Aucun message');
  });

  it('dit depuis combien de jours le client se tait', () => {
    const now = new Date('2027-01-02T12:00:00');
    expect(silentFor('2026-12-28T10:00:00', now)).toBe('Sans réponse depuis 5 jours');
    expect(silentFor('2027-01-01T10:00:00', now)).toBe('Sans réponse depuis 1 jour');
    expect(silentFor('2027-01-02T10:00:00', now)).toBe('Sans réponse depuis moins d’un jour');
  });

  it('nomme l’accord dont dépend chaque étape', () => {
    expect(stepConsent(step(1, 1))).toBe('suivi de la demande');
    expect(stepConsent(step(3, 7, { category: 'OTHER_LISTINGS' }))).toBe('prospection');
  });

  it('frise : rien n’est en cours tant que le plan n’est pas validé', () => {
    expect(planStages(plan()).map((s) => s.state)).toEqual(['upcoming', 'upcoming', 'upcoming', 'upcoming']);
    expect(planStages(plan()).map((s) => s.label)).toEqual(['J+1', 'J+3', 'J+7', 'J+14']);
    const active = plan({ status: 'ACTIVE', steps: [step(1, 1, { status: 'SENT' }), step(2, 3), step(3, 14)] });
    expect(planStages(active).map((s) => s.state)).toEqual(['done', 'current', 'upcoming']);
  });
});
