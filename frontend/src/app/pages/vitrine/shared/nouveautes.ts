/**
 * Journal « Nouveautés » de la vitrine (vague 3 du plan « 5 CRM », action 14).
 *
 * Règle : une entrée par changement fusionné sur master et visible par une agence, datée du jour
 * de la fusion, la plus récente en tête. On décrit ce que l'agence voit, pas le code. Une fonction
 * fusionnée mais pas encore ouverte (réglage, validation juridique) le dit dans son texte.
 * Ajouter l'entrée dans la même PR que la fonction.
 */
export interface Nouveaute {
  /** Date de fusion, AAAA-MM-JJ. */
  date: string;
  /** Domaine, affiché en étiquette. */
  area: string;
  title: string;
  points: string[];
  link?: { label: string; route: string };
}

export const NOUVEAUTES: readonly Nouveaute[] = [
  {
    date: '2026-12-23',
    area: 'Sécurité',
    title: 'Messages WhatsApp signés, photos jusqu’à 10 Mo',
    points: [
      'Un message WhatsApp reçu n’est accepté que s’il porte la signature de Meta.',
      'Photos, documents et logos sont acceptés jusqu’à 10 Mo par fichier ; au-delà, un message clair le dit.',
    ],
    link: { label: 'Sécurité et données', route: '/biz/securite' },
  },
  {
    date: '2026-12-22',
    area: 'Intégrations',
    title: 'Des outils de l’agence reliés à Atlas',
    points: [
      'L’API crée des leads, ajoute des notes, lit les annonces publiées et les rendez-vous, et prévient vos outils des nouveaux dossiers, messages et rendez-vous.',
      'Chaque clé a sa portée (lecture, ou lecture et écriture) et sa limite de requêtes par minute.',
      'Un outil développé pour l’agence peut se relier par OAuth : chaque membre l’autorise, puis retire son autorisation quand il veut.',
    ],
    link: { label: 'Lire la documentation de l’API', route: '/biz/api' },
  },
  {
    date: '2026-12-18',
    area: 'Annonces',
    title: 'Une annonce en cinq étapes, des rapports en français',
    points: [
      'La création d’une annonce se fait par étapes : Infos de base, Localisation, Caractéristiques, Photos, Description et publication. La saisie est gardée quand on revient à une étape.',
      'Les annonces s’affichent en liste avec aperçu ou en cartes.',
      'Les rapports sont en français, à l’écran comme en CSV et en PDF, et les indicateurs sans donnée affichent « — » au lieu de 0.',
    ],
    link: { label: 'Formation : publier et diffuser une annonce', route: '/biz/formation/publier-une-annonce' },
  },
  {
    date: '2026-12-17',
    area: 'Mandats',
    title: 'La bourse aux mandats sur une seule page',
    points: [
      'Quatre onglets : Bourse, Demandes directes, Mes propositions et Mandats. Le nombre d’un onglet dit ce qui attend l’agence.',
      'La réponse s’écrit à côté de la demande, et un texte commencé est gardé.',
    ],
    link: { label: 'Recevoir des mandats par la bourse aux mandats', route: '/biz/aide/bourse-aux-mandats' },
  },
  {
    date: '2026-12-16',
    area: 'Dossiers',
    title: 'La fiche d’un dossier autour de l’onglet Suivi',
    points: [
      'En haut, le client, les boutons d’appel et les étapes du dossier, à choisir d’un clic.',
      'L’onglet Suivi montre le projet du client, les échanges et les biens qui lui correspondent, avec « Envoyer » et « Visite » sur place.',
      'Cinq onglets au lieu de dix : Suivi, Rendez-vous, Compromis et documents, Client et accords, Activité.',
    ],
    link: { label: 'Suivre un dossier, du premier contact à la signature', route: '/biz/aide/suivre-un-dossier' },
  },
  {
    date: '2026-12-14',
    area: 'Accès',
    title: 'Un refus d’accès qui dit pourquoi',
    points: [
      'Quand un compte n’est rattaché à aucune agence ou n’a pas le rôle demandé, la page d’accès refusé en donne la raison.',
      'Elle montre le compte, ses rôles et son agence, et propose d’aller à son espace, de revenir en arrière ou de se reconnecter.',
    ],
    link: { label: 'Inviter l’équipe et choisir les rôles', route: '/biz/aide/inviter-equipe' },
  },
  {
    date: '2026-12-13',
    area: 'Aide',
    title: 'Centre d’aide, formation et cours CRM',
    points: [
      '11 articles d’aide, 5 modules de formation à l’outil et 6 leçons de cours CRM, ouverts à tous depuis le pied de page.',
    ],
    link: { label: 'Centre d’aide', route: '/biz/aide' },
  },
  {
    date: '2026-12-13',
    area: 'Mandats',
    title: 'Le document de mandat, depuis la bourse aux mandats',
    points: [
      'Un mandat accepté sur la bourse produit son document : parties, bien, durée, commission et qui la paie, prestations.',
      'La signature en ligne du propriétaire et de l’agence s’ouvrira quand le modèle aura été validé par un juriste ; d’ici là, le mandat se signe sur papier.',
    ],
    link: { label: 'Recevoir des mandats par la bourse aux mandats', route: '/biz/aide/bourse-aux-mandats' },
  },
  {
    date: '2026-12-13',
    area: 'Sécurité',
    title: 'Sécurité renforcée',
    points: [
      'Une connexion qui ne porte aucune agence est refusée.',
      'Le portail public limite le nombre de demandes par adresse, réservation de lot en ligne comprise.',
      'Les sauvegardes de la base de données sont outillées.',
    ],
    link: { label: 'Sécurité et données', route: '/biz/securite' },
  },
];

/**
 * « 14 décembre 2026 » ; en arabe, mois en usage au Maroc et chiffres occidentaux
 * (« 14 دجنبر 2026 »).
 */
export function formatNouveauteDate(iso: string, lang: 'fr' | 'ar' = 'fr'): string {
  const [y, m, d] = iso.split('-').map(Number);
  return new Intl.DateTimeFormat(lang === 'ar' ? 'ar-MA-u-nu-latn' : 'fr-FR', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' })
    .format(new Date(Date.UTC(y, m - 1, d)));
}
