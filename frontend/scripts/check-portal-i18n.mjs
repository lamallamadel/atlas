#!/usr/bin/env node
// Vérifie que chaque texte du portail passé au filtre `t` (ou à `i18n.t(...)`) a sa traduction
// arabe dans src/app/i18n/portal-messages.ar.ts. Usage : npm run check:portal-i18n
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

const ROOTS = [
  'src/app/pages/portail', 'src/app/layout/public-layout', 'src/app/services/portail.service.ts',
  // Pages de la vitrine traduites (voir VITRINE_AR_PAGES).
  'src/app/pages/vitrine/home', 'src/app/pages/vitrine/tarifs', 'src/app/pages/vitrine/demo',
  'src/app/pages/vitrine/contact', 'src/app/pages/vitrine/shared/maroc-band.component.ts',
];
const dict = readFileSync('src/app/i18n/portal-messages.ar.ts', 'utf8')
  + readFileSync('src/app/i18n/vitrine-messages.ar.ts', 'utf8');
const keys = new Set();
for (const m of dict.matchAll(/^\s*(?:'((?:[^'\\]|\\.)*)'|"((?:[^"\\]|\\.)*)")\s*:/gm)) {
  keys.add((m[1] ?? m[2]).replace(/\\(['"\\])/g, '$1'));
}

const files = [];
const walk = p => statSync(p).isDirectory() ? readdirSync(p).forEach(f => walk(join(p, f))) : /\.(html|ts)$/.test(p) && !p.endsWith('.spec.ts') && files.push(p);
ROOTS.forEach(walk);

// Tout littéral d'une expression qui se termine par le filtre `| t` (interpolation ou liaison),
// sauf ceux d'une comparaison (=== 'vente'), plus les appels i18n.t('…').
const LITERAL = /'((?:[^'\\]|\\.)*)'/g;
const missing = new Map();
const check = (raw, f) => {
  const key = raw.replace(/\\(['"\\])/g, '$1');
  if (key && !keys.has(key)) missing.set(key, f);
};
for (const f of files) {
  // Gabarits en ligne (fichiers .ts) : « \\' » dans la source est « \' » pour Angular.
  const src = readFileSync(f, 'utf8').replace(/\\\\'/g, "\\'");
  for (const m of src.matchAll(/\|\s*t\b(?!\w)/g)) {
    const before = src.slice(0, m.index);
    const from = Math.max(before.lastIndexOf('{{'), before.lastIndexOf('="'));
    if (from < 0) continue;
    const segment = before.slice(from);
    // Dans une interpolation, un texte avec apostrophe s'écrit entre guillemets doubles.
    const literals = segment.startsWith('{{') ? /'((?:[^'\\]|\\.)*)'|"([^"\n]*)"/g : LITERAL;
    for (const lit of segment.matchAll(literals)) {
      const prefix = segment.slice(0, lit.index).trimEnd();
      if (/(===|!==|==|!=)$/.test(prefix)) continue;
      check(lit[1] ?? lit[2], f);
    }
  }
  for (const m of src.matchAll(/i18n\.t\(\s*'((?:[^'\\]|\\.)*)'/g)) check(m[1], f);
}
if (missing.size) {
  console.error(`check-portal-i18n: ${missing.size} texte(s) sans traduction arabe :`);
  for (const [k, f] of missing) console.error(`  - "${k}"  (${f})`);
  process.exit(1);
}
console.log(`check-portal-i18n: OK (${keys.size} traductions, ${files.length} fichiers)`);
