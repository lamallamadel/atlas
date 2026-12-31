import { Listing } from '../../../services/portail.service';
import { AssistantStep, AssistantTopic } from '../../../services/portal-assistant.service';
import { featureLabel } from '../../../utils/annonce-referentials';

/** Ce dont l'assistant a besoin pour parler : traduction et nombres du portail. */
export interface AssistantI18n {
  t(source: string, params?: Record<string, string | number | null | undefined>): string;
  num(n: number): string;
}

/** Questions sur une annonce auxquelles la version sans IA répond. */
export type FactTopic = 'prix' | 'surface' | 'quartier' | 'equipements' | 'autres' | 'negociation' | 'adresse';

/**
 * Réponse tirée de la fiche publiée seulement (spec des agents, version sans IA) : jamais
 * l'adresse exacte, jamais de remise ni de négociation, rien que la fiche ne dise pas.
 */
export function factAnswer(
  topic: FactTopic,
  l: Listing,
  i18n: AssistantI18n,
  price: (p: number, tx: 'vente' | 'location') => string,
): string {
  switch (topic) {
    case 'prix':
      return l.price > 0
        ? i18n.t('Prix affiché sur la fiche : {prix}.', { prix: price(l.price, l.tx) })
        : i18n.t('La fiche n’indique pas de prix.');
    case 'surface': {
      const parts: string[] = [];
      if (l.surface > 0) parts.push(i18n.t('{n} m²', { n: i18n.num(l.surface) }));
      if (l.pieces) parts.push(i18n.t('{n} pièces', { n: l.pieces }));
      return parts.length
        ? i18n.t('D’après la fiche : {details}.', { details: parts.join(', ') })
        : i18n.t('La fiche n’indique ni la surface ni le nombre de pièces.');
    }
    case 'quartier': {
      const where = l.district
        ? i18n.t('D’après la fiche, le bien est à {quartier}, {ville}.', { quartier: l.district, ville: i18n.t(l.city) })
        : l.city
          ? i18n.t('D’après la fiche, le bien est à {ville} ; le quartier n’est pas indiqué.', { ville: i18n.t(l.city) })
          : i18n.t('La fiche n’indique pas le quartier.');
      return where + ' ' + i18n.t('L’adresse exacte est donnée par l’annonceur.');
    }
    case 'equipements':
      return l.features?.length
        ? i18n.t('Équipements indiqués sur la fiche : {liste}.', {
            liste: l.features.map(f => i18n.t(featureLabel(f))).join(', '),
          })
        : i18n.t('La fiche n’indique pas d’équipements.');
    case 'autres': {
      const items = [
        ...(l.facts ?? []).map(f => `${i18n.t(f.label)} : ${f.value}`),
        ...(l.conditions ?? []),
      ];
      return items.length
        ? i18n.t('Autres informations de la fiche : {liste}.', { liste: items.join(' ; ') })
        : i18n.t('La fiche ne donne pas d’autres informations.');
    }
    case 'negociation':
      return i18n.t('Je ne parle ni de remise ni de négociation : seul l’annonceur peut vous répondre sur le prix.');
    case 'adresse':
      return i18n.t('Je ne donne pas l’adresse exacte. L’annonceur vous la communique, par exemple pour la visite.');
  }
}

/** Budgets proposés pendant la recherche guidée, en MAD (location : par mois). */
export function budgetPresets(tx: 'vente' | 'location'): number[] {
  return tx === 'vente' ? [800000, 1500000, 3000000] : [5000, 10000, 20000];
}

/** Sujet envoyé au serveur pour chaque question sur une annonce. */
export const TOPIC_CODE: Record<FactTopic, AssistantTopic> = {
  prix: 'PRICE',
  surface: 'SURFACE',
  quartier: 'DISTRICT',
  equipements: 'FEATURES',
  autres: 'OTHER',
  adresse: 'ADDRESS',
  negociation: 'NEGOTIATION',
};

/**
 * Étapes transmises avec la demande : celles de l'annonce choisie seulement, les 40 dernières,
 * 600 caractères par texte saisi (limites du serveur).
 */
export function stepsOf(steps: AssistantStep[], annonceId: number): AssistantStep[] {
  return steps
    .filter(s => s.annonceId === annonceId && (s.kind === 'QUESTION' || !!s.text?.trim()))
    .slice(-40)
    .map(s => (s.kind === 'TEXT' ? { ...s, text: s.text!.trim().slice(0, 600) } : s));
}
