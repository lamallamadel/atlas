import type { DsBadgeStatus } from '../design-system';
import type { TemplateField, TemplateStatus, TemplateUse, WhatsAppTemplateView } from '../services/whatsapp-template-api.service';

/** Mots des modèles WhatsApp à l'écran : états, usages, refus de Meta et parties variables. */

export interface TemplateBadge { status: DsBadgeStatus; label: string }

const STATUS: Record<TemplateStatus, TemplateBadge> = {
  APPROVED: { status: 'success', label: 'Prêt' },
  PENDING: { status: 'info', label: 'En attente de Meta' },
  REJECTED: { status: 'error', label: 'Refusé par Meta' },
  PAUSED: { status: 'warning', label: 'En pause' },
  DRAFT: { status: 'neutral', label: 'Brouillon' },
  INACTIVE: { status: 'neutral', label: 'Retiré' },
};

/** MISSING : modèle d'Atlas que l'agence n'a pas encore ajouté. */
export function templateStatusBadge(status: string): TemplateBadge {
  return STATUS[status as TemplateStatus] ?? { status: 'neutral', label: 'À préparer' };
}

export const USES: { value: TemplateUse; label: string; consent: string }[] = [
  { value: 'UTILITY', label: 'Suivi du dossier', consent: 'Le client doit accepter que vous suiviez son dossier par WhatsApp.' },
  { value: 'MARKETING', label: 'Proposition commerciale', consent: 'Le client doit avoir confirmé lui-même qu’il accepte vos propositions.' },
];

export function useOf(category: string) {
  return USES.find((u) => u.value === category) ?? USES[0];
}

export function languageLabel(language: string): string {
  return language === 'ar' ? 'Arabe' : 'Français';
}

const REJECTIONS: Record<string, string> = {
  ABUSIVE_CONTENT: 'Meta juge ce texte abusif ou menaçant. Écrivez-le autrement.',
  INCORRECT_CATEGORY: 'L’usage ne correspond pas au texte : pour Meta, c’est une proposition commerciale. Créez un nouveau modèle avec cet usage.',
  INVALID_FORMAT: 'La mise en forme est refusée : vérifiez les parties variables et la ponctuation autour d’elles.',
  PROMOTIONAL: 'Ce texte fait de la promotion. Retirez-la, ou créez un modèle « Proposition commerciale ».',
  SCAM: 'Meta y voit un risque d’arnaque. Retirez les demandes d’argent ou d’informations personnelles.',
  TAG_CONTENT_MISMATCH: 'La langue ou l’usage choisi ne correspond pas au texte.',
};

export function rejectionText(reason: string | null): string {
  return REJECTIONS[reason ?? ''] ?? 'Meta n’a pas donné de raison précise. Reformulez le texte, puis renvoyez-le.';
}

/** `{{CLIENT_FIRST_NAME}}` (serveur) → `[Prénom du client]` (ce que l'on lit en écrivant). */
export function toReadable(source: string, fields: TemplateField[]): string {
  return fields.reduce((t, f) => t.split(`{{${f.code}}}`).join(`[${f.label}]`), source);
}

export function toSource(text: string, fields: TemplateField[]): string {
  return fields.reduce((t, f) => t.split(`[${f.label}]`).join(`{{${f.code}}}`), text);
}

/** Étiquette abîmée ou inventée : Atlas ne saurait pas la remplir. */
export function brokenPart(text: string, fields: TemplateField[]): string | null {
  const rest = fields.reduce((t, f) => t.split(`[${f.label}]`).join(''), text);
  return /\[[^\]]*\]?|\]/.exec(rest)?.[0] ?? null;
}

/** Message tel que le client le lira, avec des exemples. */
export function preview(source: string, fields: TemplateField[], language: string): string {
  return fields.reduce(
    (t, f) => t.split(`{{${f.code}}}`).join(language === 'ar' ? f.exampleAr : f.exampleFr),
    source,
  );
}

/** Un modèle et ses langues, sur une seule ligne. */
export interface TemplateGroup { name: string; title: string; versions: WhatsAppTemplateView[] }

export function groupByName(views: WhatsAppTemplateView[]): TemplateGroup[] {
  const groups = new Map<string, TemplateGroup>();
  for (const v of views) {
    const g = groups.get(v.name) ?? { name: v.name, title: v.title, versions: [] };
    g.versions.push(v);
    groups.set(v.name, g);
  }
  return [...groups.values()];
}

export type TemplateFilter = 'all' | 'ready' | 'pending' | 'fix' | 'draft' | 'withdrawn';

export const FILTERS: { value: TemplateFilter; label: string; statuses: TemplateStatus[] }[] = [
  { value: 'all', label: 'Tous', statuses: ['APPROVED', 'PENDING', 'REJECTED', 'PAUSED', 'DRAFT'] },
  { value: 'ready', label: 'Prêts', statuses: ['APPROVED'] },
  { value: 'pending', label: 'En attente', statuses: ['PENDING'] },
  { value: 'fix', label: 'À corriger', statuses: ['REJECTED', 'PAUSED'] },
  { value: 'draft', label: 'Brouillons', statuses: ['DRAFT'] },
  { value: 'withdrawn', label: 'Retirés', statuses: ['INACTIVE'] },
];

/** Où sert ce modèle. */
export function usedBy(v: { name: string; automatic: boolean }): string {
  if (v.automatic) return 'Atlas l’envoie tout seul, au bon moment.';
  if (v.name === 'client_follow_up') return 'Vos agents, depuis un dossier ; vos campagnes.';
  if (v.name === 'property_suggestion') return 'Vos agents, quand ils proposent un bien.';
  return 'Vos agents, depuis un dossier.';
}
