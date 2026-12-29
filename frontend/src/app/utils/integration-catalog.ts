import type { IntegrationApp } from '../services/integration-connections-api.service';
import type { FeedIntegration, Integrations } from '../services/integrations-api.service';
import { sinceLabel } from '../services/integrations-api.service';
import type { AccountingConnection } from '../services/accounting-api.service';
import { INTEGRATION_GROUPS, PRODUCT_PURPOSE, PROVIDER_NAMES, appBadge, CONNECTION_BADGES } from './integration-view';

/**
 * Catalogue de Paramètres → Intégrations : une tuile par intégration qui existe dans Atlas, rangée
 * en « Reliées » et « Disponibles », et la fiche qu'ouvre la tuile (`?integration=`). Les états
 * viennent tous du serveur ; rien n'est affiché comme relié sans preuve.
 */

export type CatalogTone = 'ok' | 'warn' | 'err' | 'off';
export type CatalogAudience = 'moi' | 'agence';

export interface CatalogItem {
  /** Clé de l'adresse : `calendar-google`, `whatsapp`, `mubawab`… */
  key: string;
  name: string;
  /** Catégorie affichée sur la tuile et dans les filtres. */
  category: string;
  audience: CatalogAudience;
  /** Deux lettres à la place d'un logo. */
  monogram: string;
  description: string;
  status: { tone: CatalogTone; label: string };
  /** Une précision vérifiée : dernière synchronisation, nombre d'annonces… */
  meta: string | null;
  linked: boolean;
  editor: string;
  /** Une application du socle : relier passe par l'éditeur (OAuth). */
  oauth: boolean;
}

export const AUDIENCE_LABELS: Record<CatalogAudience, string> = {
  moi: 'pour vous',
  agence: 'pour l’agence',
};

const TONES: Record<string, CatalogTone> = { success: 'ok', warning: 'warn', error: 'err' };
const tone = (status: string): CatalogTone => TONES[status] ?? 'off';

/** Deux initiales : « Google Agenda » → « GA », « Mubawab » → « Mu ». */
export function monogram(name: string): string {
  const words = name.replace(/\(.*?\)/g, ' ').split(/[\s’'-]+/).filter((w) => /^[A-Za-zÀ-ÿ]/.test(w));
  if (words.length >= 2) return (words[0][0] + words[1][0]).toUpperCase();
  const w = words[0] ?? name;
  return w.slice(0, 2).charAt(0).toUpperCase() + w.slice(1, 2).toLowerCase();
}

export const appKey = (a: Pick<IntegrationApp, 'product' | 'provider'>) =>
  `${a.product}-${a.provider}`.toLowerCase();

export function appItem(a: IntegrationApp): CatalogItem {
  const badge = appBadge(a);
  const group = INTEGRATION_GROUPS.find((g) => g.products.includes(a.product));
  const c = a.connection;
  const synced = c ? sinceLabel(c.lastSyncAt) : null;
  return {
    key: appKey(a),
    name: a.label,
    category: group?.label ?? 'Autres',
    audience: a.scope === 'ORG' ? 'agence' : 'moi',
    monogram: monogram(a.label),
    description: PRODUCT_PURPOSE[a.product],
    status: { tone: tone(badge.status), label: badge.label },
    meta: c ? (synced ? `synchronisé ${synced}` : 'pas encore synchronisé') : null,
    linked: !!c,
    editor: PROVIDER_NAMES[a.provider],
    oauth: true,
  };
}

const WHATSAPP_STATUS: Record<string, { tone: CatalogTone; label: string }> = {
  CONNECTED: { tone: 'ok', label: 'Connecté' },
  ERROR: { tone: 'err', label: 'Envois en échec' },
  DISABLED: { tone: 'off', label: 'Désactivé' },
  NOT_CONFIGURED: { tone: 'off', label: 'Non configuré' },
};

const FEED_STATUS: Record<FeedIntegration['state'], { tone: CatalogTone; label: string }> = {
  ACTIVE: { tone: 'ok', label: 'Actif' },
  WAITING: { tone: 'off', label: 'En attente de lecture' },
  STALE: { tone: 'warn', label: 'Plus lu depuis 48 h' },
  OFF: { tone: 'off', label: 'Non diffusé' },
};

const CALENDAR_STATUS: Record<FeedIntegration['state'], { tone: CatalogTone; label: string }> = {
  ACTIVE: { tone: 'ok', label: 'Synchronisé' },
  WAITING: { tone: 'off', label: 'En attente d’abonnement' },
  STALE: { tone: 'warn', label: 'Plus lu depuis 48 h' },
  OFF: { tone: 'off', label: 'Non activé' },
};

const plural = (n: number, one: string, many: string) => `${n} ${n > 1 ? many : one}`;

function feedItem(key: 'mubawab' | 'avito', name: string, f: FeedIntegration): CatalogItem {
  return {
    key, name, category: 'Annonces', audience: 'agence', monogram: monogram(name),
    description: `Diffusion de vos annonces publiées sur ${key === 'mubawab' ? 'Mubawab' : 'Avito.ma'}, par flux XML.`,
    status: FEED_STATUS[f.state],
    meta: plural(f.listings, 'annonce publiée', 'annonces publiées'),
    linked: f.state !== 'OFF',
    editor: name,
    oauth: false,
  };
}

export interface CatalogSources {
  apps: IntegrationApp[] | null;
  status: Integrations | null;
  /** Téléphonie : `null` tant que l'état n'est pas lu. */
  voice: { on: boolean; number: string | null } | null;
  /** Logiciel comptable : seulement pour l'administrateur et les managers. */
  accounting: AccountingConnection | null;
}

/** Les tuiles, dans l'ordre de l'écran : applications du socle, puis messages, annonces, comptabilité. */
export function catalogItems(s: CatalogSources): CatalogItem[] {
  const items: CatalogItem[] = (s.apps ?? []).map(appItem);
  const d = s.status;
  if (d) {
    const cal = d.calendar;
    items.push({
      key: 'ical', name: 'Abonnement d’agenda (iCal)', category: 'Agenda', audience: 'moi', monogram: 'iC',
      description: 'Vos rendez-vous Atlas dans Google Agenda, Outlook ou Apple Calendrier, par abonnement.',
      status: CALENDAR_STATUS[cal.state],
      meta: plural(cal.listings, 'rendez-vous à venir', 'rendez-vous à venir'),
      linked: cal.state !== 'OFF', editor: 'Atlas', oauth: false,
    });
    const w = d.whatsapp;
    if (w) {
      items.push({
        key: 'whatsapp', name: 'WhatsApp Business', category: 'Messages aux clients', audience: 'agence', monogram: 'WA',
        description: 'Messages aux clients : accusés de réception, confirmations de visite, rappels avant signature.',
        status: WHATSAPP_STATUS[w.state] ?? WHATSAPP_STATUS['NOT_CONFIGURED'],
        meta: w.state === 'NOT_CONFIGURED' ? null : `${plural(w.sent7d, 'envoi', 'envois')} et ${plural(w.failed7d, 'échec', 'échecs')} sur 7 jours`,
        linked: w.state !== 'NOT_CONFIGURED', editor: 'Meta', oauth: false,
      });
    }
  }
  if (s.voice) {
    items.push({
      key: 'telephonie', name: 'Téléphonie (Twilio)', category: 'Messages aux clients', audience: 'agence', monogram: 'Tw',
      description: 'Appeler un client depuis le dossier avec le numéro de l’agence : l’appel est noté seul.',
      status: s.voice.on ? { tone: 'ok', label: 'Connecté' } : { tone: 'off', label: 'Non configuré' },
      meta: s.voice.on && s.voice.number ? `numéro ${s.voice.number}` : null,
      linked: s.voice.on, editor: 'Twilio', oauth: false,
    });
  }
  if (d) {
    items.push(feedItem('mubawab', 'Mubawab', d.mubawab));
    items.push(feedItem('avito', 'Avito Immobilier', d.avito));
  }
  const acc = s.accounting;
  if (acc) {
    const badge = CONNECTION_BADGES[acc.status];
    const name = acc.provider === 'HISAB' ? 'Hisab' : 'Odoo';
    items.push({
      key: 'comptabilite', name: `Logiciel comptable (${name})`, category: 'Comptabilité', audience: 'agence', monogram: name.slice(0, 2),
      description: 'Les factures d’honoraires émises par le logiciel comptable de l’agence, avec leur numéro légal.',
      status: { tone: tone(badge.status), label: badge.label },
      meta: acc.companyName,
      linked: acc.status !== 'DECONNECTEE', editor: name, oauth: false,
    });
  }
  return items;
}

/** Catégories présentes, dans l'ordre d'apparition, avec leur nombre. */
export function categoriesOf(items: CatalogItem[]): { label: string; count: number }[] {
  const out: { label: string; count: number }[] = [];
  for (const i of items) {
    const c = out.find((x) => x.label === i.category);
    if (c) c.count++;
    else out.push({ label: i.category, count: 1 });
  }
  return out;
}

export interface CatalogFilter {
  query: string;
  category: string | null;
  audience: CatalogAudience | null;
  state: 'reliees' | 'disponibles' | null;
}

const fold = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

export function filterItems(items: CatalogItem[], f: CatalogFilter): CatalogItem[] {
  const q = fold(f.query.trim());
  return items.filter((i) =>
    (!q || fold(`${i.name} ${i.category} ${i.editor} ${i.description}`).includes(q))
    && (!f.category || i.category === f.category)
    && (!f.audience || i.audience === f.audience)
    && (!f.state || (f.state === 'reliees') === i.linked));
}
