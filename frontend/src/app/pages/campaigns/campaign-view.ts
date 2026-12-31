import { DsBadgeStatus, DsChoice } from '../../design-system';
import { statusLabel } from '../../utils/activity-view';
import { Campaign, CampaignChannel, CampaignGoalMetric, CampaignRequest, CampaignSend, CampaignState } from '../../services/people-api.service';

/** Canaux d'une campagne : libellés des canaux d'un dossier (`utils/lead-source.ts`), plus ce qu'une campagne ajoute. */
export const CAMPAIGN_CHANNELS: (DsChoice & { value: CampaignChannel })[] = [
  { value: 'EVENT', label: 'Salon ou événement', description: 'Salon, portes ouvertes, journée de lancement' },
  { value: 'SOCIAL_MEDIA', label: 'Réseaux sociaux', description: 'Publications et annonces sur les réseaux' },
  { value: 'PORTAL', label: 'Portail d’annonces', description: 'Annonces diffusées sur les portails immobiliers' },
  { value: 'ADVERTISING', label: 'Publicité', description: 'Affichage, presse, radio, annonces payantes' },
  { value: 'WEB', label: 'Site web', description: 'Formulaires du site de l’agence' },
  { value: 'PHONE', label: 'Téléphone', description: 'Appels reçus ou passés par l’agence' },
  { value: 'REFERRAL', label: 'Recommandation', description: 'Parrainage et bouche-à-oreille' },
  { value: 'WALK_IN', label: 'Visite en agence', description: 'Personnes passées à l’agence' },
  { value: 'OTHER', label: 'Autre', description: 'Une action qui ne rentre dans aucun canal' },
];

/** Campagnes créées avant qu'on leur demande un canal. */
export const NO_CHANNEL = 'Canal non renseigné';

export function channelLabel(code: CampaignChannel | null): string {
  return CAMPAIGN_CHANNELS.find((c) => c.value === code)?.label ?? NO_CHANNEL;
}

/** Un objectif vise l'un des trois chiffres d'une campagne : libellé, singulier, pluriel. */
export const CAMPAIGN_GOALS: Record<CampaignGoalMetric, [string, string, string]> = {
  LEADS: ['Leads', 'lead', 'leads'],
  QUALIFIED: ['Leads qualifiés', 'lead qualifié', 'leads qualifiés'],
  WON: ['Leads gagnés', 'lead gagné', 'leads gagnés'],
};

export const STATE_VIEW: Record<CampaignState, { label: string; badge: DsBadgeStatus }> = {
  ACTIVE: { label: 'En cours', badge: 'active' },
  UPCOMING: { label: 'À venir', badge: 'draft' },
  ENDED: { label: 'Terminée', badge: 'archived' },
};

/** Icônes des états vides, par leur nom dans `ds-icon` comme sur les autres pages. */
export const SEND_ICON = 'send';
export const BARS_ICON = 'chart';
export const FOLDER_ICON = 'folder';

export const MANAGERS_ONLY = 'Seuls les managers et l’administrateur gèrent les campagnes.';
export const NO_LEAD = 'Aucun lead ne vient encore de cette campagne.';
export const NO_LEAD_HOW = 'Choisissez-la comme campagne d’origine sur la carte d’un dossier : ses chiffres se comptent ici.';

const CASE_TYPES: Record<string, string> = {
  CRM_LEAD_BUY: 'Achat',
  CRM_LEAD_RENT: 'Location',
  CRM_LEAD: 'Prospect',
};

/** Projet d'un lead : achat ou location. */
export function projectLabel(caseType: string | null): string {
  return (caseType && CASE_TYPES[caseType]) || '—';
}

export function plural(n: number, one: string, many: string): string {
  return `${n} ${n > 1 ? many : one}`;
}

/** Part d'un total, en pour cent arrondi. */
export function share(part: number, total: number): number {
  return total ? Math.round((part / total) * 100) : 0;
}

export function goalText(metric: CampaignGoalMetric, target: number): string {
  return plural(target, CAMPAIGN_GOALS[metric][1], CAMPAIGN_GOALS[metric][2]);
}

/** Chiffre de la campagne que son objectif vise. */
export function goalDone(c: Pick<Campaign, 'leads' | 'qualified' | 'won'>, metric: CampaignGoalMetric): number {
  return metric === 'LEADS' ? c.leads : metric === 'QUALIFIED' ? c.qualified : c.won;
}

const MAD = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });

/** Montant en dirhams entiers : « 18 000 MAD », comme partout dans l'application. */
export function mad(amount: number): string {
  return `${MAD.format(amount).replace(/\u202f|\u00a0/g, ' ')} MAD`;
}

/** Coût par lead : le budget rapporté au nombre, ou un tiret quand l'un des deux manque. */
export function cost(budget: number | null, count: number): string {
  return budget && count ? mad(Math.round(budget / count)) : '—';
}

export function frDate(iso: string): string {
  return iso.slice(0, 10).split('-').reverse().join('/');
}

export function sendText(s: Pick<CampaignSend, 'queued' | 'refused'>): string {
  return plural(s.queued, 'message mis en envoi', 'messages mis en envoi') + (s.refused ? `, ${plural(s.refused, 'refusé', 'refusés')}` : '');
}

/** Ce qu'on saisit pour une campagne : tout est texte tant que ce n'est pas contrôlé. */
export interface CampaignDraft {
  name: string;
  channel: CampaignChannel | '';
  metric: CampaignGoalMetric | '';
  target: string;
  startsOn: string;
  endsOn: string;
  budget: string;
}

export type DraftErrors = Partial<Record<keyof CampaignDraft, string>>;

export function blankDraft(): CampaignDraft {
  return { name: '', channel: '', metric: '', target: '', startsOn: '', endsOn: '', budget: '' };
}

export function draftOf(c: Campaign): CampaignDraft {
  return {
    name: c.name, channel: c.channel ?? '', metric: c.goalMetric ?? '', target: c.goalTarget ? String(c.goalTarget) : '',
    startsOn: c.startsOn ?? '', endsOn: c.endsOn ?? '', budget: c.budget ? String(c.budget) : '',
  };
}

const whole = (text: string) => /^\d+$/.test(text.trim()) && Number(text) >= 1;

export function validateDraft(d: CampaignDraft): DraftErrors {
  const e: DraftErrors = {};
  if (!d.name.trim()) e.name = 'Donnez un nom à la campagne.';
  if (!d.channel) e.channel = 'Choisissez le canal de la campagne.';
  if (d.startsOn && d.endsOn && d.endsOn < d.startsOn) e.endsOn = 'La fin précède le début de la campagne.';
  if (d.metric && !whole(String(d.target))) e.target = 'Indiquez un nombre à atteindre, à partir de 1.';
  if (!d.metric && String(d.target).trim()) e.metric = 'Choisissez le chiffre visé.';
  if (String(d.budget).trim() && !whole(String(d.budget))) e.budget = 'Indiquez un montant entier en dirhams, à partir de 1.';
  return e;
}

export function requestOf(d: CampaignDraft, contactIds?: number[]): CampaignRequest {
  return {
    name: d.name.trim(), startsOn: d.startsOn || null, endsOn: d.endsOn || null, channel: d.channel || null,
    goalMetric: d.metric || null, goalTarget: d.metric ? Number(d.target) : null, budget: String(d.budget).trim() ? Number(d.budget) : null,
    ...(contactIds?.length ? { contactIds } : {}),
  };
}

/** État d'une campagne d'après ses dates, comme le serveur : sans dates, elle court. */
export function stateOf(startsOn: string | null, endsOn: string | null, today: string): CampaignState {
  if (endsOn && endsOn < today) return 'ENDED';
  return startsOn && startsOn > today ? 'UPCOMING' : 'ACTIVE';
}

export function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

/** Étape d'un dossier, dans les mots de la carte des dossiers : le code du flux d'abord, le statut général sinon. */
export function stepLabel(statusCode: string | null, status: string | null): string {
  const code = statusCode ?? status;
  return code ? statusLabel(code) : 'Sans statut';
}
