import { readFileSync } from 'node:fs';
import { expect, agenceNeuve, connecter, sansViolationAxe, test } from './support';

/**
 * Parcours 56 — Estimation d'un bien depuis la fiche d'annonce (SF-33, lot 4 ; EX-AGT-080 à 087 ;
 * R-AGT-18 à 20 ; CA-AGT-041 à 043). L'agent d'estimation allumé, une agence estime son annonce dans
 * une ville où une autre agence publie aussi. Le quartier n'a que deux annonces comparables : aucun
 * chiffre, et « Élargir à la ville ». À l'échelle de la ville, cinq comparables donnent la fourchette,
 * la médiane, le prix au m² et une fiabilité faible. D'une annonce de l'autre agence, l'écran ne montre
 * que le quartier, la surface et le prix au m². Une annonce comparable retirée ensuite ne change pas
 * l'estimation relue. L'estimation porte un argumentaire, écrit par Atlas à partir du calcul, et donne
 * un avis de valeur en PDF (EX-AGT-086 à 088 ; CA-AGT-043, 044) : l'aperçu ne compte pas, le
 * téléchargement est compté sur la carte de l'agent, et le fichier ne cite pas l'autre agence. Chaque
 * état est relu auprès du serveur.
 *
 * La ville est propre au parcours : les annonces des autres parcours n'entrent pas dans le calcul.
 */
test('estimation : comparables insuffisants, élargir à la ville, rien ne désigne l’autre agence', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-ESTA');
  const autre = agenceNeuve('PARC-ESTB');
  const api = apiPour(admin);
  const apiAutre = apiPour(autre);
  const suffixe = Date.now().toString(36).toUpperCase();
  const ville = `Ville ${suffixe}`;
  const bien = (district: string, surface: number, price: number) => ({ city: ville, district, address: `${district}, ${ville}`, surface, price });

  await api.send('PUT', '/api/v1/agents/valuation', { enabled: true });
  const sujet = await api.annoncePubliee(`Appartement à estimer ${suffixe}`, bien('Centre', 100, 1_450_000));
  const voisine = await api.annoncePubliee(`Appartement voisin ${suffixe}`, bien('Centre', 90, 1_080_000));
  // L'autre agence : une annonce dans le même quartier, trois dans un autre quartier de la ville.
  const confrere = await apiAutre.annoncePubliee(`Confrère Centre ${suffixe}`, bien('Centre', 100, 1_300_000));
  await apiAutre.annoncePubliee(`Confrère Plage 1 ${suffixe}`, bien('Plage', 110, 1_540_000));
  await apiAutre.annoncePubliee(`Confrère Plage 2 ${suffixe}`, bien('Plage', 100, 1_500_000));
  const retiree = await apiAutre.annoncePubliee(`Confrère Plage 3 ${suffixe}`, bien('Plage', 100, 1_600_000));
  const fiche = () => api.get(`/api/v1/annonces/${sujet.id}/valuations`);
  expect((await fiche()).latest ?? null).toBeNull();

  // 1. L'onglet « Estimation » reprend le bien de l'annonce ; aucune estimation encore.
  await connecter(page, admin);
  await page.goto(`/pro/annonces/${sujet.id}`);
  await page.getByRole('tab', { name: 'Estimation' }).click();
  await expect(page).toHaveURL(/onglet=estimation/);
  const formulaire = page.getByRole('form', { name: 'Le bien' });
  await expect(formulaire.getByLabel('Ville')).toHaveValue(ville);
  await expect(formulaire.getByLabel('Quartier')).toHaveValue('Centre');
  await expect(formulaire.getByLabel('Surface, en m²')).toHaveValue('100');
  await expect(page.getByText('Aucune estimation pour cette annonce', { exact: true })).toBeVisible();
  await sansViolationAxe(page, 'main');

  // 2. Sans surface, rien ne part : le champ dit ce qui manque.
  await formulaire.getByLabel('Surface, en m²').fill('');
  await formulaire.getByRole('button', { name: 'Estimer ce bien' }).click();
  await expect(formulaire.getByText('Indiquez la surface pour estimer ce bien.', { exact: true })).toBeVisible();
  expect((await fiche()).latest ?? null).toBeNull();
  await formulaire.getByLabel('Surface, en m²').fill('100');

  // 3. Deux comparables dans le quartier : aucun chiffre, ni fiabilité.
  await formulaire.getByRole('button', { name: 'Estimer ce bien' }).click();
  await expect(page.getByRole('status').getByText('Pas assez d’annonces comparables pour donner un chiffre.', { exact: true })).toBeVisible();
  await expect(page.getByText('Deux annonces comparables dans le quartier Centre. Il en faut au moins trois : Atlas ne donne ni fourchette, ni médiane, ni fiabilité.')).toBeVisible();
  const principal = page.getByRole('main');
  await expect(principal).not.toContainText(/Fiabilité (Bonne|Moyenne|Faible)/);
  await expect(principal).not.toContainText('Fourchette de prix');
  const insuffisante = (await fiche()).latest;
  expect([insuffisante.scope, insuffisante.comparablesCount, insuffisante.median ?? null, insuffisante.reliability ?? null])
    .toEqual(['DISTRICT', 2, null, null]);
  await sansViolationAxe(page, 'main');

  // 4. « Élargir à la ville » : cinq comparables, fourchette, médiane, prix au m², fiabilité faible.
  await page.getByRole('button', { name: 'Élargir à la ville' }).click();
  await expect(page.getByText('Estimation calculée. Ses comparables et la version des règles sont gardés.', { exact: true })).toBeVisible();
  const resultat = page.getByRole('region', { name: 'Estimation', exact: true });
  await expect(resultat).toContainText('Fiabilité Faible');
  await expect(resultat).toContainText('5 comparables : calcul à l’échelle de la ville');
  await expect(resultat).toContainText(/1\s300\s000\s*Basse/);
  await expect(resultat).toContainText(/1\s400\s000\s*Médiane/);
  await expect(resultat).toContainText(/1\s500\s000\s*Haute/);
  await expect(resultat).toContainText(/14\s000 MAD par m²/);
  await expect(resultat).toContainText('Calculé sur des prix affichés, pas sur des prix de vente.');
  await expect(resultat).toContainText('Règles version 1 · 5 comparables gardés avec l’estimation');

  // 5. Les comparables : l'annonce de l'agence est nommée et liée ; celles du confrère ne le sont pas.
  const comparables = page.getByRole('table', { name: 'Annonces comparables' });
  await expect(comparables.getByRole('row')).toHaveCount(6);
  await expect(comparables.getByRole('cell', { name: 'Autre annonceur' })).toHaveCount(4);
  await expect(comparables.getByRole('link', { name: `Votre agence : Appartement voisin ${suffixe}` }))
    .toHaveAttribute('href', `/pro/annonces/${voisine.id}`);
  await expect(principal).not.toContainText('Confrère');
  await expect(principal).not.toContainText(autre.orgId);
  await expect(comparables.getByRole('link')).toHaveCount(1);

  // Le serveur a gardé la même chose : rien, dans la réponse, ne désigne une annonce de l'autre agence.
  const estimation = (await fiche()).latest;
  expect([estimation.scope, estimation.comparablesCount, estimation.low, estimation.median, estimation.high, estimation.pricePerM2, estimation.reliability, estimation.rulesVersion])
    .toEqual(['CITY', 5, 1_300_000, 1_400_000, 1_500_000, 14_000, 'LOW', 1]);
  const autres = (estimation.comparables as any[]).filter(c => !c.own);
  expect(autres).toHaveLength(4);
  for (const c of autres) expect(Object.keys(c).sort()).toEqual(['district', 'own', 'pricePerM2', 'surface']);
  expect(JSON.stringify(estimation)).not.toContain('Confrère');
  expect(JSON.stringify(estimation)).not.toContain(autre.orgId);
  expect((estimation.comparables as any[]).filter(c => c.own).map(c => [c.annonceId, c.title]))
    .toEqual([[voisine.id, `Appartement voisin ${suffixe}`]]);
  // L'annonce du confrère n'existe pas pour cette agence, son estimation non plus pour le confrère.
  expect((await api.raw('GET', `/api/v1/annonces/${confrere.id}/valuations`)).status()).toBe(404);
  expect((await apiAutre.raw('GET', `/api/v1/valuations/${estimation.id}`)).status()).toBe(404);

  // 6. À 390 px, le résultat et le tableau tiennent dans l'écran.
  const bureau = page.viewportSize()!;
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(resultat).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(page, 'main');
  await page.setViewportSize(bureau);

  // 7. Le confrère retire une annonce comparable : l'estimation relue est la même, au chiffre près.
  await apiAutre.send('POST', `/api/v1/annonces/${retiree.id}/transitions`, { transitionCode: 'ANN_T_SUSPEND', reasonCode: 'OWNER_PAUSE' });
  expect((await apiAutre.get(`/api/v1/annonces/${retiree.id}`)).status).toBe('SUSPENDED');
  await page.reload();
  await expect(resultat).toContainText(/1\s400\s000\s*Médiane/);
  await expect(resultat).toContainText('5 comparables : calcul à l’échelle de la ville');
  await expect(comparables.getByRole('row')).toHaveCount(6);
  expect(await api.get(`/api/v1/valuations/${estimation.id}`)).toEqual(estimation);

  // 8. L'argumentaire : le texte d'Atlas, fait des chiffres du calcul, sans appel à un modèle.
  const argumentaire = page.getByRole('region', { name: 'Argumentaire', exact: true });
  await expect(argumentaire).toContainText('Texte sans IA');
  await expect(argumentaire).toContainText(/Le bien est estimé entre 1\s300\s000 et 1\s500\s000\sMAD, avec une médiane de 1\s400\s000\sMAD, soit 14\s000\sMAD par m²\./);
  await expect(argumentaire).toContainText(`Le calcul s’appuie sur 5 annonces comparables dans la ville de ${ville}.`);
  await expect(argumentaire).toContainText('Texte construit par Atlas à partir du calcul, sans appel à un modèle.');
  await expect(argumentaire).not.toContainText('Confrère');
  expect([estimation.pitchByAi, estimation.pitchRejection ?? null]).toEqual([false, null]);
  expect(estimation.pitch).toContain('5 annonces comparables');

  // 9. L'aperçu de l'avis de valeur : le bien, la fourchette, le texte, les comparables réduits au
  // quartier, à la surface et au prix au m², la mention. Rien ne désigne l'autre agence.
  const pdfs = async () => ((await api.get('/api/v1/agents')).agents as any[]).find(a => a.key === 'VALUATION').figures.find((f: any) => f.code === 'VALUATION_PDFS').value;
  await page.getByRole('button', { name: 'Aperçu de l’avis de valeur en PDF' }).click();
  const apercu = page.getByRole('dialog', { name: 'Avis de valeur en PDF' });
  await expect(apercu).toContainText(`Appartement à estimer ${suffixe}`);
  await expect(apercu.getByRole('table', { name: 'Fourchette de l’estimation' })).toContainText(/1\s300\s000 MAD.*1\s400\s000 MAD.*1\s500\s000 MAD.*14\s000 MAD/s);
  await expect(apercu).toContainText('5 annonces comparables dans la ville de');
  const lignes = apercu.getByRole('table', { name: 'Annonces comparables (5)' });
  await expect(lignes.getByRole('row')).toHaveCount(6);
  await expect(lignes.getByRole('columnheader')).toHaveText(['Quartier', 'Surface', 'Prix au m²']);
  await expect(apercu).toContainText('Calculé sur des prix affichés, pas sur des prix de vente.');
  await expect(apercu).toContainText('Fiabilité Faible : 5 comparables : calcul à l’échelle de la ville. Règles version 1.');
  await expect(apercu).toContainText('Il ne cite aucun autre annonceur : ni nom, ni référence, ni lien.');
  await expect(apercu).not.toContainText('Confrère');
  await expect(apercu).not.toContainText('Appartement voisin');
  await expect(apercu).not.toContainText('Autre annonceur');
  await expect(apercu).not.toContainText(autre.orgId);
  await expect(apercu.getByRole('link')).toHaveCount(0);
  // L'agence du parcours n'a ni profil ni organisation enregistrés : l'aperçu le dit, et le fichier sort quand même.
  await expect(apercu).toContainText('Votre agence n’a pas de nom enregistré : le PDF sort sans en-tête d’agence.');
  await sansViolationAxe(page, '[role="dialog"]');
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(apercu.getByRole('button', { name: 'Télécharger le PDF' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(page, '[role="dialog"]');
  await page.setViewportSize(bureau);
  // Regarder l'aperçu ne compte pas comme un PDF produit.
  expect(await pdfs()).toBe(0);

  // 10. Le téléchargement : un fichier au nom de l'estimation, qui porte la mention et ne cite pas
  // l'autre agence ; le serveur en garde la trace.
  const [fichier] = await Promise.all([
    page.waitForEvent('download'),
    apercu.getByRole('button', { name: 'Télécharger le PDF' }).click(),
  ]);
  expect(fichier.suggestedFilename()).toBe(`avis-de-valeur-${estimation.id}.pdf`);
  const contenu = readFileSync((await fichier.path())!).toString('latin1');
  expect(contenu.startsWith('%PDF-')).toBe(true);
  expect(contenu).toContain('Calcul\u00e9 sur des prix affich\u00e9s, pas sur des prix de vente.');
  expect(contenu).toContain(`Appartement \u00e0 estimer ${suffixe}`);
  expect(contenu).toContain('1 400 000 MAD');
  expect(contenu).not.toContain('Confr');
  expect(contenu).not.toContain('Appartement voisin');
  expect(contenu).not.toContain(autre.orgId);
  expect(contenu).not.toContain('/URI');
  await expect(page.getByText('Avis de valeur téléchargé.', { exact: true })).toBeVisible();
  await expect(apercu).toHaveCount(0);
  expect(await pdfs()).toBe(1);
  // L'autre agence ne lit ni le contenu de cet avis de valeur, ni ne peut en produire un.
  expect((await apiAutre.raw('GET', `/api/v1/valuations/${estimation.id}/pdf`)).status()).toBe(404);
  expect((await apiAutre.raw('POST', `/api/v1/valuations/${estimation.id}/pdf`, {})).status()).toBe(404);
  // Une estimation sans chiffre ne donne pas d'avis de valeur.
  expect((await api.raw('GET', `/api/v1/valuations/${insuffisante.id}/pdf`)).status()).toBe(409);
  expect(await pdfs()).toBe(1);

  // 11. La carte de l'agent compte les deux estimations de la semaine, dont une sans chiffre, et
  // l'avis de valeur téléchargé.
  await page.goto('/pro/agents-ia');
  const carte = page.getByRole('article', { name: /Estimation du bien/ });
  await expect(carte).toContainText(/2\s*Estimations\s*1\s*Sans chiffre\s*1\s*Avis de valeur en PDF/);
  const agents = (await api.get('/api/v1/agents')).agents as any[];
  expect(agents.find(a => a.key === 'VALUATION').figures.map((f: any) => [f.code, f.value]))
    .toEqual([['VALUATIONS', 2], ['VALUATIONS_WITHOUT_FIGURE', 1], ['VALUATION_PDFS', 1]]);
});
