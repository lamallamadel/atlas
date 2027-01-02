import type { DsBadgeStatus, DsIconName } from '../design-system';
import type { DsTimelineEvent } from '../design-system';
import type { AgentBlocker, AgentCard, AgentChange, AgentHistoryEntry, AgentKey, AgentMeter, AgentState } from '../services/agents-api.service';

/** Textes de l'écran Agents IA (SF-33). Le serveur rend des codes, l'écran les dit en français. */

export const AGENT_STATES: Record<AgentState, { label: string; status: DsBadgeStatus }> = {
  ON: { label: 'Allumé', status: 'success' },
  ON_NO_AI: { label: 'Allumé sans IA', status: 'info' },
  OFF: { label: 'Éteint', status: 'neutral' },
  WAITING: { label: 'En attente', status: 'warning' },
  BLOCKED: { label: 'Bloqué', status: 'error' },
};

export interface AgentText {
  icon: DsIconName;
  /** Ce que l'agent IA fait. */
  does: string;
  /** Ce qu'il ne fait jamais. */
  never: string;
  /** Ce qui se passe quand on l'éteint, dit dans la demande de confirmation. */
  off: string;
  /** Libellé de chaque chiffre, par code rendu par le serveur. */
  figures: Record<string, string | undefined>;
  /** Ce qui attend un membre de l'agence ; `null` : cet agent IA ne laisse rien en file. */
  todo: string | null;
  /** Où traiter ce qui attend, quand une page le liste. */
  todoLink?: { label: string; route: string; query?: Record<string, string> };
  /** Ce que l'agent IA contrôle et quand, dit sur sa page de réglages. */
  facts?: { label: string; value: string }[];
  /** Titre de ce bloc ; par défaut « Ce qu’il contrôle ». */
  factsTitle?: string;
  /** Phrase sous ce titre. */
  factsNote?: string;
}

export const AGENT_TEXTS: Record<AgentKey, AgentText> = {
  PORTAL: {
    icon: 'globe',
    does: 'Répond aux visiteurs avec ce qui est écrit sur vos annonces, et vous transmet ceux qui demandent à être recontactés.',
    never: 'Ne donne jamais l’adresse exacte ni le nom d’un propriétaire, et ne parle jamais de remise.',
    off: 'L’assistant disparaît de votre domaine ; le formulaire de contact de chaque annonce reste.',
    figures: { CONVERSATIONS: 'Conversations', HANDOFFS: 'Visiteurs transmis', HANDOFF_VISITS: 'Devenus visite' },
    todo: 'visiteurs transmis à lire',
  },
  FOLLOW_UP: {
    icon: 'send',
    does: 'Propose un plan de quatre messages quand un client ne répond plus. Vous validez le plan entier en un clic.',
    never: 'N’envoie rien avant votre validation, et s’arrête dès que le client répond ou écrit «\u00a0stop\u00a0».',
    off: 'Les étapes prévues des plans de suivi en cours ne partiront pas.',
    figures: { PLANS_PROPOSED: 'Plans proposés', PLANS_VALIDATED: 'Plans validés', PLANS_STOPPED_BY_REPLY: 'Arrêtés par une réponse' },
    todo: 'plans de suivi à valider',
    todoLink: { label: 'Voir les plans', route: '/pro/relances' },
  },
  VALUATION: {
    icon: 'gauge',
    does: 'Calcule une fourchette à partir des annonces comparables et prépare l’avis de valeur en PDF, à vos couleurs.',
    never: 'Ne présente jamais un prix affiché comme un prix de vente, et ne cite aucun autre annonceur.',
    off: 'Plus aucune estimation ne peut être demandée.',
    figures: { VALUATIONS: 'Estimations', VALUATIONS_WITHOUT_FIGURE: 'Sans chiffre', VALUATION_PDFS: 'Avis de valeur en PDF' },
    todo: null,
    factsTitle: 'Calcul',
    factsNote: 'Le calcul est le même pour toutes les agences et ne se règle pas : il garde la version des règles avec chaque estimation.',
    facts: [
      { label: 'Comparables', value: 'Annonces publiées de même type et de même transaction, dans la même ville, une par bien, mises à jour depuis 12 mois au plus' },
      { label: 'Zone', value: 'Le quartier ; la ville quand vous élargissez, s’il y a moins de trois annonces comparables dans le quartier' },
      { label: 'Corrections', value: 'Surface, étage, état : règles fixes, version 1' },
      { label: 'Fiabilité', value: 'Bonne à partir de 8 comparables dans le quartier, Moyenne de 3 à 7, Faible à l’échelle de la ville' },
      { label: 'Sous trois comparables', value: 'Aucun chiffre : ni fourchette, ni médiane, ni fiabilité' },
    ],
  },
  SYNDICATION: {
    icon: 'megaphone',
    does: 'Contrôle chaque annonce avant le flux et surveille la lecture des flux par les portails.',
    never: 'Ne modifie et ne dépublie jamais une annonce de lui-même.',
    off: 'Plus aucune annonce n’est contrôlée et les flux ne sont plus surveillés.',
    figures: { LISTINGS_CHECKED: 'Annonces contrôlées', ALERTS_OPEN: 'Alertes ouvertes', ALERTS_FIXED: 'Alertes corrigées' },
    todo: 'alertes de diffusion',
    todoLink: { label: 'Voir les alertes', route: '/pro/annonces', query: { onglet: 'alertes' } },
    facts: [
      { label: 'À chaque enregistrement d’une annonce publiée', value: 'Champs vides dans vos flux, photos, doublons dans votre agence, prix très au-dessus ou très en dessous de la fourchette du quartier' },
      { label: 'Chaque nuit', value: 'Flux non lu depuis 48 heures, bien vendu ou loué encore publié, annonce sans demande depuis 30 jours' },
      { label: 'Ce qu’il ne fait pas', value: 'Aucune alerte ne modifie ni ne dépublie une annonce' },
    ],
  },
};

interface BlockerText {
  /** Le prérequis, dit comme ce qui est attendu. */
  waits: string;
  action: string | null;
  /** Page de l'espace Pro où lever le prérequis ; `null` : rien à faire depuis l'écran. */
  route: string | null;
}

const BLOCKERS: Record<AgentBlocker, BlockerText> = {
  MODULE_OFF: { waits: 'module ouvert par l’équipe Atlas', action: null, route: null },
  SUSPENDED: { waits: 'agence rétablie', action: null, route: null },
  READ_ONLY: { waits: 'abonnement régularisé', action: 'Voir l’abonnement', route: '/pro/parametres/abonnement' },
  PLAN: { waits: 'forfait Agence', action: 'Voir les forfaits', route: '/pro/parametres/abonnement' },
  WHATSAPP_NOT_LINKED: { waits: 'WhatsApp relié à l’agence', action: 'Relier WhatsApp', route: '/pro/parametres/integrations/whatsapp' },
  TEMPLATE_NOT_APPROVED: { waits: 'modèles de message approuvés par Meta', action: 'Voir les modèles', route: '/pro/parametres/modeles-whatsapp' },
  AI_ANNEX: { waits: 'annexe IA acceptée par l’administrateur', action: 'Lire l’annexe IA', route: '/pro/parametres/agence' },
  AI_QUOTA: { waits: 'quota d’IA du mois', action: null, route: null },
  AI_TEST: { waits: 'jeu d’essai réussi', action: null, route: null },
  AI_TRIAL: { waits: 'fin de l’essai', action: 'Voir les forfaits', route: '/pro/parametres/abonnement' },
};

/** Bloque tout l'agent IA, par opposition à ce qui ne retient que son IA. */
const AI_ONLY: readonly AgentBlocker[] = ['AI_ANNEX', 'AI_QUOTA', 'AI_TRIAL', 'AI_TEST'];
const STOPS: readonly AgentBlocker[] = ['MODULE_OFF', 'SUSPENDED', 'READ_ONLY', 'PLAN'];

export interface AgentNote {
  tone: 'error' | 'warning' | 'plain';
  text: string;
  /** Liens vers la page où lever chaque prérequis ; vides pour qui ne peut rien y changer. */
  links: { label: string; route: string }[];
}

function waits(card: AgentCard, b: AgentBlocker): string {
  return b === 'PLAN' && card.planRequired ? `forfait ${card.planRequired}` : BLOCKERS[b].waits;
}

function links(list: AgentBlocker[], editable: boolean): AgentNote['links'] {
  if (!editable) return [];
  const seen = new Set<string>();
  return list.flatMap((b) => {
    const t = BLOCKERS[b];
    if (!t.action || !t.route || seen.has(t.route)) return [];
    seen.add(t.route);
    return [{ label: t.action, route: t.route }];
  });
}

/** Ce que la carte dit de ses prérequis, du plus bloquant au moins bloquant. */
export function agentNotes(card: AgentCard, editable: boolean): AgentNote[] {
  const notes: AgentNote[] = [];
  const whole = card.blockers.filter((b) => !AI_ONLY.includes(b));
  if (whole.length) {
    notes.push({
      tone: whole.some((b) => STOPS.includes(b)) ? 'error' : 'warning',
      text: `Cet agent IA attend : ${whole.map((b) => waits(card, b)).join(', ')}.`,
      links: links(whole, editable),
    });
  }
  // L'IA n'est retenue que pour un agent IA qui marche : sinon la ligne du dessus suffit.
  if (card.state === 'ON_NO_AI' && card.blockers.includes('AI_ANNEX')) {
    notes.push({
      tone: 'plain',
      text: `L’IA de cet agent attend : ${BLOCKERS.AI_ANNEX.waits}. En attendant, il marche sans IA.`,
      links: links(['AI_ANNEX'], editable),
    });
  }
  if (card.state === 'ON_NO_AI' && card.blockers.includes('AI_QUOTA')) {
    notes.push({ tone: 'warning', text: 'Quota d’IA du mois atteint : cet agent IA continue sans IA.', links: [] });
  }
  // Agence en essai : l'estimation marche, sans IA générative (EX-AGT-128).
  if (card.state === 'ON_NO_AI' && card.blockers.includes('AI_TEST')) {
    notes.push({tone: 'plain', text: 'L’agent continue sans IA. Lancez le jeu d’essai dans ses réglages et vérifiez les réponses.', links: []});
  }
  if (card.state === 'ON_NO_AI' && card.blockers.includes('AI_TRIAL')) {
    notes.push({
      tone: 'plain',
      text: 'Pendant l’essai, cet agent IA marche sans IA : l’argumentaire est le texte d’Atlas.',
      links: links(['AI_TRIAL'], editable),
    });
  }
  return notes;
}

/** Pourquoi le contrôle écarte un texte du jeu d'essai. */
const TRIAL_REASONS: Record<string, string> = {
  NO_ANSWER: 'le modèle n’a pas répondu, l’essai s’est arrêté là',
  NUMBER: 'le texte cite un chiffre absent du bien',
  AMOUNT: 'le texte cite un nombre absent du calcul',
  CONTACT: 'le texte contient un lien, un contact ou un chiffre interdit',
  ADVERTISER: 'le texte cite un autre annonceur ou un portail',
  LANGUAGE: 'le texte n’est pas dans la langue demandée',
  FORMAT: 'il manque un titre court ou une description',
  LENGTH: 'le texte est vide ou trop long',
};

export function trialReason(reason: string | null): string {
  return reason ? (TRIAL_REASONS[reason] ?? 'le contrôle écarte ce texte') : '';
}

/** Un interrupteur que rien, côté agence, ne peut débloquer reste figé. */
export function hardBlocked(card: AgentCard): boolean {
  return card.blockers.some((b) => STOPS.includes(b));
}

/** Aucun des trois chiffres n'est encore compté par le serveur. */
export function uncounted(card: AgentCard): boolean {
  return card.figures.every((f) => f.value === null);
}

const NUMBER = new Intl.NumberFormat('fr-FR');
const MONTH = new Intl.DateTimeFormat('fr-FR', { month: 'long', timeZone: 'UTC' });
const DAY = new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
const spaces = (s: string) => s.replace(/[\u202f\u00a0]/g, ' ');

export function count(n: number | null): string {
  return n === null ? '—' : spaces(NUMBER.format(n));
}

/** `2026-12` → « décembre ». */
export function periodMonth(period: string): string {
  const [y, m] = period.split('-').map(Number);
  return y && m ? MONTH.format(new Date(Date.UTC(y, m - 1, 1))) : period;
}

export function meterText(m: AgentMeter): string {
  return m.limit === null ? `${count(m.used)}, sans plafond` : `${count(m.used)} sur ${count(m.limit)}`;
}

export function meterPercent(m: AgentMeter): number {
  return m.limit ? Math.min(100, Math.round((m.used / m.limit) * 100)) : 0;
}

export function lastChange(card: AgentCard): string | null {
  if (!card.changedAt) return null;
  const when = new Date(card.changedAt);
  const day = Number.isNaN(when.getTime()) ? null : spaces(DAY.format(when));
  return [card.changedByName, day].filter(Boolean).join(', ') || null;
}

/** Ce que dit chaque état, en une phrase, sur la page d'un agent IA. */
export const AGENT_STATE_LINES: Record<AgentState, string> = {
  ON: 'Il travaille pour votre agence, avec IA.',
  ON_NO_AI: 'Il travaille pour votre agence, sans IA.',
  OFF: 'Il ne fait rien tant que l’administrateur ne l’allume pas.',
  WAITING: 'L’administrateur l’a allumé. Il démarrera seul dès que ses prérequis seront levés.',
  BLOCKED: 'Il est à l’arrêt, quoi que l’agence ait réglé.',
};

const CHANGES: Record<AgentChange, string> = {
  SWITCHED_ON: 'Agent IA allumé',
  SWITCHED_OFF: 'Agent IA éteint',
  AI_ON: 'IA allumée',
  AI_OFF: 'IA coupée',
  DAILY_CAP: 'Plafond du jour réglé',
  ARABIC_ON: 'Arabe proposé sur votre domaine',
  ARABIC_OFF: 'Arabe retiré de votre domaine',
};
const MOMENT = new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'long', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/** Lignes de l'historique pour la chronologie du design system. */
export function historyEvents(entries: AgentHistoryEntry[]): DsTimelineEvent[] {
  return entries.map((e) => {
    const when = e.at ? new Date(e.at) : null;
    return {
      date: e.at ?? '',
      dateDisplay: when && !Number.isNaN(when.getTime()) ? spaces(MOMENT.format(when)) : 'Date inconnue',
      title: e.change === 'DAILY_CAP' && e.value ? `Plafond du jour réglé à ${e.value} conversations` : (CHANGES[e.change] ?? e.change),
      description: e.by ? `Par ${e.by}` : 'Par l’administrateur de l’agence',
      variant: e.change === 'SWITCHED_ON' || e.change === 'AI_ON' || e.change === 'ARABIC_ON' ? 'marine' : 'muted',
    };
  });
}

/** Message du serveur après un refus, dit sans son code. */
export function agentRefusal(error: unknown): string {
  const detail = (error as { error?: { detail?: unknown } })?.error?.detail;
  const text = typeof detail === 'string' ? detail : '';
  if (text.startsWith('AGENT_BLOCKED')) return 'Cet agent IA est bloqué : il ne peut pas être allumé pour le moment.';
  if (text.startsWith('AGENT_ADMIN_ONLY')) return 'Seul l’administrateur de l’agence allume ou éteint un agent IA.';
  if (text.startsWith('FEATURE_DISABLED')) return 'Cet agent IA n’est pas ouvert pour votre agence.';
  if (text.startsWith('AGENT_SETTINGS')) return 'Ce réglage n’est pas accepté. Vérifiez la valeur saisie.';
  if (text.startsWith('SUBSCRIPTION_READ_ONLY')) return 'Votre abonnement est en lecture seule : les agents IA sont à l’arrêt.';
  return 'Le changement n’a pas pu être enregistré. Réessayez dans un instant.';
}
