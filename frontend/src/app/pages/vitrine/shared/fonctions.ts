import { CaptureKey } from './captures';

/**
 * Catalogue des fonctions, partagé par la page Tarifs (tableau « Voir toutes les fonctions ») et la
 * page Fonctions (vague 2 du plan « 5 CRM »). Une seule source : une ligne ajoutée ici apparaît sur
 * les deux pages.
 *
 * Règle : uniquement des fonctions présentes dans le code et qui ne dépendent pas des services d'IA
 * (brain). Depuis la grille par utilisateur du 2026-12-29, chaque ligne a un niveau minimal : la
 * page Tarifs le donne (`TarifsComponent.ROW_LEVEL`, même répartition que `PlanFeatures` côté
 * serveur) ; une ligne absente de cette table est dans tous les niveaux.
 * Laissés de côté tant qu'ils ne sont pas vérifiés : darija et photos, plafond d'annonces, doublons,
 * rapprochement acheteurs-biens, score. Revue du 2026-12-23 (SFD et master) : les suggestions
 * d'action sont retirées (mode « mesuré, non affiché » par défaut, NextActionService) ; Atlas IA, MCP,
 * comptabilité Odoo, domaine propre et signature en ligne restent hors du tableau tant qu'ils ne
 * sont pas ouverts aux agences. Le flux Mubawab / Avito n'est pas dans le tableau des
 * tarifs (sa lecture dépend des portails) ; la page Fonctions le présente comme un flux, avec son
 * article d'aide.
 */
export interface FeatureGroup {
  /** Ancre de la section sur la page Fonctions (`/biz/fonctions#<id>`). */
  id: string;
  title: string;
  /** Une phrase : ce que ce groupe change pour l'agence. */
  intro: string;
  rows: string[];
  /** Capture montrée dans la section, quand elle existe (voir `captures.ts`). */
  capture?: CaptureKey;
  /** Articles du centre d'aide ou de la formation qui décrivent ces écrans. */
  help: { label: string; route: string }[];
}

export const FEATURE_GROUPS: readonly FeatureGroup[] = [
  {
    id: 'annonces',
    title: 'Annonces',
    intro: 'Vos biens en ligne sur le portail Atlas Immobilier, avec la page de votre agence.',
    rows: ['Annonces et page de l’agence sur le portail Atlas Immobilier', 'Badge Pro Vérifié', 'Création d’une annonce en cinq étapes, liste avec aperçu ou cartes', 'Logo et couleurs de l’agence sur sa page, ses e-mails et ses documents'],
    help: [
      { label: 'Formation : publier et diffuser une annonce', route: '/biz/formation/publier-une-annonce' },
      { label: 'Diffuser vos annonces sur Mubawab et Avito (flux)', route: '/biz/aide/diffuser-mubawab-avito' },
    ],
  },
  {
    id: 'dossiers',
    title: 'Contacts et dossiers',
    intro: 'Chaque demande devient un dossier qui avance d’étape en étape, avec ses relances et ses visites.',
    rows: ['Dossiers clients, pipeline et fil d’activité', 'Recherche, tâches et relances', 'Agenda, rendez-vous et export vers votre agenda', 'Réservation de visites en ligne', 'Accusé de réception automatique des contacts', 'Import des leads et des annonces depuis Excel ou CSV', 'Fiche dossier : projet du client, échanges et biens qui lui correspondent', 'Appels notés dans le dossier', 'Appels avec le numéro de l’agence'],
    capture: 'pipeline',
    help: [
      { label: 'Suivre un dossier, du premier contact à la signature', route: '/biz/aide/suivre-un-dossier' },
      { label: 'Ne laisser aucun client sans réponse', route: '/biz/aide/relances-et-visites' },
      { label: 'Voir vos rendez-vous dans votre agenda', route: '/biz/aide/agenda' },
      { label: 'Noter et passer les appels', route: '/biz/aide/appels' },
    ],
  },
  {
    id: 'whatsapp',
    title: 'WhatsApp',
    intro: 'Toute l’équipe écrit au client depuis son dossier, et l’historique reste dans l’agence.',
    rows: ['WhatsApp Business par l’API officielle de Meta, dans le dossier client'],
    capture: 'dossier-whatsapp',
    help: [{ label: 'Écrire au client sur WhatsApp depuis son dossier', route: '/biz/aide/whatsapp-dans-le-dossier' }],
  },
  {
    id: 'mandats',
    title: 'Propriétaires et mandats',
    intro: 'Des propriétaires de votre ville qui cherchent une agence, et un espace pour suivre leur mandat.',
    rows: ['Bourse aux mandats et profil de l’agence', 'Zones couvertes par l’agence', 'Espace propriétaire : suivi du mandat et des contacts', 'Espace client ouvert par un lien'],
    capture: 'bourse',
    help: [{ label: 'Recevoir des mandats par la bourse aux mandats', route: '/biz/aide/bourse-aux-mandats' }],
  },
  {
    id: 'equipe',
    title: 'Équipe',
    intro: 'Des rôles clairs, des leads distribués selon vos règles et des étapes validées par un manager.',
    rows: ['Rôles et droits par profil', 'Chaque agent ne voit que ses dossiers', 'Distribution automatique des leads', 'Validation des changements d’étape par un manager', 'Règles et modèles d’étapes'],
    help: [
      { label: 'Inviter l’équipe et choisir les rôles', route: '/biz/aide/inviter-equipe' },
      { label: 'Choisir comment les leads sont distribués', route: '/biz/aide/distribution-leads' },
    ],
  },
  {
    id: 'pilotage',
    title: 'Pilotage',
    intro: 'Ce qui marche, ce qui bloque et où se perdent les dossiers, sans tableur.',
    rows: ['Tableau de bord et rapports, export CSV et PDF', 'Rapports envoyés par e-mail', 'Gagnés / perdus', 'Parcours des dossiers étape par étape'],
    capture: 'tableau-de-bord',
    help: [{ label: 'Formation : piloter l’agence', route: '/biz/formation/piloter-agence' }],
  },
  {
    id: 'vente',
    title: 'Vente',
    intro: 'Le compromis et ses conditions suspensives suivis dans le dossier, jusqu’à la signature.',
    rows: ['Compromis et conditions suspensives'],
    help: [{ label: 'Formation : traiter un lead de bout en bout', route: '/biz/formation/traiter-un-lead' }],
  },
  {
    id: 'donnees',
    title: 'Données et intégrations',
    intro: 'Vos données restent les vôtres : vous les exportez quand vous voulez.',
    rows: ['Export de vos données', 'Export des leads', 'Accès API et webhooks', 'Applications de l’agence reliées à l’API, autorisations retirables'],
    help: [
      { label: 'Documentation de l’API', route: '/biz/api' },
      { label: 'Abonnement, factures et export des données', route: '/biz/aide/abonnement-et-export' },
      { label: 'Sécurité et données', route: '/biz/securite' },
      { label: 'Intégrations', route: '/biz/integrations' },
    ],
  },
];
