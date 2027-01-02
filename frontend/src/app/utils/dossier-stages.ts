import { signal } from '@angular/core';

/**
 * Libellés des étapes d'un dossier (SF-03, EX-CRM-048, décision D11) : un seul jeu pour la carte
 * de statut, le journal d'activité, les filtres et le tableau.
 *
 * Le mot affiché est celui du référentiel de l'agence (`CASE_STATUS`), que `StageLabelsService`
 * charge une fois par session. Les libellés ci-dessous sont ceux que le serveur crée pour chaque
 * agence (`ReferentialSeedingService`) : ils servent tant que le référentiel n'a pas répondu.
 */
const DEFAULTS: Record<string, string> = {
  CRM_NEW: 'Nouveau', CRM_TRIAGED: 'Trié', CRM_CONTACTED: 'Contacté', CRM_UNREACHABLE: 'Injoignable',
  CRM_QUALIFYING: 'En qualification', CRM_QUALIFIED: 'Qualifié', CRM_DISQUALIFIED: 'Disqualifié', CRM_ON_HOLD: 'En attente',
  CRM_VISIT_PLANNED: 'Visite planifiée', CRM_VISIT_DONE: 'Visite effectuée', CRM_NO_SHOW: 'Absent', CRM_FOLLOW_UP: 'Relance',
  CRM_OFFER_REQUESTED: 'Offre demandée', CRM_OFFER_RECEIVED: 'Offre reçue', CRM_NEGOTIATION: 'Négociation',
  CRM_SIGNING_SCHEDULED: 'Signature planifiée', CRM_CLOSED_WON: 'Gagné', CRM_CLOSED_LOST: 'Perdu',
  CRM_MANDATE_PENDING: 'Mandat à signer', CRM_MANDATE_SIGNED: 'Mandat signé', CRM_LISTED: 'En commercialisation',
  CRM_COMPROMISE_SIGNED: 'Compromis signé',
  // Parcours du mandat de location (SF-03, D17).
  CRM_APPLICATION_RECEIVED: 'Candidature reçue', CRM_APPLICATION_COMPLETE: 'Dossier complet',
  CRM_LANDLORD_APPROVED: 'Accord du bailleur', CRM_LEASE_SIGNED: 'Bail signé',
  B2B_NEW: 'Nouvelle demande', B2B_QUALIFIED: 'Qualifiée', B2B_SCHEDULED: 'Démo planifiée', B2B_DONE: 'Démo réalisée',
  B2B_WON: 'Gagnée', B2B_LOST: 'Perdue',
  // Statut général d'un dossier, commun à tous les types.
  NEW: 'Nouveau', QUALIFYING: 'En qualification', QUALIFIED: 'Qualifié', APPOINTMENT: 'Rendez-vous', WON: 'Gagné', LOST: 'Perdu',
  DRAFT: 'Brouillon',
};

const agency = signal<Record<string, string>>({});

/** Le référentiel marque « (Legacy) » les six statuts généraux : mention technique, jamais affichée. */
const clean = (label: string) => label.replace(/\s*\(Legacy\)\s*$/i, '').trim();

/** Libellé d'une étape : celui de l'agence, sinon celui que le serveur crée par défaut, sinon le code. */
export const stageLabel = (code: string): string => agency()[code] ?? DEFAULTS[code] ?? code;

/**
 * Libellé d'un état commun à tous les types (SF-03 R-CRM-11) : le mot du référentiel de l'agence
 * s'il existe, sinon celui que le serveur donne avec l'état. Aucune liste n'est tenue ici.
 */
export const commonStateLabel = (state: { status: string; label: string }): string => agency()[state.status] ?? state.label;

/** Reçoit le référentiel `CASE_STATUS` de l'agence. Une ligne sans libellé ne remplace rien. */
export function setAgencyStageLabels(items: readonly { code: string; label?: string | null }[]): void {
  const labels: Record<string, string> = {};
  for (const item of items) {
    const label = clean(item.label ?? '');
    if (item.code && label) labels[item.code] = label;
  }
  agency.set(labels);
}
