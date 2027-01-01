import { DS_CHART_FALLBACK_HEX } from '../design-system/chart-ds-colors';
import type {
  Valuation,
  ValuationFloorBand,
  ValuationPdfContent,
  ValuationReliability,
} from '../services/valuation-api.service';
import { normalizeHex } from './agency-theme';
import { categoryCode, categoryLabel, conditionLabel } from './annonce-referentials';

export const VALUATION_FLOOR_LABELS: Record<ValuationFloorBand, string> = {
  GROUND: 'Rez-de-chaussée',
  LOW: '1er à 3e',
  HIGH_LIFT: '4e et plus, avec ascenseur',
  HIGH_NO_LIFT: '4e et plus, sans ascenseur',
};

export const VALUATION_RELIABILITY_LABELS: Record<ValuationReliability, string> = {
  GOOD: 'Fiabilité Bonne',
  MEDIUM: 'Fiabilité Moyenne',
  LOW: 'Fiabilité Faible',
};

/** Mention due sur l'écran et sur le PDF (EX-AGT-086, R-AGT-21). */
export const VALUATION_DISPLAYED_PRICES = 'Calculé sur des prix affichés, pas sur des prix de vente.';

const amount = (v: number | null | undefined): string =>
  v === null || v === undefined ? '' : new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(v);

/** « 9 comparables dans le quartier », « 5 comparables : calcul à l’échelle de la ville ». */
export function valuationReliabilityNote(v: Valuation): string {
  const n = `${v.comparablesCount} comparable${v.comparablesCount > 1 ? 's' : ''}`;
  return v.scope === 'CITY' ? `${n} : calcul à l’échelle de la ville` : `${n} dans le quartier`;
}

/**
 * L'avis de valeur, ligne par ligne : l'aperçu à l'écran et le PDF sont faits de ce seul objet, si
 * bien que l'aperçu montre exactement ce que le fichier contient.
 */
export interface ValuationPdfModel {
  filename: string;
  agencyName: string;
  /** Logo de l'agence, en `data:` ; absent : le nom seul. */
  logo: string | null;
  /** Couleur principale de l'agence, `#rrggbb` ; sans couleur réglée, le marine d'Atlas. */
  color: string;
  /** « Avis de valeur · 28/12/2026 ». */
  heading: string;
  title: string;
  /** « 100 m² · 4e et plus, avec ascenseur · Bon état · Tanger ». */
  property: string;
  rangeHead: string[];
  rangeRow: string[];
  pitch: string;
  comparablesTitle: string;
  comparablesHead: string[];
  comparablesRows: string[][];
  mention: string;
  /** « Fiabilité Bonne : 9 comparables dans le quartier. Règles version 1. » */
  basis: string;
  /** Nom et coordonnées de l'agence. */
  contact: string;
}

/**
 * Construit l'avis de valeur à partir de la réponse du serveur. D'une annonce comparable, seuls le
 * quartier, la surface et le prix au m² sont repris, y compris pour une annonce de l'agence : ni
 * nom d'annonceur, ni référence, ni lien, ni identifiant (EX-AGT-088, R-AGT-20).
 */
export function valuationPdfModel(content: ValuationPdfContent): ValuationPdfModel {
  const v = content.valuation;
  const agency = content.agency;
  const rent = v.transaction === 'RENT';
  const money = (n: number | null | undefined) => `${amount(n)} ${v.currency}`;
  const type = categoryLabel(categoryCode(v.category));
  const place = v.district ? `${v.district}, ${v.city}` : v.city;
  const property = [
    `${amount(v.surface)} m²`,
    v.floorBand ? VALUATION_FLOOR_LABELS[v.floorBand] : '',
    conditionLabel(v.condition),
    place,
  ].filter(Boolean).join(' · ');
  const reliability = v.reliability ? `${VALUATION_RELIABILITY_LABELS[v.reliability]} : ${valuationReliabilityNote(v)}. ` : '';
  const contact = [
    [agency.name, agency.addressLine, agency.city].filter(Boolean).join(', '),
    agency.phone,
    agency.email,
    agency.website,
  ].filter(Boolean).join(' · ');
  return {
    filename: `avis-de-valeur-${v.id}.pdf`,
    agencyName: agency.name?.trim() ?? '',
    logo: agency.logoDataUri || null,
    color: normalizeHex(agency.brandColor) ?? DS_CHART_FALLBACK_HEX['--ds-marine'],
    heading: `Avis de valeur · ${new Intl.DateTimeFormat('fr-FR').format(new Date(v.createdAt))}`,
    title: content.annonceTitle?.trim() || [type || 'Bien', place].join(', '),
    property,
    rangeHead: rent
      ? ['Loyer bas', 'Loyer médian', 'Loyer haut', 'Loyer au m²']
      : ['Fourchette basse', 'Médiane', 'Fourchette haute', 'Prix au m²'],
    rangeRow: [money(v.low), money(v.median), money(v.high), money(v.pricePerM2)],
    pitch: v.pitch?.trim() ?? '',
    comparablesTitle: `Annonces comparables (${v.comparablesCount})`,
    comparablesHead: ['Quartier', 'Surface', rent ? 'Loyer au m²' : 'Prix au m²'],
    comparablesRows: v.comparables.map(c => [c.district || '—', `${amount(c.surface)} m²`, money(c.pricePerM2)]),
    mention: VALUATION_DISPLAYED_PRICES,
    basis: `${reliability}Règles version ${v.rulesVersion}.`,
    contact,
  };
}

const PDF_REPLACEMENTS: [RegExp, string][] = [
  [/[\u00a0\u202f\u2009\u2007]/g, ' '],
  [/[\u2018\u2019\u02bc]/g, "'"],
  [/[\u201c\u201d]/g, '"'],
  [/[\u2212\u2013\u2014]/g, '-'],
  [/\u2026/g, '...'],
  [/\u0153/g, 'oe'],
  [/\u0152/g, 'OE'],
];

/**
 * Les polices intégrées à `jspdf` n'écrivent que le Latin-1 : l'espace insécable fine des montants,
 * l'apostrophe courbe ou le signe moins sortiraient en caractères illisibles. Chacun est remplacé
 * par son équivalent ; ce qui reste hors du Latin-1 (un nom écrit en arabe) est retiré.
 */
export function pdfSafe(text: string): string {
  let out = text;
  for (const [from, to] of PDF_REPLACEMENTS) out = out.replace(from, to);
  // eslint-disable-next-line no-control-regex
  return out.replace(/[^\u0009\u000a\u0020-\u007e\u00a1-\u00ff]/g, '').replace(/ {2,}/g, ' ').trim();
}
