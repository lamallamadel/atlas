import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, resolve } from 'node:path';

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

const root = resolve(process.cwd(), 'src');
const css = readFileSync(join(root, 'app/design-system/tokens/_ds-tokens.scss'), 'utf8');

/** Valeur #rrggbb d'un jeton dans le bloc clair (0) ou sombre (1). */
function hex(name: string, theme: 0 | 1): string {
  return [...css.matchAll(new RegExp(`--${name}:\\s*(#[0-9a-fA-F]{6})`, 'g'))].map((m) => m[1])[theme];
}

/** Suit un alias (var(--ds-x)) jusqu'à sa couleur. */
function resolveColor(name: string, theme: 0 | 1, depth = 0): string {
  const direct = hex(name, theme);
  if (direct) return direct;
  const alias = css.match(new RegExp(`--${name}:\\s*var\\(--([\\w-]+)\\)`));
  if (!alias || depth > 5) throw new Error(`--${name} introuvable`);
  return resolveColor(alias[1], theme, depth + 1);
}

function files(dir: string, out: string[] = []): string[] {
  for (const f of readdirSync(dir)) {
    const p = join(dir, f);
    if (statSync(p).isDirectory()) files(p, out);
    else if (/\.(ts|html|scss|css)$/.test(f) && !f.endsWith('.spec.ts')) out.push(p);
  }
  return out;
}

describe('Jetons du design system appelés par les écrans', () => {
  it('chaque var(--ds-…) employé existe dans les jetons', () => {
    const defined = new Set<string>();
    for (const f of files(root)) for (const m of readFileSync(f, 'utf8').matchAll(/(--ds-[\w-]+)\s*:/g)) defined.add(m[1]);
    const missing = new Set<string>();
    for (const f of files(join(root, 'app'))) {
      for (const m of readFileSync(f, 'utf8').matchAll(/var\((--ds-[\w-]+)/g)) if (!defined.has(m[1])) missing.add(m[1]);
    }
    expect([...missing].sort()).toEqual([]);
  });

  for (const theme of [0, 1] as const) {
    const name = theme ? 'sombre' : 'clair';
    it(`texte d'avertissement et d'erreur lisible sur une carte (${name}) ≥ 4,5:1`, () => {
      const surface = hex('ds-surface', theme);
      for (const t of ['ds-warning-dark', 'ds-warning-text', 'ds-error-text', 'ds-danger']) {
        expect(contrast(resolveColor(t, theme), surface)).toBeGreaterThanOrEqual(4.5);
      }
    });
    it(`fond gris clair distinct de la carte et texte lisible dessus (${name})`, () => {
      const subtle = resolveColor('ds-bg-subtle', theme);
      expect(subtle).not.toBe(hex('ds-surface', theme));
      expect(contrast(hex('ds-text', theme), subtle)).toBeGreaterThanOrEqual(4.5);
      expect(contrast(hex('ds-text-muted', theme), subtle)).toBeGreaterThanOrEqual(4.5);
    });
  }
});
