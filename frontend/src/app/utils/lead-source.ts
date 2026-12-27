/**
 * Libellés des sources d'un prospect.
 *
 * `leadSource` est un texte : soit un code posé par Atlas (`PORTAIL`, `VITRINE`, `BOURSE_MANDATS`,
 * `UNKNOWN` dans les rapports), soit ce que l'agent a saisi (« Mubawab », « Recommandation »…).
 * `source` est le canal (`WEB`, `PHONE`…). On n'affiche jamais un code brut.
 */
const CODES: Record<string, string> = {
  PORTAIL: 'Portail Atlas',
  VITRINE: 'Site vitrine Atlas',
  BOURSE_MANDATS: 'Bourse aux mandats',
  API: 'API publique',
  UNKNOWN: 'Non renseignée',
};

const CHANNELS: Record<string, string> = {
  WEB: 'Site web',
  MOBILE: 'Application mobile',
  PHONE: 'Téléphone',
  EMAIL: 'E-mail',
  REFERRAL: 'Recommandation',
  WALK_IN: 'Visite en agence',
  SOCIAL_MEDIA: 'Réseaux sociaux',
  UNKNOWN: 'Non renseignée',
};

/** Sources courantes saisies ou importées en anglais : affichées en français. */
const ENGLISH: Record<string, string> = {
  website: 'Site web',
  web: 'Site web',
  'walk in': 'Visite en agence',
  phone: 'Téléphone',
  'phone call': 'Téléphone',
  call: 'Téléphone',
  email: 'E-mail',
  referral: 'Recommandation',
  'social media': 'Réseaux sociaux',
  'mobile app': 'Application mobile',
  mobile: 'Application mobile',
  advertisement: 'Publicité',
  other: 'Autre',
  unknown: 'Non renseignée',
};

/** Libellé d'une source saisie ou d'un code Atlas ; un autre texte est rendu tel quel. */
export function leadSourceLabel(value: string | null | undefined): string {
  const v = (value ?? '').trim();
  if (!v) {
    return CODES['UNKNOWN'];
  }
  return CODES[v.toUpperCase()] ?? ENGLISH[fold(v).replace(/[\s_-]+/g, ' ')] ?? v;
}

/** Libellé du canal (`WEB`, `PHONE`…), en majuscules ou en minuscules. */
export function dossierChannelLabel(value: string | null | undefined): string {
  const v = (value ?? '').trim();
  return CHANNELS[v.toUpperCase()] ?? (v || CHANNELS['UNKNOWN']);
}

/** Ce qu'on affiche d'un dossier : sa source, sinon son canal, sinon rien. */
export function dossierOriginLabel(d: {
  leadSource?: string | null;
  source?: string | null;
}): string | null {
  if (d.leadSource?.trim()) {
    return leadSourceLabel(d.leadSource);
  }
  if (d.source?.trim()) {
    return dossierChannelLabel(d.source);
  }
  return null;
}

function fold(s: string): string {
  return s
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .trim();
}

/**
 * Texte à envoyer au filtre « source » de l'API (comparaison « contient », sans casse) : un
 * libellé Atlas tapé par l'agent (« Bourse aux mandats », « portail ») devient son code.
 */
export function leadSourceQuery(typed: string): string {
  const t = fold(typed);
  if (!t) {
    return '';
  }
  for (const [code, label] of Object.entries(CODES)) {
    if (code === 'UNKNOWN') {
      continue;
    }
    if (fold(label).includes(t) || t.includes(fold(label))) {
      return code;
    }
  }
  return typed.trim();
}
