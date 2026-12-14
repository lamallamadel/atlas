/**
 * Vidéos du produit (vague 2 du plan « 5 CRM »). Aucune n'est encore tournée : chaque emplacement
 * reste caché en production tant que `ready` est false ; en développement, un cadre
 * « Vidéo à venir » montre sa place. Le scénario de chaque vidéo est dans `VIDEOS.md`.
 *
 * Les vidéos sont servies par la vitrine elle-même (`src/assets/vitrine/videos/`), sans lecteur
 * tiers : aucun cookie ni transfert vers une plateforme vidéo. Pour en publier une : déposer la
 * vidéo (MP4 H.264), son image d'aperçu et ses sous-titres (WebVTT) sous les noms indiqués, puis
 * passer `ready` à true.
 */
export type VideoKey = 'presentation-fr' | 'presentation-darija' | 'demo-agence' | 'demo-promoteur';

export interface VitrineVideo {
  key: VideoKey;
  title: string;
  caption: string;
  /** Durée visée, affichée sous la vidéo (« 3 min »). */
  duration: string;
  /** Langue de la bande son (attribut `lang` du lecteur). */
  lang: 'fr' | 'ar-MA';
  file: string;
  poster: string;
  /** Sous-titres en français, obligatoires avant publication. */
  captions: string;
  ready: boolean;
}

export const VIDEOS: readonly VitrineVideo[] = [
  {
    key: 'presentation-fr',
    title: 'Atlas Immobilier en 3 minutes',
    caption: 'Un lead qui arrive, son dossier, WhatsApp, la visite, puis le pilotage de l’agence.',
    duration: '3 min',
    lang: 'fr',
    file: 'presentation-fr.mp4',
    poster: 'presentation-fr.webp',
    captions: 'presentation-fr.vtt',
    ready: false,
  },
  {
    key: 'presentation-darija',
    title: 'Atlas Immobilier en 3 minutes, en darija',
    caption: 'La même présentation, en darija, sous-titrée en français.',
    duration: '3 min',
    lang: 'ar-MA',
    file: 'presentation-darija.mp4',
    poster: 'presentation-darija.webp',
    captions: 'presentation-darija.vtt',
    ready: false,
  },
  {
    key: 'demo-agence',
    title: 'Démo enregistrée : une journée d’agence',
    caption: 'Distribution des leads, relances, bourse aux mandats et rapports, sur les données d’exemple.',
    duration: '8 min',
    lang: 'fr',
    file: 'demo-agence.mp4',
    poster: 'demo-agence.webp',
    captions: 'demo-agence.vtt',
    ready: false,
  },
  {
    key: 'demo-promoteur',
    title: 'Démo enregistrée : un programme neuf',
    caption: 'Programme et lots, visite 3D, simulateur de crédit, réservation en ligne et statistiques.',
    duration: '6 min',
    lang: 'fr',
    file: 'demo-promoteur.mp4',
    poster: 'demo-promoteur.webp',
    captions: 'demo-promoteur.vtt',
    ready: false,
  },
];

export function videosFor(keys: readonly VideoKey[]): VitrineVideo[] {
  return keys.map(k => VIDEOS.find(v => v.key === k)!).filter(Boolean);
}
