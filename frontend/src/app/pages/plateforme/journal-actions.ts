import type { DsSelectOption } from '../../design-system';

/** Actions du journal de la plateforme : code écrit par le serveur (`@PlatformAction`) → libellé. */
export const JOURNAL_ACTIONS: Readonly<Record<string, string>> = {
  ORG_SUSPENDED: 'Organisation suspendue',
  MCP_PLATFORM_READ: 'Console lue depuis un assistant',
  LLM_PLATFORM_SET: 'Fournisseur d’IA par défaut changé',
  PORTAL_ASSISTANT_SET: 'Assistant du portail commun réglé',
  ORG_REACTIVATED: 'Organisation réactivée',
  AGENCY_CREATED: 'Agence créée',
  INVITATION_SENT: 'E-mail de mot de passe envoyé',
  AGENCY_REQUEST_REJECTED: 'Demande d’agence refusée',
  SUPPORT_OPENED: 'Accès support ouvert',
  SUPPORT_CLOSED: 'Accès support fermé',
  AGENCY_VERIFICATION: 'Vérification d’une agence',
  OWNER_VERIFICATION: 'Vérification d’un propriétaire',
  PROPERTY_VERIFICATION: 'Contrôle d’un titre foncier',
  LISTING_APPROVED: 'Annonce approuvée',
  LISTING_REJECTED: 'Annonce refusée',
  LISTING_SUSPENDED: 'Annonce suspendue',
  LISTING_RELEASED: 'Suspension d’une annonce levée',
  REPORT_DISMISSED: 'Signalements écartés',
  INVOICE_PAID: 'Virement validé',
  SUBSCRIPTION_COMPLIMENTARY: 'Accès offert modifié',
  MESSAGE_QUOTA_MODE: 'Mode d’envoi des messages modifié',
  INTEGRATION_SUSPENDED: 'Application suspendue ou rouverte',
  INTEGRATION_EARLY_ACCESS: 'Accès anticipé d’une application modifié',
  INTEGRATION_TESTER_ADDED: 'Testeur d’une application inscrit',
  INTEGRATION_TESTER_REMOVED: 'Testeur d’une application retiré',
  REQUEST_LIMIT_CHANGED: 'Limite de requêtes modifiée',
  MESSAGE_QUOTA_PACK: 'Pack de messages ajouté',
  FEATURE_TOGGLED: 'Module activé ou coupé',
  AGENCY_PROVISIONING_STARTED: 'Création d’agence lancée (ancien circuit)',
  AGENCY_PROVISIONED: 'Agence préparée (ancien circuit)',
  WHITE_LABEL_UPDATED: 'Marque blanche modifiée',
  WHITE_LABEL_SSL: 'Certificat du domaine modifié',
  REFERRAL_DECLARED: 'Parrainage déclaré',
  REFERRAL_LINKED: 'Parrainage rattaché à une agence',
  REFERRAL_VALIDATED: 'Parrainage validé',
  REFERRAL_REJECTED: 'Parrainage refusé',
  PARTNER_CREATED: 'Partenaire créé',
  PARTNER_UPDATED: 'Partenaire modifié',
  REWARD_RECLAIMED: 'Récompense reprise',
  PAYOUTS_PREPARED: 'Versements préparés',
  PAYOUT_PAID: 'Versement payé',
  RATE_LIMIT_CREATED: 'Limite de débit créée',
  RATE_LIMIT_UPDATED: 'Limite de débit modifiée',
  RATE_LIMIT_DELETED: 'Limite de débit supprimée',
  RATE_LIMIT_RESET: 'Compteur de débit remis à zéro',
  RATE_LIMIT_IP_RESET: 'Compteur d’une adresse IP remis à zéro',
  WHATSAPP_DRY_RUN: 'Essai d’envoi WhatsApp',
  WHATSAPP_QUOTA_TIER: 'Palier WhatsApp modifié',
  LEARNING_RECONCILED: 'Données d’apprentissage recalculées',
  CONFIG_UPDATED: 'Configuration modifiée',
  CONFIG_RELOADED: 'Configuration rechargée',
  CONFIG_LEGACY_UPDATED: 'Configuration générale modifiée',
  CONFIG_NETWORK_UPDATED: 'Configuration réseau modifiée',
  CONFIG_SECURITY_UPDATED: 'Configuration de sécurité modifiée',
  CONFIG_PERFORMANCE_UPDATED: 'Configuration de performance modifiée',
  CONFIG_RESET: 'Configuration remise par défaut',
};

/** Un code ajouté côté serveur reste lisible tel quel en attendant son libellé. */
export function actionLabel(code: string): string {
  return JOURNAL_ACTIONS[code] ?? code;
}

export const ACTION_OPTIONS: DsSelectOption[] = [
  { value: '', label: 'Toutes les actions' },
  ...Object.entries(JOURNAL_ACTIONS)
    .map(([value, label]) => ({ value, label }))
    .sort((a, b) => a.label.localeCompare(b.label, 'fr')),
];
