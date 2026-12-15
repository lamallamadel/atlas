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
