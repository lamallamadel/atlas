/** Familles de la chronologie d'un dossier (filtres de l'onglet Activité). */
export type ActivityCategory = 'msg' | 'call' | 'visit' | 'step' | 'note';

export interface ActivityLike {
  type: string;
  content?: string | null;
  createdAt: string;
  metadata?: Record<string, unknown> | null;
}

export interface ActivityView {
  category: ActivityCategory;
  title: string;
  /** Détail en français ; vide quand le titre dit tout. */
  text: string;
  icon: string;
}

const CATEGORY: Record<string, ActivityCategory> = {
  NOTE: 'note', CALL_LOGGED: 'call', MESSAGE_SENT: 'msg', MESSAGE_FAILED: 'msg', MESSAGE_RECEIVED: 'msg',
  CONVERSATION_STARTED: 'msg', CONVERSATION_REPLY: 'msg',
};
const ICON: Record<ActivityCategory, string> = { msg: 'mail', call: 'phone', visit: 'calendar', step: 'refresh', note: 'edit' };
const TITLE: Record<string, string> = {
  NOTE: 'Note', STATUS_CHANGE: 'Étape', MESSAGE_SENT: 'Message envoyé', MESSAGE_FAILED: 'Message non envoyé', MESSAGE_RECEIVED: 'Message reçu',
  CONVERSATION_STARTED: 'Conversation ouverte', CONVERSATION_REPLY: 'Réponse du client', CALL_LOGGED: 'Appel',
  APPOINTMENT_CREATED: 'Rendez-vous créé', APPOINTMENT_SCHEDULED: 'Rendez-vous créé', APPOINTMENT_COMPLETED: 'Rendez-vous terminé', APPOINTMENT_NO_SHOW: 'Client absent au rendez-vous',
  APPOINTMENT_CONFIRMED: 'Rendez-vous confirmé par le client', APPOINTMENT_CANCELLED_BY_CLIENT: 'Rendez-vous annulé par le client',
  APPOINTMENT_RESCHEDULED_BY_CLIENT: 'Report demandé par le client', ASSIGNMENT_CHANGED: 'Agent du dossier',
  APPOINTMENT_MOVED_IN_CALENDAR: 'Rendez-vous déplacé depuis l’agenda', APPOINTMENT_REMOVED_IN_CALENDAR: 'Rendez-vous retiré de l’agenda : à confirmer',
  CONSENT_GRANTED: 'Accord donné', CONSENT_REVOKED: 'Accord retiré', CONSENT_RENEWED: 'Accord renouvelé',
};
const STATUS: Record<string, string> = {
  CRM_NEW: 'Nouveau', CRM_QUALIFYING: 'En qualification', CRM_QUALIFIED: 'Qualifié', CRM_VISIT_PLANNED: 'Visite planifiée',
  CRM_CLOSED_WON: 'Gagné', CRM_CLOSED_LOST: 'Perdu', CRM_MANDATE_PENDING: 'Mandat à signer', CRM_MANDATE_SIGNED: 'Mandat signé',
  CRM_LISTED: 'En vente', CRM_VISIT_DONE: 'Visite faite', CRM_OFFER_RECEIVED: 'Offre reçue', CRM_NEGOTIATION: 'Négociation',
  CRM_COMPROMISE_SIGNED: 'Compromis signé', B2B_NEW: 'Nouvelle demande', B2B_QUALIFIED: 'Qualifiée', B2B_SCHEDULED: 'Démo planifiée',
  B2B_DONE: 'Démo réalisée', B2B_WON: 'Gagnée', B2B_LOST: 'Perdue',
  NEW: 'Nouveau', QUALIFYING: 'En qualification', QUALIFIED: 'Qualifié', APPOINTMENT: 'Rendez-vous', WON: 'Gagné', LOST: 'Perdu',
};
const CHANNEL: Record<string, string> = { WHATSAPP: 'WhatsApp', EMAIL: 'e-mail', SMS: 'SMS', PHONE: 'téléphone', CHAT: 'espace client', IN_APP: 'Atlas' };
const PURPOSE: Record<string, string> = { MARKETING: 'prospection', TRANSACTIONNEL: 'suivi du dossier', PROFILING: 'profilage' };

export const statusLabel = (code: string) => STATUS[code] ?? code;
const status = statusLabel;
const channel = (code: string) => CHANNEL[code] ?? code;
const dateFr = (iso: string) => {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso
    : `${d.toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' })} à ${time(iso)}`;
};

/** Codes d'échec d'envoi (`OutboundJobWorker` et ses fournisseurs), dits à l'agent. */
const FAILURES: Record<string, string> = {
  CONFIG_ERROR: 'L’agence n’a pas encore relié ce canal (Paramètres → Intégrations).',
  NO_PROVIDER: 'L’agence n’a pas encore relié ce canal (Paramètres → Intégrations).',
  INVALID_PROVIDER: 'L’agence n’a pas encore relié ce canal (Paramètres → Intégrations).',
  PROVIDER_DISABLED: 'Ce canal est désactivé dans les paramètres de l’agence.',
  AUTH_FAILED: 'Le fournisseur refuse les identifiants de l’agence.',
  INVALID_EMAIL: 'L’adresse e-mail du client n’est pas valable.',
  MESSAGE_QUOTA_EXCEEDED: 'Le quota de messages de l’agence est atteint.',
  QUOTA_EXCEEDED: 'Le quota de messages de l’agence est atteint.',
  SESSION_EXPIRED: 'Plus de 24 h depuis le dernier message du client : envoyez un modèle.',
  MEDIA_UNAVAILABLE: 'La pièce jointe n’est plus disponible.',
  ORG_SUSPENDED: 'Les envois de l’agence sont suspendus.',
};
export const failureText = (code: string) => FAILURES[code.trim()] ?? 'Le message n’est pas parti : réessayez ou appelez le client.';

/** Textes écrits en anglais par le serveur : [forme reconnue, titre (facultatif), détail]. */
const RULES: [RegExp, (m: RegExpMatchArray) => { title?: string; text: string }][] = [
  [/^Status changed from null to/, () => ({ title: 'Dossier créé', text: '' })],
  [/^Status changed from (\w+) to (\w+)(?:: ([\s\S]+))?$/, m => ({ title: `Étape : ${status(m[1])} → ${status(m[2])}`, text: m[3] ?? '' })],
  [/^Outbound (\w+) message sent to (.+)$/, m => ({ title: `Message ${channel(m[1])} envoyé`, text: `À ${m[2]}` })],
  [/^Outbound (\w+) message failed: (.+)$/, m => ({ title: `Message ${channel(m[1])} non envoyé`, text: failureText(m[2]) })],
  [/^Appointment scheduled for (\S+)(?: at ([\s\S]+))?$/, m => ({ text: `${dateFr(m[1])}${m[2] ? `, ${m[2]}` : ''}` })],
  [/^Appointment completed at ([\s\S]+)$/, m => ({ text: m[1] === 'location not specified' ? '' : m[1] })],
  [/^Reminder strategy changed to (\w+)$/, () => ({ title: 'Rappels du rendez-vous modifiés', text: '' })],
  [/^Appointment reminder sent successfully via (\w+)/, m => ({ title: 'Rappel de rendez-vous envoyé', text: `Par ${channel(m[1])}` })],
  [/^Aggressive appointment reminder sent via (\w+)/, m => ({ title: 'Rappel de rendez-vous envoyé', text: `Par ${channel(m[1])}` })],
  [/^Appointment reminder fallback: Failed to send via (\w+)/, m => ({ title: 'Rappel de rendez-vous non envoyé', text: `Échec par ${channel(m[1])}, autre canal essayé` })],
  [/^Appointment reminder failed on all channels/, () => ({ title: 'Rappel de rendez-vous non envoyé', text: 'Aucun canal n’a fonctionné' })],
  [/^Consent \w+ for (\w+) via (\w+)/, m => ({ text: `${channel(m[2]).replace(/^./, c => c.toUpperCase())}, ${PURPOSE[m[1]] ?? m[1]}` })],
];

/** Écrit par le client dans le formulaire du site : ne se modifie pas et ne s'efface pas. */
export const isClientRequest = (a: Pick<ActivityLike, 'metadata'>): boolean => a.metadata?.['kind'] === 'CLIENT_REQUEST';

/** Causes d'échec en quelques mots, pour un tableau ou une légende. */
const FAILURE_LABEL: Record<string, string> = {
  CONFIG_ERROR: 'Canal non relié', NO_PROVIDER: 'Canal non relié', INVALID_PROVIDER: 'Canal non relié',
  PROVIDER_DISABLED: 'Canal désactivé', AUTH_FAILED: 'Identifiants refusés', INVALID_EMAIL: 'Adresse non valable',
  INVALID_RECIPIENT: 'Destinataire non valable', MESSAGE_QUOTA_EXCEEDED: 'Quota atteint', QUOTA_EXCEEDED: 'Quota atteint',
  RATE_LIMIT: 'Trop d’envois', SESSION_EXPIRED: 'Fenêtre de 24 h passée', MEDIA_UNAVAILABLE: 'Pièce jointe perdue',
  ORG_SUSPENDED: 'Envois suspendus', INVALID_NUMBER: 'Numéro non valable', TIMEOUT: 'Fournisseur sans réponse', REJECTED: 'Refusé par le fournisseur',
  RELAY_DENIED: 'Refusé par le fournisseur', AWS_THROTTLING: 'Trop d’envois',
};
/** Un code inconnu reste cité : deux causes différentes ne doivent pas se confondre. */
export const failureLabel = (code: string): string => FAILURE_LABEL[code] ?? `Autre échec (${code})`;
const CHANNEL_NAME: Record<string, string> = { ...CHANNEL, EMAIL: 'E-mail', PHONE: 'Téléphone', CHAT: 'Espace client', IN_APP: 'Alertes dans Atlas' };
export const channelName = (code: string): string => CHANNEL_NAME[code] ?? code;

/** Ce qu'on lit dans la chronologie : jamais un code ni une phrase en anglais. */
export function activityView(a: ActivityLike): ActivityView {
  const category = CATEGORY[a.type] ?? (a.type.startsWith('APPOINTMENT') ? 'visit' : 'step');
  const view: ActivityView = { category, title: TITLE[a.type] ?? 'Événement', text: a.content ?? '', icon: ICON[category] };
  if (isClientRequest(a)) return { ...view, category: 'msg', icon: ICON.msg, title: 'Demande du client' };
  for (const [pattern, read] of a.type === 'NOTE' ? [] : RULES) {
    const m = view.text.match(pattern);
    if (m) return { ...view, ...read(m) };
  }
  if (a.type === 'CALL_LOGGED') {
    const m = view.text.match(/^(Appel [^.]*)\.\s*([\s\S]*)$/);
    if (m) return { ...view, title: m[1], text: m[2] };
  }
  return view;
}

/** « 14:22 ». */
export function time(iso: string): string {
  return new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
}

/** « Aujourd’hui », « Hier », « Lundi 14 décembre » (avec l'année si ce n'est pas la même). */
export function dayLabel(iso: string, now = new Date()): string {
  const d = new Date(iso);
  const start = (x: Date) => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
  const days = Math.round((start(now) - start(d)) / 86_400_000);
  if (days === 0) return 'Aujourd’hui';
  if (days === 1) return 'Hier';
  const label = d.toLocaleDateString('fr-FR', {
    weekday: 'long', day: 'numeric', month: 'long', ...(d.getFullYear() === now.getFullYear() ? {} : { year: 'numeric' }),
  });
  return label.charAt(0).toUpperCase() + label.slice(1);
}

/** Regroupe par jour, dans l'ordre reçu. */
export function groupByDay<T extends { createdAt: string }>(list: T[], now = new Date()): { day: string; items: T[] }[] {
  const out: { day: string; items: T[] }[] = [];
  for (const item of list) {
    const day = dayLabel(item.createdAt, now);
    const last = out.at(-1);
    if (last?.day === day) last.items.push(item);
    else out.push({ day, items: [item] });
  }
  return out;
}
