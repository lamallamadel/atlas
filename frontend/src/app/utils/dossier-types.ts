import type { DsIconName, DsTypeMarkTone } from '../design-system';

/**
 * Référentiel des types de dossier (SF-03 § 4.9, EX-CRM-047) : le seul endroit de l'écran
 * qui dit comment un type s'écrit et se repère. Un écran qui cite un dossier lit son libellé ici,
 * jamais dans un morceau du code du type.
 *
 * Famille : « lead » cherche un bien (acquéreur, locataire), « mandate » en confie un
 * (vendeur, bailleur), « neutral » pour un prospect sans projet arrêté ou une démo.
 */
export type DossierFamily = 'lead' | 'mandate' | 'neutral';

export interface DossierType {
  code: string;
  /** Libellé du type : « Achat », « Mandat de location »… Vide pour un type inconnu. */
  label: string;
  /** Rôle affiché de la personne du dossier. Les rôles des personnes liées ne changent pas. */
  role: string;
  /** Le rôle au pluriel, sous le libellé dans le filtre de la liste : « Acquéreurs ». */
  plural: string;
  family: DossierFamily;
  icon: DsIconName;
  /** Teinte du repère : marine pour qui cherche un bien, cuivre pour qui en confie un. */
  tone: DsTypeMarkTone;
  /** Nom de l'onglet des documents sur la fiche. */
  documentsTab: string;
  /** Projet et biens à proposer : tout sauf un mandat et une démo. */
  seeksProperty: boolean;
  /** Ce que le dossier porte, en tête de colonne et dans l'aperçu : « Recherche » ou « Bien confié ». */
  subject: string;
  /** Chiffre clé du type (SF-03 § 4.9) ; absent pour un prospect sans projet arrêté et une démo. */
  keyFigure: DossierKeyFigure | null;
  /** Titre de la carte des pièces attendues (SF-03 EX-CRM-059) ; vide quand le type n'en attend pas. */
  piecesTitle: string;
}

export interface DossierKeyFigure {
  /** En toutes lettres, dans l'aperçu : « Budget maximum ». */
  label: string;
  /** En tête de colonne et sous le montant : « Budget ». */
  short: string;
  /** Un loyer : le montant se lit « par mois ». */
  perMonth: boolean;
}

const TONE: Record<DossierFamily, DsTypeMarkTone> = { lead: 'marine', mandate: 'copper', neutral: 'neutral' };

const figure = (label: string, short: string, perMonth = false): DossierKeyFigure => ({ label, short, perMonth });

const KEY_FIGURES: Record<string, DossierKeyFigure> = {
  CRM_LEAD_BUY: figure('Budget maximum', 'Budget'),
  CRM_LEAD_RENT: figure('Loyer maximum', 'Loyer max.', true),
  CRM_MANDATE_SALE: figure('Prix affiché', 'Prix affiché'),
  CRM_MANDATE_RENT: figure('Loyer demandé', 'Loyer demandé', true),
};

const PIECES_TITLES: Record<string, string> = {
  CRM_LEAD_BUY: 'Pièces de l’acquéreur',
  CRM_LEAD_RENT: 'Pièces du locataire',
  CRM_MANDATE_SALE: 'Pièces du bien',
  CRM_MANDATE_RENT: 'Pièces du bien',
};

const type = (code: string, label: string, role: string, plural: string, family: DossierFamily, icon: DsIconName, documentsTab: string,
  seeksProperty = family !== 'mandate'): DossierType =>
  ({ code, label, role, plural, family, icon, tone: TONE[family], documentsTab, seeksProperty,
    subject: family === 'mandate' ? 'Bien confié' : 'Recherche', keyFigure: KEY_FIGURES[code] ?? null, piecesTitle: PIECES_TITLES[code] ?? '' });

/** Dans l'ordre où les écrans les proposent. */
export const DOSSIER_TYPES: readonly DossierType[] = [
  type('CRM_LEAD_BUY', 'Achat', 'Acquéreur', 'Acquéreurs', 'lead', 'search', 'Compromis et documents'),
  type('CRM_LEAD_RENT', 'Location', 'Locataire', 'Locataires', 'lead', 'search', 'Bail et documents'),
  type('CRM_MANDATE_SALE', 'Mandat de vente', 'Vendeur', 'Vendeurs', 'mandate', 'building', 'Mandat et documents'),
  type('CRM_MANDATE_RENT', 'Mandat de location', 'Bailleur', 'Bailleurs', 'mandate', 'building', 'Mandat et documents'),
  type('CRM_LEAD', 'Prospect', 'Client', 'Prospects', 'neutral', 'user', 'Compromis et documents'),
  type('CRM_LEAD_B2B_DEMO', 'Démo B2B', 'Agence', 'Agences', 'neutral', 'monitor', 'Documents', false),
];

/** Types que la liste propose en filtre : ceux d'une agence. Les demandes de démo ont leur propre écran. */
export const LISTED_DOSSIER_TYPES: readonly DossierType[] = DOSSIER_TYPES.filter(t => t.code !== 'CRM_LEAD_B2B_DEMO');

/** Type absent ou inconnu de l'écran : rien d'affirmé, la fiche garde ses onglets d'aujourd'hui. */
const UNKNOWN: DossierType = type('', '', 'Client', 'Clients', 'neutral', 'folder', 'Compromis et documents');

const BY_CODE = new Map(DOSSIER_TYPES.map(t => [t.code, t]));

export function dossierType(caseType: string | null | undefined): DossierType {
  return (caseType && BY_CODE.get(caseType)) || UNKNOWN;
}

/** Libellé d'un type, ou le repli donné quand le type est absent ou inconnu. */
export function dossierTypeLabel(caseType: string | null | undefined, fallback = ''): string {
  return dossierType(caseType).label || fallback;
}

/** Options d'une liste déroulante, pour les types demandés et dans l'ordre demandé. */
export function dossierTypeOptions(codes: readonly string[]): { value: string; label: string }[] {
  return codes.map(code => ({ value: code, label: dossierTypeLabel(code, code) }));
}
