import { FactTopic } from './assistant-answers';

/**
 * Lecture de ce que le visiteur écrit, sans IA : des mots connus, en français et en arabe. Un
 * texte non reconnu rend `null` ou une liste vide ; l'assistant le dit, il ne devine pas.
 */
export function normalize(text: string): string {
  return text.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f\u0653-\u0655]/g, '').replace(/[’']/g, ' ').replace(/\s+/g, ' ').trim();
}

const TOPICS: [FactTopic, RegExp][] = [
  ['negociation', /negoci|remise|rabais|reduction|baisser|تفاوض|تخفيض/],
  ['prix', /\bprix\b|\bcout|combien (ca |cela )?(coute|vaut)|\bloyer|\btarif|ثمن|سعر/],
  ['surface', /surface|superficie|metres? carres?|\bm2\b|m²|\bpieces?\b|\bchambres?\b|مساحة|غرف/],
  ['adresse', /adresse|\brue\b|عنوان/],
  ['quartier', /quartier|\bou (est|se trouve|se situe)|situe|emplacement|حي\b|موقع/],
  ['equipements', /equipement|parking|garage|ascenseur|balcon|terrasse|jardin|piscine|climatis|chauffage|cuisine|تجهيز|موقف|مصعد/],
  ['autres', /etage|\bannee\b|\bcharges?\b|animaux|meuble|\betat\b|salles? de bain|caution|معلومات|طابق/],
];

/** Sujets de la fiche cités dans la question, deux au plus. */
export function topicsOf(text: string): FactTopic[] {
  const t = normalize(text);
  const found = TOPICS.filter(([, words]) => words.test(t)).map(([topic]) => topic);
  return (found.includes('negociation') ? found.filter(x => x !== 'prix') : found).slice(0, 2);
}

export function wantsVisit(text: string): boolean {
  return /\bvisiter\b|(reserver|demander|prendre|faire|planifier).*(visite|rendez|rdv)|زيارة/.test(normalize(text));
}

export function wantsContact(text: string): boolean {
  return /recontact|contacter|rappele[rz]|\bappele[rz]|\bjoindre\b|parler a|تواصل|اتصل/.test(normalize(text));
}

/** Le visiteur veut signaler l'annonce, ou la dit frauduleuse. */
export function wantsReport(text: string): boolean {
  return /\bsignal(er|e|ement)\b|\barnaques?\b|\bescro(c|cs|querie)\b|\bfraud|بلاغ|تبليغ|احتيال|نصب/.test(normalize(text));
}

export function wantsSearch(text: string): boolean {
  return /\bcherch|recherch|autres? (bien|annonce|logement)|ابحث|أبحث|البحث/.test(normalize(text));
}

/** Lettres arabes : `\b` ne les connaît pas, un mot arabe est borné par ce qui n'en est pas une. */
const AR = '\\u0621-\\u064A';
/**
 * Les mêmes genres de bien qu'en français, au singulier et au pluriel, avec l'article et les
 * particules collées (« الشقة », « بالشقة », « للأرض »). `normalize` a déjà retiré les hamzas.
 */
const PROPERTY_AR = new RegExp(
  `(?<![${AR}])[وبلكف]?(?:ال|لل)?(?:شقة|شقق|فيلا|فيلات|منزل|منازل|رياض|استوديو|ستوديو|ارض|اراضي|بقعة|بقع|مكتب|مكاتب|محل|محلات|دوبلكس)(?![${AR}])`,
);

/** La phrase nomme un genre de bien (« appartement à Tanger », « شقة في طنجة »). */
export function namesProperty(text: string): boolean {
  const t = normalize(text);
  return /\b(appartements?|apparts?|studios?|villas?|maisons?|riads?|duplex|terrains?|bureaux?|locaux)\b/.test(t) || PROPERTY_AR.test(t);
}

export function transactionOf(text: string): 'vente' | 'location' | null {
  const t = normalize(text);
  const buy = /achet|\bachat|\bvente|شراء|اشتري|للبيع/.test(t);
  const rent = /\blouer|\blocation|كراء|ايجار|اكتري/.test(t);
  return buy === rent ? null : buy ? 'vente' : 'location';
}

export function noPreference(text: string): boolean {
  return /peu importe|n importe|sans limite|pas de limite|toutes?( les villes)?$|indifferent|aucune? (limite|preference)|لا يهم|جميع/.test(normalize(text));
}

/** Ville citée, parmi celles du portail (nom français ou traduit). */
export function cityOf(text: string, cities: string[], translate: (c: string) => string): string | null {
  const t = ` ${normalize(text).replace(/[^\p{L}\p{N}]+/gu, ' ')} `;
  const named = (name: string) => {
    const n = normalize(name).replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
    return !!n && t.includes(` ${n} `);
  };
  return cities.find(c => named(c) || named(translate(c))) ?? null;
}

/** Montant en dirhams (« 1 500 000 », « 1,5 million », « 800k ») ; null si illisible ou invraisemblable. */
export function budgetOf(text: string, tx: 'vente' | 'location'): number | null {
  const m = normalize(text).match(/(\d[\d .,]*)(millions?|mdh|m(?![a-z])|مليون|mille|k(?![a-z])|الف)?/);
  if (!m) return null;
  const digits = m[1].replace(/ /g, '').replace(/[.,]+$/, '');
  const value = /^\d{1,3}([.,]\d{3})+$/.test(digits) ? Number(digits.replace(/[.,]/g, '')) : Number(digits.replace(',', '.'));
  const unit = !m[2] ? 1 : /^(k|mille|الف)/.test(m[2]) ? 1_000 : 1_000_000;
  const amount = Math.round(value * unit);
  const [min, max] = tx === 'vente' ? [50_000, 100_000_000] : [500, 500_000];
  return amount >= min && amount <= max ? amount : null;
}

export function roomsOf(text: string): number | null {
  const t = normalize(text);
  const words: Record<string, number> = { une: 1, deux: 2, trois: 3, quatre: 4, cinq: 5, six: 6 };
  const digit = t.match(/\d+/);
  const n = digit ? Number(digit[0]) : (words[t.split(' ').find(w => w in words) ?? ''] ?? 0);
  return n >= 1 && n <= 20 ? n : null;
}
