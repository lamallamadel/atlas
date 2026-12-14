import { CaptureKey } from '../shared/captures';
import { VideoKey } from '../shared/videos';

/**
 * Pages par rôle (vague 2 du plan « 5 CRM »), à la manière des messages par rôle de Follow Up Boss.
 * Chaque promesse repose sur un écran qui existe dans l'espace Pro et sur un article d'aide ou de
 * formation qui le décrit. Le promoteur a déjà sa page (`/biz/promoteurs`).
 */
export type RoleKey = 'directeur-agence' | 'agent';

export interface RolePoint {
  title: string;
  desc: string;
  help?: { label: string; route: string };
}

export interface RolePage {
  key: RoleKey;
  eyebrow: string;
  title: string;
  lead: string;
  metaDescription: string;
  points: RolePoint[];
  captures: CaptureKey[];
  capturesHeading: string;
  videos: VideoKey[];
}

export const ROLE_PAGES: Record<RoleKey, RolePage> = {
  'directeur-agence': {
    key: 'directeur-agence',
    eyebrow: 'Pour le directeur d’agence',
    title: 'Sachez où en est chaque dossier, sans le demander à l’équipe',
    lead: 'Les leads vont au bon agent selon vos règles, les étapes importantes passent par un manager, et les rapports montrent ce qui avance et ce qui se perd.',
    metaDescription: 'Atlas Immobilier pour le directeur d’agence : distribution des leads, validation par un manager, rapports par e-mail, gagnés et perdus, rôles et export des données.',
    points: [
      { title: 'Des leads distribués selon vos règles', desc: 'File partagée, agent de l’annonce ou tour de rôle : vous choisissez qui reçoit chaque nouveau contact.', help: { label: 'Choisir la distribution des leads', route: '/biz/aide/distribution-leads' } },
      { title: 'Les étapes clés validées', desc: 'Les passages de statut que vous décidez attendent l’accord d’un manager avant d’être appliqués.', help: { label: 'Suivre un dossier et ses passages à valider', route: '/biz/aide/suivre-un-dossier' } },
      { title: 'Une équipe pilotée avec des chiffres', desc: 'Tableau de bord, rapports envoyés par e-mail, dossiers gagnés et perdus avec leur raison, parcours des dossiers étape par étape.', help: { label: 'Formation : piloter l’agence', route: '/biz/formation/piloter-agence' } },
      { title: 'Chacun ses dossiers, l’agence garde tout', desc: 'Rôles Administrateur, Manager et Agent ; chaque agent peut ne voir que ses dossiers. Quand un agent part, vous désactivez son compte : ses dossiers restent dans l’agence et vous les réattribuez.', help: { label: 'Inviter l’équipe et choisir les rôles', route: '/biz/aide/inviter-equipe' } },
      { title: 'Des mandats en plus', desc: 'Une fois l’agence vérifiée, la bourse aux mandats vous montre les propriétaires de vos villes qui cherchent une agence.', help: { label: 'Recevoir des mandats par la bourse', route: '/biz/aide/bourse-aux-mandats' } },
      { title: 'Vos données à vous', desc: 'L’administrateur exporte toutes les données de l’agence quand il le veut, et la liste des leads s’exporte en CSV.', help: { label: 'Sécurité et données', route: '/biz/securite' } },
    ],
    captures: ['tableau-de-bord', 'pipeline'],
    capturesHeading: 'Ce que vous verrez chaque matin',
    videos: ['demo-agence'],
  },
  agent: {
    key: 'agent',
    eyebrow: 'Pour l’agent immobilier',
    title: 'Vos clients, vos messages et vos visites au même endroit',
    lead: 'Chaque client a son dossier, avec ses messages WhatsApp et ses rendez-vous. Une page vous dit qui attend une réponse, et vos visites arrivent dans votre agenda.',
    metaDescription: 'Atlas Immobilier pour l’agent : dossiers clients, WhatsApp dans le dossier, relances et visites, visites réservées en ligne et agenda exporté.',
    points: [
      { title: 'Un dossier par client', desc: 'Coordonnées, échanges, rendez-vous et biens proposés : tout l’historique du client, de Nouveau à Gagné.', help: { label: 'Suivre un dossier', route: '/biz/aide/suivre-un-dossier' } },
      { title: 'WhatsApp depuis le dossier', desc: 'Vous écrivez au client sur WhatsApp Business depuis son dossier ; si un collègue reprend le client, il voit toute la conversation.', help: { label: 'Écrire au client sur WhatsApp', route: '/biz/aide/whatsapp-dans-le-dossier' } },
      { title: 'Personne sans réponse', desc: 'Relances et visites liste les clients qui attendent une réponse et les visites à planifier. Quand elle affiche « Rien ne vous attend », vous êtes à jour.', help: { label: 'Ne laisser aucun client sans réponse', route: '/biz/aide/relances-et-visites' } },
      { title: 'Des visites sans aller-retour', desc: 'Les clients réservent une visite en ligne, et vos rendez-vous Atlas s’affichent dans Google Agenda, Outlook ou Apple Calendrier.', help: { label: 'Voir vos rendez-vous dans votre agenda', route: '/biz/aide/agenda' } },
      { title: 'Vos annonces publiées vite', desc: 'Vous publiez vos biens sur le portail Atlas Immobilier, sur la page de votre agence.', help: { label: 'Formation : publier et diffuser une annonce', route: '/biz/formation/publier-une-annonce' } },
      { title: 'Une journée type, pas à pas', desc: 'La formation montre comment enchaîner nouveaux leads, relances et visites dans la journée.', help: { label: 'Formation : la journée type d’un agent', route: '/biz/formation/journee-type' } },
    ],
    captures: ['dossier-whatsapp', 'agenda'],
    capturesHeading: 'Ce que vous verrez chaque jour',
    videos: [],
  },
};

export function isRoleKey(v: string | null | undefined): v is RoleKey {
  return v === 'directeur-agence' || v === 'agent';
}
