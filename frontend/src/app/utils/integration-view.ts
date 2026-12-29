import type { DsBadgeStatus, DsIconName } from '../design-system';
import type {
  ConnectionStatus,
  IntegrationApp,
  IntegrationProduct,
  IntegrationProvider,
} from '../services/integration-connections-api.service';

/** Libellés de l'écran Paramètres → Intégrations pour les applications du socle (SF-15). */

export interface IntegrationGroup {
  key: string;
  label: string;
  products: IntegrationProduct[];
}

/** Regroupement par usage (EX-INT-001), dans l'ordre de l'écran. */
export const INTEGRATION_GROUPS: IntegrationGroup[] = [
  { key: 'agenda', label: 'Agenda', products: ['CALENDAR'] },
  { key: 'email', label: 'E-mail', products: ['MAIL'] },
  { key: 'contacts', label: 'Contacts', products: ['CONTACTS'] },
  { key: 'fichiers', label: 'Fichiers', products: ['FILES'] },
  { key: 'crm', label: 'CRM et tableurs', products: ['CRM', 'SHEETS'] },
  { key: 'equipe', label: 'Messagerie d’équipe', products: ['CHAT'] },
  { key: 'notes', label: 'Notes', products: ['NOTES'] },
  { key: 'comptabilite', label: 'Comptabilité', products: ['ACCOUNTING'] },
];

export const PRODUCT_ICONS: Record<IntegrationProduct, DsIconName> = {
  CALENDAR: 'calendar',
  MAIL: 'mail',
  CONTACTS: 'users',
  FILES: 'folder',
  CRM: 'chart',
  SHEETS: 'table',
  CHAT: 'sms',
  NOTES: 'edit',
  ACCOUNTING: 'coin',
};

/** Ce que l'application fait dans Atlas (une phrase sur la carte). */
export const PRODUCT_PURPOSE: Record<IntegrationProduct, string> = {
  CALENDAR: 'Vos rendez-vous Atlas dans votre agenda, et vos créneaux occupés retirés des visites en ligne.',
  MAIL: 'Les e-mails échangés avec vos clients rattachés à leurs dossiers.',
  CONTACTS: 'Import de vos contacts comme clients des dossiers.',
  FILES: 'Joindre aux dossiers des documents de votre espace de fichiers.',
  CRM: 'Les dossiers et les contacts de l’agence échangés avec votre CRM.',
  SHEETS: 'Les annonces ou les dossiers envoyés dans un tableur.',
  CHAT: 'Les alertes de l’agence envoyées dans votre messagerie d’équipe.',
  NOTES: 'Les notes des dossiers envoyées dans votre espace de notes.',
  ACCOUNTING: 'Les factures d’honoraires envoyées au logiciel comptable de l’agence.',
};

/** Ce qui sera lu et écrit, dit avant le départ chez l'éditeur (EX-INT-003). */
export const PRODUCT_ACCESS: Record<IntegrationProduct, string> = {
  CALENDAR: 'Atlas lira vos créneaux occupés des 30 prochains jours (sans leur contenu) et écrira dans votre agenda vos rendez-vous Atlas des 90 prochains jours et vos réunions d’équipe (titre, heure et lien vers Atlas).',
  MAIL: 'Atlas lit vos e-mails pour retrouver ceux échangés avec vos clients et les ranger dans leurs dossiers. Les autres ne sont pas gardés. La lecture remonte aux 90 derniers jours ; Atlas n’efface, ne déplace et ne marque comme lu aucun e-mail. L’envoi servira aux e-mails que vous écrirez depuis un dossier.',
  CONTACTS: 'Atlas lira vos contacts pour vous proposer de les importer ; rien n’est écrit chez l’éditeur.',
  FILES: 'Atlas lira seulement les fichiers que vous choisirez de joindre à un dossier.',
  CRM: 'Atlas lira et écrira les contacts et les affaires de l’agence dans le CRM.',
  SHEETS: 'Atlas écrira dans les tableurs qu’il crée ; il ne lit pas vos autres fichiers.',
  CHAT: 'Atlas écrira des messages dans le canal choisi ; il ne lit pas vos conversations.',
  NOTES: 'Atlas écrira dans les pages qu’il crée ; il ne lit pas vos autres pages.',
  ACCOUNTING: 'Atlas écrira les clients, factures, avoirs et règlements de l’agence, et lira leur état.',
};

export interface Badge { status: DsBadgeStatus; label: string }

export const CONNECTION_BADGES: Record<ConnectionStatus, Badge> = {
  CONNECTEE: { status: 'success', label: 'Connecté' },
  INCOMPLETE: { status: 'warning', label: 'Autorisations incomplètes' },
  EN_ERREUR: { status: 'warning', label: 'Synchronisation en retard' },
  A_RECONNECTER: { status: 'error', label: 'À reconnecter' },
  DECONNECTEE: { status: 'neutral', label: 'Non relié' },
  SUSPENDUE: { status: 'neutral', label: 'Momentanément indisponible' },
};

export const NOT_LINKED: Badge = { status: 'neutral', label: 'Non relié' };

/** Badge d'une carte : la connexion, sinon l'état de l'application. */
export function appBadge(app: IntegrationApp): Badge {
  if (app.connection) return CONNECTION_BADGES[app.connection.status];
  if (app.suspended) return CONNECTION_BADGES.SUSPENDUE;
  return NOT_LINKED;
}

export type AppAction = 'connect' | 'reconnect' | 'complete' | null;

/** Action principale de la carte, ou rien quand l'application ne peut pas être reliée. */
export function primaryAction(app: IntegrationApp): AppAction {
  if (!app.usable) return null;
  const status = app.connection?.status;
  if (!status) return 'connect';
  if (status === 'A_RECONNECTER') return 'reconnect';
  if (status === 'INCOMPLETE') return 'complete';
  return null;
}

export const ACTION_LABELS: Record<Exclude<AppAction, null>, string> = {
  connect: 'Relier',
  reconnect: 'Reconnecter',
  complete: 'Compléter les autorisations',
};

/** Nom de l'éditeur sur le bouton qui y mène. */
export const PROVIDER_NAMES: Record<IntegrationProvider, string> = {
  GOOGLE: 'Google',
  MICROSOFT: 'Microsoft',
  HUBSPOT: 'HubSpot',
  SLACK: 'Slack',
  NOTION: 'Notion',
  ODOO: 'Odoo',
  HISAB: 'Hisab',
};

/** Résultat du retour de l'éditeur (`?connexion=`). */
export const CONNECTION_OUTCOMES: Record<string, { text: string; ok: boolean }> = {
  ok: { text: 'Application reliée.', ok: true },
  incomplete: { text: 'Application reliée, mais toutes les autorisations n’ont pas été accordées : complétez-les depuis sa carte.', ok: false },
  refus: { text: 'Connexion annulée : l’accès n’a pas été accordé.', ok: false },
  expiree: { text: 'Le lien de connexion a expiré. Recommencez depuis la carte de l’application.', ok: false },
  'autre-navigateur': { text: 'Le consentement a été donné dans un autre navigateur que celui qui a lancé la connexion : rien n’a été relié. Recommencez depuis ce navigateur.', ok: false },
  'deja-relie': { text: 'Ce compte est déjà relié par un autre membre de l’agence.', ok: false },
  indisponible: { text: 'Cette application n’est pas disponible pour vous en ce moment.', ok: false },
  erreur: { text: 'La connexion a échoué. Réessayez dans un instant.', ok: false },
};

/** Applications du catalogue rangées par groupe ; les groupes vides sont omis. */
export function groupApps<T extends { product: IntegrationProduct }>(apps: T[]): { group: IntegrationGroup; apps: T[] }[] {
  return INTEGRATION_GROUPS
    .map((group) => ({ group, apps: apps.filter((a) => group.products.includes(a.product)) }))
    .filter((g) => g.apps.length > 0);
}

/** « Google Agenda · Gmail » pour les connexions d'un membre (sans compte). */
export function appLabel(product: IntegrationProduct, provider: IntegrationProvider): string {
  switch (product) {
    case 'CALENDAR': return provider === 'GOOGLE' ? 'Google Agenda' : 'Outlook';
    case 'MAIL': return provider === 'GOOGLE' ? 'Gmail' : 'Outlook (e-mail)';
    case 'CONTACTS': return provider === 'GOOGLE' ? 'Google Contacts' : 'Contacts Outlook';
    case 'FILES': return provider === 'GOOGLE' ? 'Google Drive' : 'OneDrive';
    case 'SHEETS': return 'Google Sheets';
    case 'CHAT': return provider === 'SLACK' ? 'Slack' : 'Microsoft Teams';
    default: return PROVIDER_NAMES[provider];
  }
}
