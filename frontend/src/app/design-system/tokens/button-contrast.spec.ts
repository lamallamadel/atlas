import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

/** Rapport de contraste WCAG entre deux couleurs #rrggbb. */
function contrast(a: string, b: string): number {
  const lum = (hex: string) => {
    const [r, g, bl] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
      .map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
    return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
  };
  const [lo, hi] = [lum(a), lum(b)].sort((x, y) => x - y);
  return (hi + 0.05) / (lo + 0.05);
}

/** Valeur d'un jeton dans le bloc clair (1re occurrence) ou sombre (2e). */
function token(css: string, name: string, theme: 0 | 1): string {
  const all = [...css.matchAll(new RegExp(`--${name}:\\s*(#[0-9a-fA-F]{6})`, 'g'))].map((m) => m[1]);
  return all[theme];
}

describe('Boutons du design system : contraste du texte, survol compris', () => {
  const css = readFileSync(resolve(process.cwd(), 'src/app/design-system/tokens/_ds-tokens.scss'), 'utf8');
  for (const theme of [0, 1] as const) {
    const ink = token(css, 'ds-text-inverse', theme);
    for (const bg of ['ds-marine', 'ds-marine-hover', 'ds-primary', 'ds-primary-hover']) {
      it(`${bg} (${theme ? 'sombre' : 'clair'}) ≥ 4,5:1`, () => {
        expect(contrast(token(css, bg, theme), ink)).toBeGreaterThanOrEqual(4.5);
      });
    }
  }
});
