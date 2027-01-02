import type { DossierMandateTerms } from '../services/dossier-api.service';
import type { DossierMandateTermsView, MandateConditions, MandatePricing, MandateTermsKind } from '../services/dossier-mandate-terms-api.service';
import { CommissionKind, CommissionPayer, commissionLabel, sellerNet } from '../services/mandate-api.service';

/**
 * Libellés et phrases de la carte « Prix et positionnement » / « Conditions de location »
 * (SF-03 EX-CRM-070 à 074). Les ratios viennent du serveur ; le net vendeur, du calcul qui sert
 * déjà aux propositions de mandat.
 */
export interface TermsWording {
  /** Titre de la carte. */
  title: string;
  /** Ce que la carte apporte, tant que rien n'est renseigné. */
  pitch: string;
  /** Bouton de la carte vide. */
  fill: string;
  /** Nom accessible du bouton « Modifier ». */
  edit: string;
}

export const TERMS_WORDING: Record<MandateTermsKind, TermsWording> = {
  SALE: {
    title: 'Prix et positionnement',
    pitch: 'L’estimation de l’agence situe le prix : sous la fourchette, dedans ou au-dessus.',
    fill: 'Renseigner l’estimation',
    edit: 'Modifier l’estimation',
  },
  RENT: {
    title: 'Conditions de location',
    pitch: 'Charges, dépôt de garantie, durée minimale et date de disponibilité : ce que le locataire demande en premier.',
    fill: 'Renseigner les conditions',
    edit: 'Modifier les conditions de location',
  },
};

const NUMBER = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });
const PERCENT = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 });

/** « 2 450 000 MAD ». */
export function money(value: number, currency = 'MAD'): string {
  const unit = (currency || 'MAD').toUpperCase();
  return `${NUMBER.format(value)} ${unit === 'EUR' ? '€' : unit}`;
}

/** « 94,9 % ». */
export function percent(value: number): string {
  return `${PERCENT.format(value)} %`;
}

/** « 20 janvier 2027 », pour une date AAAA-MM-JJ. */
export function longDay(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso.length === 10 ? `${iso}T00:00:00` : iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

export interface TermsFact {
  label: string;
  value: string;
  /** Précision écrite sous la valeur. */
  note?: string;
}

/** Jauge de la carte : la valeur écrite, sa part sur 100, et la phrase qui la commente. */
export interface TermsGauge {
  label: string;
  value: string;
  percent: number;
  variant: 'success' | 'warning';
  note: string;
}

/** Honoraires portés par le mandat de la fiche : ils servent tant que la carte n'en dit rien elle-même. */
export type MandateCommission = Pick<DossierMandateTerms, 'commissionKind' | 'commissionValue' | 'commissionPayer'> | null | undefined;

/**
 * Honoraires à retenir (SF-03 EX-CRM-086) : ceux que le serveur donne avec la carte — mandat signé
 * sur Atlas, sinon saisie de l'agence pour un mandat papier ou verbal — et, à défaut, ceux du
 * mandat de la fiche.
 */
export function feesOf(t: DossierMandateTermsView, mandate: MandateCommission): MandateCommission {
  const f = t.fees;
  if (f?.commissionKind && f.commissionValue != null && f.commissionPayer) return f;
  return mandate;
}

/**
 * « 5 % · Propriétaire » : les honoraires saisis dans le dossier pour un mandat conclu hors
 * d'Atlas. Ceux d'un mandat signé sur Atlas se lisent déjà sur la carte du mandat : ils ne sont
 * pas répétés ici.
 */
export function feesFact(t: DossierMandateTermsView): TermsFact | null {
  const f = t.fees;
  if (f?.source !== 'DOSSIER' || !f.commissionKind || f.commissionValue == null || !f.commissionPayer) return null;
  return {
    label: 'Honoraires',
    value: commissionLabel(f.commissionKind, f.commissionValue, f.commissionPayer),
    note: 'Saisis dans le dossier : le mandat a été conclu hors d’Atlas.',
  };
}

/**
 * Net vendeur : le prix, moins la part d'honoraires à la charge du vendeur. Absent tant que les
 * honoraires ne sont pas connus (mandat conclu hors d'Atlas et pas encore saisis) ou qu'aucun prix
 * ni estimation ne sert de base.
 */
export function sellerNetFact(t: DossierMandateTermsView, mandate: MandateCommission): TermsFact | null {
  const commission = feesOf(t, mandate);
  if (!commission?.commissionKind || commission.commissionValue == null || !commission.commissionPayer) return null;
  const net = sellerNet('SALE', t.price, {
    commissionKind: commission.commissionKind as CommissionKind,
    commissionValue: commission.commissionValue,
    commissionPayer: commission.commissionPayer as CommissionPayer,
    estimateMin: t.pricing?.estimateLow ?? null,
    estimateMax: t.pricing?.estimateHigh ?? null,
  });
  if (!net) return null;
  const basis = net.basisSource === 'ESTIMATE' ? 'Sur le milieu de l’estimation, ' : '';
  const fee = net.sellerFee > 0
    ? `${basis ? 'après' : 'Après'} ${money(net.sellerFee, t.currency)} d’honoraires à sa charge`
    : `${basis ? 'sans' : 'Sans'} honoraires à sa charge`;
  return { label: 'Net vendeur', value: money(net.net, t.currency), note: `${basis}${fee}, hors impôts et frais de notaire.` };
}

export function pricingFacts(t: DossierMandateTermsView, commission: MandateCommission): TermsFact[] {
  const facts: TermsFact[] = [];
  if (t.price != null) {
    facts.push({ label: t.priceSource === 'LISTING' ? 'Prix affiché' : 'Prix demandé', value: money(t.price, t.currency) });
  }
  const fees = feesFact(t);
  if (fees) facts.push(fees);
  const net = sellerNetFact(t, commission);
  if (net) facts.push(net);
  const p = t.pricing;
  if (p?.estimateLow != null && p.estimateHigh != null) {
    facts.push({
      label: 'Estimation de l’agence',
      value: p.estimateLow === p.estimateHigh ? money(p.estimateLow, t.currency) : `${money(p.estimateLow, t.currency)} à ${money(p.estimateHigh, t.currency)}`,
      ...(p.estimateSource === 'PROPOSAL' ? { note: 'Celle de la proposition que le propriétaire a acceptée.' } : {}),
    });
  }
  return facts;
}

/** Prix sur l'estimation haute ; absente tant que le prix ou l'estimation manque. */
export function pricingGauge(t: DossierMandateTermsView): TermsGauge | null {
  const p = t.pricing;
  if (!p?.position || p.priceOnHighPercent == null) return null;
  const label = t.priceSource === 'LISTING' ? 'Prix affiché sur l’estimation haute' : 'Prix demandé sur l’estimation haute';
  return {
    label,
    value: percent(p.priceOnHighPercent),
    percent: Math.min(100, Math.max(0, p.priceOnHighPercent)),
    variant: p.position === 'ABOVE' ? 'warning' : 'success',
    note: positionNote(p),
  };
}

export function positionNote(p: MandatePricing): string {
  if (p.position === 'ABOVE' && p.gapPercent != null) {
    return `${percent(p.gapPercent)} au-dessus de l’estimation haute : à revoir si les visites ne donnent pas d’offre.`;
  }
  if (p.position === 'BELOW' && p.gapPercent != null) return `${percent(p.gapPercent)} sous l’estimation basse.`;
  return p.position === 'WITHIN' ? 'Dans la fourchette de l’estimation.' : '';
}

/**
 * Repère de prix : le même chiffre que la suggestion « Revoir le prix avec le vendeur »
 * (R-CRM-20). Absent sans repère fiable.
 */
export function marketNote(p: MandatePricing | null | undefined): string {
  if (p?.marketGap == null) return '';
  const n = Math.round(p.marketGap * 100);
  if (n === 0) return 'Repère de prix : au prix au m² des annonces comparables.';
  return n > 0
    ? `Repère de prix : ${n} % au-dessus du prix au m² des annonces comparables.`
    : `Repère de prix : ${-n} % sous le prix au m² des annonces comparables.`;
}

export function conditionFacts(c: MandateConditions, currency = 'MAD'): TermsFact[] {
  const facts: TermsFact[] = [];
  const how = c.chargesIncluded == null ? '' : c.chargesIncluded ? 'comprises dans le loyer' : 'en sus du loyer';
  if (c.monthlyCharges != null) {
    facts.push({ label: 'Charges', value: `${money(c.monthlyCharges, currency)} / mois${how ? `, ${how}` : ''}` });
  } else if (how) {
    facts.push({ label: 'Charges', value: c.chargesIncluded ? 'Comprises dans le loyer' : 'En sus du loyer' });
  }
  if (c.depositMonths != null) {
    const months = c.depositMonths === 0 ? 'Aucun' : `${c.depositMonths} mois`;
    facts.push({ label: 'Dépôt de garantie', value: c.depositAmount != null ? `${months} (${money(c.depositAmount, currency)})` : months });
  }
  if (c.minLeaseMonths != null) facts.push({ label: 'Durée minimale du bail', value: `${c.minLeaseMonths} mois` });
  const free = longDay(c.availableFrom);
  if (free) facts.push({ label: 'Disponible à partir du', value: free });
  return facts;
}
