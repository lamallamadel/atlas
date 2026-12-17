// Résumé en Markdown du passage médian de Lighthouse CI (résumé du job et commentaire de PR).
// Les seuils sont lus dans lighthouserc.json : un seul endroit à changer.
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const manifest = path.join(root, 'lighthouse-reports', 'manifest.json');
if (!fs.existsSync(manifest)) {
  console.log('## Lighthouse\n\nAucun rapport : la mesure n’a pas abouti.');
  process.exit(0);
}
const { assertions } = JSON.parse(fs.readFileSync(path.join(root, 'lighthouserc.json'), 'utf8')).ci.assert;
const run = JSON.parse(fs.readFileSync(manifest, 'utf8')).find((r) => r.isRepresentativeRun);
const report = JSON.parse(fs.readFileSync(run.jsonPath, 'utf8'));

const rows = Object.entries(assertions).map(([key, [, limit]]) => {
  const category = key.startsWith('categories:') ? report.categories[key.slice(11)] : null;
  if (category) {
    const score = Math.round(category.score * 100);
    return [category.title, `${score} / 100`, `≥ ${limit.minScore * 100}`, category.score >= limit.minScore];
  }
  const audit = report.audits[key];
  if ('maxNumericValue' in limit) {
    return [audit.title, audit.displayValue, `≤ ${limit.maxNumericValue}`, audit.numericValue <= limit.maxNumericValue];
  }
  const ok = audit.score === null || audit.score >= limit.minScore;
  return [audit.title, ok ? 'oui' : 'non', 'oui', ok];
});
console.log('## Lighthouse (page d’accueil, build de production)\n');
console.log('| Mesure | Valeur | Seuil | |\n|---|---|---|---|');
for (const [name, value, limit, ok] of rows) console.log(`| ${name} | ${value} | ${limit} | ${ok ? '✅' : '❌'} |`);
