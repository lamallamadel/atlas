/**
 * Couleurs de marque d'une agence (SF-13, EX-MB-004). La couleur principale remplace le marine
 * d'Atlas, la couleur d'accent remplace le cuivre des boutons. Le serveur refuse une couleur qui
 * offre moins de 4,5:1 sous un texte blanc ; la même règle est vérifiée ici avant l'envoi.
 */

export const MIN_CONTRAST_WITH_WHITE = 4.5;

const HEX = /^#[0-9a-f]{6}$/;

/** `#rrggbb` en minuscules, ou null pour une valeur vide ou mal écrite. */
export function normalizeHex(value: string | null | undefined): string | null {
  if (!value) return null;
  let c = value.trim().toLowerCase();
  if (c && !c.startsWith('#')) c = '#' + c;
  return HEX.test(c) ? c : null;
}

function rgb(hex: string): [number, number, number] {
  const n = parseInt(hex.slice(1), 16);
  return [(n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff];
}

function toHex([r, g, b]: [number, number, number]): string {
  const h = (v: number) => Math.round(Math.min(255, Math.max(0, v))).toString(16).padStart(2, '0');
  return `#${h(r)}${h(g)}${h(b)}`;
}

/** Rapport de contraste WCAG entre la couleur et le blanc (1 à 21). */
export function contrastWithWhite(hex: string): number {
  const lin = (v: number) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
  };
  const [r, g, b] = rgb(hex);
  const l = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
  return 1.05 / (l + 0.05);
}

/** Erreur à afficher sous le champ, ou null (vide accepté : couleur d'Atlas). */
export function brandColorError(value: string | null | undefined): string | null {
  if (!value || !value.trim()) return null;
  const c = normalizeHex(value);
  if (!c) return 'Écrivez la couleur en six chiffres hexadécimaux, par exemple #0d2c4a.';
  return contrastWithWhite(c) < MIN_CONTRAST_WITH_WHITE
    ? 'Trop claire : un texte blanc posé dessus ne se lirait pas. Choisissez une teinte plus foncée.'
    : null;
}

/** Mélange la couleur avec une autre : 0 garde la couleur, 1 donne l'autre. */
export function mix(hex: string, other: string, amount: number): string {
  const a = rgb(hex);
  const b = rgb(other);
  return toHex([0, 1, 2].map((i) => a[i] + (b[i] - a[i]) * amount) as [number, number, number]);
}

/**
 * Variables du design system qui portent la marque de l'agence. Vide sans couleur : les couleurs
 * d'Atlas restent. À n'appliquer qu'en thème clair : le thème sombre a ses propres teintes.
 */
export function agencyThemeVars(brandColor: string | null | undefined, accentColor: string | null | undefined): Record<string, string> {
  const vars: Record<string, string> = {};
  const brand = normalizeHex(brandColor);
  if (brand) {
    vars['--ds-marine'] = brand;
    vars['--ds-marine-light'] = mix(brand, '#ffffff', 0.15);
    vars['--ds-marine-hover'] = mix(brand, '#000000', 0.25);
    vars['--ds-marine-hl'] = mix(brand, '#ffffff', 0.85);
  }
  const accent = normalizeHex(accentColor);
  if (accent) {
    vars['--ds-primary'] = accent;
    vars['--ds-primary-hover'] = mix(accent, '#000000', 0.12);
    vars['--ds-primary-active'] = mix(accent, '#000000', 0.3);
    vars['--ds-primary-hl'] = mix(accent, '#ffffff', 0.75);
    vars['--ds-primary-subtle'] = mix(accent, '#ffffff', 0.92);
  }
  return vars;
}

/** Noms de toutes les variables que {@link agencyThemeVars} peut poser. */
export const AGENCY_THEME_VAR_NAMES = Object.keys(agencyThemeVars('#000000', '#000000'));

/** Pose (ou retire, avec un objet vide) les couleurs de l'agence sur un élément. */
export function applyAgencyTheme(el: HTMLElement, vars: Record<string, string>): void {
  for (const name of AGENCY_THEME_VAR_NAMES) {
    if (vars[name]) el.style.setProperty(name, vars[name]);
    else el.style.removeProperty(name);
  }
}
