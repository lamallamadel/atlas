/**
 * Contenus éditoriaux de la vitrine (centre d'aide, formation à l'outil, cours CRM).
 * Les textes vivent dans des fichiers de données : un article = une liste de blocs simples,
 * rendus par RessourceArticleComponent. Pas de HTML dans les données.
 */
export type Block =
  | { kind: 'p'; text: string }
  | { kind: 'h2'; text: string }
  | { kind: 'ul'; items: string[] }
  | { kind: 'ol'; items: string[] }
  | { kind: 'tip'; text: string };

export interface Article {
  slug: string;
  title: string;
  /** Une phrase : sert de résumé dans les listes et de meta description. */
  summary: string;
  /** Temps de lecture ou durée du module, en minutes. */
  minutes: number;
  blocks: Block[];
}

export interface Section {
  title: string;
  articles: Article[];
}

export type CollectionKey = 'aide' | 'formation' | 'cours-crm';

export interface Collection {
  key: CollectionKey;
  /** Adresse de la page d'accueil de la collection, ex. `/biz/aide`. */
  basePath: string;
  eyebrow: string;
  title: string;
  lead: string;
  metaDescription: string;
  /** Libellé du temps : « min de lecture » ou « min ». */
  minutesLabel: string;
  sections: Section[];
}

export const p = (text: string): Block => ({ kind: 'p', text });
export const h2 = (text: string): Block => ({ kind: 'h2', text });
export const ul = (...items: string[]): Block => ({ kind: 'ul', items });
export const ol = (...items: string[]): Block => ({ kind: 'ol', items });
export const tip = (text: string): Block => ({ kind: 'tip', text });

/** Tous les articles d'une collection, dans l'ordre de lecture. */
export function articlesOf(c: Collection): Article[] {
  return c.sections.flatMap(s => s.articles);
}
