import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

/**
 * Nouvelle annonce et fiche dossier : les marges, espacements et décalages écrits
 * dans les styles en ligne passent par les espacements du design system
 * (--ds-space-*), sauf une valeur qui n'y a pas d'équivalent exact.
 */
const SANS_EQUIVALENT = new Set(['gap: 6px']);

describe('Styles en ligne : espacements du design system', () => {
  for (const file of ['src/app/pages/annonces/annonce-create.component.html', 'src/app/pages/dossiers/dossier-detail.component.html']) {
    it(file.split('/').pop()!, () => {
      const html = readFileSync(resolve(process.cwd(), file), 'utf8');
      const raw: string[] = [];
      for (const m of html.matchAll(/style="([^"]*)"/g)) {
        for (const decl of m[1].split(';')) {
          const [prop, value = ''] = decl.split(':').map((x) => x.trim());
          if (/^(margin|padding|gap|row-gap|column-gap|top|right|bottom|left)(-|$)/.test(prop) && /\d+px/.test(value)) {
            raw.push(`${prop}: ${value}`);
          }
        }
      }
      expect(raw.filter((d) => !SANS_EQUIVALENT.has(d))).toEqual([]);
    });
  }
});
