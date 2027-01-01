import type { BankAgreement, DossierFinanceKind, DossierFinancing, DossierSolvency, EmploymentStatus } from '../services/dossier-finance-api.service';

/**
 * Libellés et phrases de la carte « Financement » / « Solvabilité » (SF-03 EX-CRM-064 à 066).
 * Les ratios viennent du serveur : ici on ne fait que les écrire.
 */
export interface FinanceWording {
  /** Titre de la carte. */
  title: string;
  /** « le financement », « la solvabilité » : dans les boutons et les messages. */
  article: string;
  /** Ce que la carte apporte, tant que rien n'est renseigné. */
  pitch: string;
  /** Bouton de la carte vide. */
  fill: string;
}

export const FINANCE_WORDING: Record<DossierFinanceKind, FinanceWording> = {
  FINANCING: {
    title: 'Financement',
    article: 'le financement',
    pitch: 'Apport, crédit envisagé et accord de la banque : ce qui dit si le budget tient.',
    fill: 'Renseigner le financement',
  },
  SOLVENCY: {
    title: 'Solvabilité',
    article: 'la solvabilité',
    pitch: 'Situation professionnelle et revenu : le taux d’effort se calcule tout seul.',
    fill: 'Renseigner la solvabilité',
  },
};

export const BANK_AGREEMENT_LABELS: Record<BankAgreement, string> = {
  NONE: 'Aucun',
  IN_PROGRESS: 'En cours',
  OBTAINED: 'Obtenu',
};

export const EMPLOYMENT_STATUS_LABELS: Record<EmploymentStatus, string> = {
  PERMANENT: 'Salarié en CDI',
  FIXED_TERM: 'Salarié en CDD',
  CIVIL_SERVANT: 'Fonctionnaire',
  SELF_EMPLOYED: 'Indépendant',
  BUSINESS_OWNER: 'Chef d’entreprise',
  RETIRED: 'Retraité',
  STUDENT: 'Étudiant',
  UNEMPLOYED: 'Sans emploi',
  OTHER: 'Autre',
};

const NUMBER = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 });
const PERCENT = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 });

/** « 400 000 MAD ». */
export function mad(value: number): string {
  return `${NUMBER.format(value)} MAD`;
}

/** « 22,2 % ». */
export function percent(value: number): string {
  return `${PERCENT.format(value)} %`;
}

export interface FinanceFact {
  label: string;
  value: string;
}

/** Jauge de la carte : la valeur écrite, sa part sur 100, et la phrase qui la commente. */
export interface FinanceGauge {
  label: string;
  value: string;
  percent: number;
  variant: 'primary' | 'success' | 'warning';
  note: string;
}

export function financingFacts(f: DossierFinancing): FinanceFact[] {
  const facts: FinanceFact[] = [];
  if (f.downPayment != null) {
    facts.push({ label: 'Apport', value: f.downPaymentShare != null ? `${mad(f.downPayment)} (${percent(f.downPaymentShare)} du budget)` : mad(f.downPayment) });
  }
  if (f.loanAmount != null) facts.push({ label: 'Crédit envisagé', value: mad(f.loanAmount) });
  if (f.bankAgreement) facts.push({ label: 'Accord de principe', value: BANK_AGREEMENT_LABELS[f.bankAgreement] ?? f.bankAgreement });
  return facts;
}

/** Part de l'apport dans le budget ; absente tant que l'apport ou le budget manque. */
export function financingGauge(f: DossierFinancing): FinanceGauge | null {
  if (f.downPaymentShare == null) return null;
  return {
    label: 'Part de l’apport dans le budget',
    value: percent(f.downPaymentShare),
    percent: Math.min(100, Math.max(0, f.downPaymentShare)),
    variant: f.coversBudget ? 'success' : 'primary',
    note: financingNote(f),
  };
}

/** Le budget tient-il ? En une phrase. */
export function financingNote(f: DossierFinancing): string {
  if (f.budget == null) return 'Indiquez le budget maximum dans son projet pour le comparer à l’apport et au crédit.';
  if (f.coversBudget) return `Apport et crédit couvrent le budget de ${mad(f.budget)}.`;
  if (f.shortfall != null) return `Il manque ${mad(f.shortfall)} pour atteindre le budget de ${mad(f.budget)}.`;
  return '';
}

export function solvencyFacts(s: DossierSolvency): FinanceFact[] {
  const facts: FinanceFact[] = [];
  if (s.employmentStatus) facts.push({ label: 'Situation', value: EMPLOYMENT_STATUS_LABELS[s.employmentStatus] ?? s.employmentStatus });
  if (s.occupation) facts.push({ label: 'Profession', value: s.occupation });
  if (s.monthlyNetIncome != null) facts.push({ label: 'Revenu mensuel net', value: mad(s.monthlyNetIncome) });
  return facts;
}

/** Taux d'effort ; absent tant que le loyer ou le revenu manque. */
export function solvencyGauge(s: DossierSolvency): FinanceGauge | null {
  if (s.effortRate == null) return null;
  return {
    label: 'Taux d’effort : loyer sur revenu net',
    value: percent(s.effortRate),
    percent: Math.min(100, Math.max(0, s.effortRate)),
    variant: s.aboveThreshold ? 'warning' : 'success',
    note: solvencyNote(s),
  };
}

export function solvencyNote(s: DossierSolvency): string {
  if (s.effortRate == null) {
    if (s.rent == null) return 'Indiquez le loyer maximum dans son projet pour calculer le taux d’effort.';
    return 'Indiquez le revenu mensuel net pour calculer le taux d’effort.';
  }
  return s.aboveThreshold
    ? `Au-dessus du seuil de confort de ${s.thresholdPercent} % : prévoir un garant.`
    : `Sous le seuil de confort de ${s.thresholdPercent} %.`;
}
