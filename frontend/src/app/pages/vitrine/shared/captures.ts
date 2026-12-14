/**
 * Captures du produit montrées sur la vitrine (vague 1 du plan « 5 CRM »).
 *
 * Règles : captures de la vraie application, sur les données d'exemple ou de démo uniquement
 * (aucun nom, téléphone ni e-mail d'une vraie personne), une seule idée par capture.
 * Pour en publier une : déposer le fichier dans `src/assets/vitrine/captures/` sous le nom
 * indiqué dans `file`, puis passer `ready` à true. Tant que `ready` est false, la capture
 * n'apparaît pas en production ; en développement, un cadre « capture à venir » montre sa place.
 * Voir `CAPTURES.md` (même dossier) pour l’écran à capturer.
 */
export interface VitrineCapture {
  key: CaptureKey;
  title: string;
  caption: string;
  /** Repères annotés sous la capture : ce que l'œil doit voir. */
  points: string[];
  file: string;
  alt: string;
  ready: boolean;
}

export type CaptureKey = 'pipeline' | 'dossier-whatsapp' | 'bourse' | 'agenda' | 'tableau-de-bord' | 'programme';

export const CAPTURES: readonly VitrineCapture[] = [
  {
    key: 'pipeline',
    title: 'Le pipeline des dossiers',
    caption: 'Chaque demande devient un dossier qui avance d’étape en étape, de Nouveau à Gagné.',
    points: ['Une colonne par étape', 'Le filtre par agent', 'La source de chaque prospect'],
    file: 'pipeline.webp',
    alt: 'Pipeline des dossiers dans Atlas Immobilier, une colonne par étape',
    ready: false,
  },
  {
    key: 'dossier-whatsapp',
    title: 'Le dossier client, avec WhatsApp',
    caption: 'Messages WhatsApp, appels, rendez-vous et notes dans le fil du dossier, visibles par l’équipe.',
    points: ['Les messages WhatsApp dans le fil', 'Le prochain rendez-vous', 'L’étape du dossier'],
    file: 'dossier-whatsapp.webp',
    alt: 'Dossier client dans Atlas Immobilier avec la conversation WhatsApp',
    ready: false,
  },
  {
    key: 'bourse',
    title: 'La bourse aux mandats',
    caption: 'Les propriétaires de votre ville qui cherchent une agence, et les propositions que vous leur faites.',
    points: ['Les demandes des propriétaires', 'Votre proposition et sa commission', 'Le suivi de la réponse'],
    file: 'bourse-aux-mandats.webp',
    alt: 'Bourse aux mandats dans Atlas Immobilier',
    ready: false,
  },
  {
    key: 'agenda',
    title: 'L’agenda de l’équipe',
    caption: 'Visites et rappels de toute l’équipe, avec l’export vers votre agenda habituel.',
    points: ['Les visites réservées en ligne', 'Les rappels de relance', 'L’export vers votre agenda'],
    file: 'agenda.webp',
    alt: 'Agenda des visites dans Atlas Immobilier',
    ready: false,
  },
  {
    key: 'tableau-de-bord',
    title: 'Le tableau de bord',
    caption: 'Indicateurs clés, derniers dossiers et annonces récentes : l’activité de l’agence en un écran.',
    points: ['Les indicateurs clés', 'Les derniers dossiers', 'Les annonces récentes'],
    file: 'tableau-de-bord.webp',
    alt: 'Tableau de bord de l’agence dans Atlas Immobilier',
    ready: false,
  },
  {
    key: 'programme',
    title: 'La page publique d’un programme',
    caption: 'Visite 3D, lots disponibles, simulateur de crédit et réservation en ligne par l’acheteur.',
    points: ['La visite 3D', 'Les lots encore disponibles', 'Le simulateur de crédit'],
    file: 'programme.webp',
    alt: 'Page publique d’un programme neuf sur le portail Atlas Immobilier',
    ready: false,
  },
];

export function capturesFor(keys: readonly CaptureKey[]): VitrineCapture[] {
  return keys.map(k => CAPTURES.find(c => c.key === k)!).filter(Boolean);
}
