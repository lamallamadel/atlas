/**
 * Référentiels des annonces : catégories, types, équipements, états. Les codes sont ceux du
 * serveur (`AnnonceFeature`, états du brain) ; les libellés français ne vivent qu'ici.
 */

export interface RefOption { value: string; label: string; }

export const CATEGORY_OPTIONS: RefOption[] = [
  { value: 'APARTMENT', label: 'Appartement' },
  { value: 'HOUSE', label: 'Maison' },
  { value: 'VILLA', label: 'Villa' },
  { value: 'RIAD', label: 'Riad' },
  { value: 'STUDIO', label: 'Studio' },
  { value: 'DUPLEX', label: 'Duplex' },
  { value: 'LAND', label: 'Terrain' },
  { value: 'OFFICE', label: 'Bureau' },
  { value: 'COMMERCIAL', label: 'Local commercial' },
  { value: 'WAREHOUSE', label: 'Entrepôt' },
  { value: 'FARM', label: 'Ferme' },
];

/** Types proposés à la saisie ; RENTAL et LEASE existent encore sur d'anciennes annonces. */
export const TYPE_OPTIONS: RefOption[] = [
  { value: 'SALE', label: 'Vente' },
  { value: 'RENT', label: 'Location' },
  { value: 'SEASONAL', label: 'Location saisonnière' },
  { value: 'EXCHANGE', label: 'Échange' },
];

const TYPE_LABELS: Record<string, string> = {
  SALE: 'Vente', RENT: 'Location', SEASONAL: 'Location saisonnière', RENTAL: 'Location', LEASE: 'Location (bail)', EXCHANGE: 'Échange',
};

export const FEATURE_OPTIONS: RefOption[] = [
  { value: 'parking', label: 'Parking' },
  { value: 'ascenseur', label: 'Ascenseur' },
  { value: 'piscine', label: 'Piscine' },
  { value: 'jardin', label: 'Jardin' },
  { value: 'terrasse', label: 'Terrasse' },
  { value: 'balcon', label: 'Balcon' },
  { value: 'climatisation', label: 'Climatisation' },
  { value: 'chauffage', label: 'Chauffage' },
  { value: 'cuisine_equipee', label: 'Cuisine équipée' },
  { value: 'concierge', label: 'Concierge' },
  { value: 'cheminee', label: 'Cheminée' },
  { value: 'vue_mer', label: 'Vue mer' },
  { value: 'cave', label: 'Cave' },
  { value: 'double_vitrage', label: 'Double vitrage' },
  { value: 'internet', label: 'Internet / fibre' },
  { value: 'acces_pmr', label: 'Accès PMR' },
];

export const CONDITION_OPTIONS: RefOption[] = [
  { value: 'neuf', label: 'Neuf' },
  { value: 'bon_etat', label: 'Bon état' },
  { value: 'a_rafraichir', label: 'À rafraîchir' },
  { value: 'a_renover', label: 'À rénover' },
];

function labelOf(options: RefOption[], value: string | null | undefined): string {
  if (!value) return '';
  return options.find(o => o.value === value)?.label ?? value;
}

export const categoryLabel = (v: string | null | undefined): string => labelOf(CATEGORY_OPTIONS, v);
/** Code de la catégorie : d'anciennes annonces ont gardé le nom français (« Appartement »). */
export const categoryCode = (v: string | null | undefined): string =>
  CATEGORY_OPTIONS.find(o => o.label.toLowerCase() === v?.trim().toLowerCase())?.value ?? v ?? '';
export const featureLabel = (v: string | null | undefined): string => labelOf(FEATURE_OPTIONS, v);
export const conditionLabel = (v: string | null | undefined): string => labelOf(CONDITION_OPTIONS, v);
export const typeLabel = (v: string | null | undefined): string => (v && TYPE_LABELS[v]) || v || '';

/** Catégories où pièces, chambres et salles de bain n'ont pas de sens. */
const NO_ROOMS = new Set(['LAND', 'FARM']);
/** Catégories professionnelles : des pièces oui, des chambres non. */
const PROFESSIONAL = new Set(['OFFICE', 'COMMERCIAL', 'WAREHOUSE']);

export function showsRooms(category: string | null | undefined): boolean {
  return !category || !NO_ROOMS.has(category);
}
export function showsBedrooms(category: string | null | undefined): boolean {
  return showsRooms(category) && !(category && PROFESSIONAL.has(category));
}
export function showsFurnished(category: string | null | undefined): boolean {
  return showsBedrooms(category);
}

/** Conditions de location (clés de `rules_json` lues par Atlas) → phrases françaises. */
export interface RentalConditions {
  petsAllowed?: boolean;
  smokingAllowed?: boolean;
  guarantorRequired?: boolean;
  chargesIncluded?: boolean;
  minLeaseMonths?: number;
  depositMonths?: number;
  monthlyCharges?: number;
  availableFrom?: string;
}

export const RENT_TYPES = new Set(['RENT', 'RENTAL', 'LEASE', 'SEASONAL']);
export const isRentType = (t: string | null | undefined): boolean => !!t && RENT_TYPES.has(t);

export function conditionSentences(c: RentalConditions | null | undefined): string[] {
  if (!c) return [];
  const out: string[] = [];
  if (typeof c.petsAllowed === 'boolean') out.push(c.petsAllowed ? 'Animaux acceptés' : 'Animaux non acceptés');
  if (typeof c.smokingAllowed === 'boolean') out.push(c.smokingAllowed ? 'Fumeurs acceptés' : 'Non-fumeur');
  if (typeof c.minLeaseMonths === 'number') out.push(`Durée minimale : ${c.minLeaseMonths} mois`);
  if (typeof c.depositMonths === 'number') {
    out.push(c.depositMonths === 0 ? 'Pas de dépôt de garantie' : `Dépôt de garantie : ${c.depositMonths} mois`);
  }
  if (typeof c.guarantorRequired === 'boolean') out.push(c.guarantorRequired ? 'Garant exigé' : 'Pas de garant exigé');
  if (typeof c.chargesIncluded === 'boolean') out.push(c.chargesIncluded ? 'Charges comprises' : 'Charges en sus');
  if (typeof c.monthlyCharges === 'number') {
    out.push(`Charges mensuelles : ${new Intl.NumberFormat('fr-FR').format(c.monthlyCharges)}`);
  }
  if (c.availableFrom) {
    const d = new Date(c.availableFrom + 'T00:00:00');
    if (!isNaN(d.getTime())) out.push(`Disponible à partir du ${d.toLocaleDateString('fr-FR')}`);
  }
  return out;
}

const norm = (t: string): string => t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/** Mots que la lecture des photos peut employer pour chaque équipement (sans accent). */
const VISION_SYNONYMS: Record<string, string[]> = {
  parking: ['parking', 'garage', 'stationnement', 'box'],
  ascenseur: ['ascenseur'],
  piscine: ['piscine'],
  jardin: ['jardin', 'pelouse'],
  terrasse: ['terrasse'],
  balcon: ['balcon'],
  climatisation: ['climatisation', 'climatiseur', 'clim'],
  chauffage: ['chauffage', 'radiateur'],
  cuisine_equipee: ['cuisine equipee', 'cuisine amenagee'],
  concierge: ['concierge', 'gardien'],
  cheminee: ['cheminee'],
  vue_mer: ['vue mer', 'vue sur la mer', 'vue sur mer', 'front de mer'],
  cave: ['cave'],
  double_vitrage: ['double vitrage'],
};

/** Code d'équipement correspondant à un libellé lu sur les photos ; null si aucun ne correspond. */
export function featureCodeFromVisionLabel(label: string | null | undefined): string | null {
  if (!label) return null;
  const text = norm(label);
  for (const [code, words] of Object.entries(VISION_SYNONYMS)) {
    if (words.some(w => text === w || new RegExp(`\\b${w}s?\\b`).test(text))) return code;
  }
  return null;
}
