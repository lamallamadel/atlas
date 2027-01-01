import { expect, agenceNeuve, connecter, sansViolationAxe, test } from './support';

/**
 * Parcours 54 — Alertes de diffusion d'une annonce (SF-33, lot 3 ; EX-AGT-100 à 105 ; CA-AGT-048, 050, 051, 065).
 * L'agent de diffusion allumé, l'agence publie deux fois le même bien : le contrôle qui suit la
 * publication relève un doublon sur la seconde annonce. L'administrateur ouvre l'onglet « Alertes »,
 * tente d'ignorer sans motif, puis ignore avec un motif. L'annonce perd ensuite deux photos : une
 * alerte « Photos » arrive, et son bouton mène à l'onglet des photos. Aucune alerte ne touche au
 * statut de l'annonce. Chaque état est relu auprès du serveur.
 */
test('alertes de diffusion : doublon ignoré avec un motif, photos à compléter, annonce jamais modifiée', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-ALERTES');
  const api = apiPour(admin);
  const suffixe = Date.now().toString(36).toUpperCase();
  const alertes = async (id: number, status = 'ALL') =>
    (await api.get(`/api/v1/listing-alerts?annonceId=${id}&status=${status}`)).alerts as any[];
  const statut = async (id: number) => (await api.get(`/api/v1/annonces/${id}`)).status;

  // L'administrateur allume l'agent de diffusion : sans lui, rien n'est contrôlé.
  await api.send('PUT', '/api/v1/agents/syndication', { enabled: true });
  const premiere = await api.annoncePubliee(`Appartement Alerte ${suffixe}`);
  const seconde = await api.annoncePubliee(`Appartement Alerte bis ${suffixe}`);

  // Le contrôle part après l'écriture : on attend son résultat auprès du serveur.
  await expect.poll(async () => (await alertes(seconde.id, 'OPEN')).map(a => a.kind)).toEqual(['DUPLICATE']);
  expect(await alertes(premiere.id)).toEqual([]);

  await connecter(page, admin);
  await page.goto(`/pro/annonces/${seconde.id}`);

  // 1. La fiche s'ouvre sur les acheteurs ; l'onglet « Alertes » porte le nombre d'alertes à traiter.
  const onglet = page.getByRole('tab', { name: /^Alertes/ });
  await expect(onglet).toHaveText(/Alertes\s*1/);
  await onglet.click();
  await expect(page).toHaveURL(/onglet=alertes/);
  await expect(page.getByRole('heading', { name: 'Alertes à traiter' })).toBeVisible();
  await expect(page.getByText(`Doublon probable de l’annonce n° ${premiere.id} de votre agence.`)).toBeVisible();
  await expect(page.getByText('À corriger')).toBeVisible();
  await expect(page.getByText('Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même.')).toBeVisible();
  // Atlas ne sait pas si un portail a repris l'annonce : l'écran ne le dit pas (CA-AGT-065).
  await expect(page.getByRole('main')).not.toContainText(/publiée? sur/i);
  await sansViolationAxe(page, 'main');

  // 2. Ignorer sans motif : la fenêtre reste ouverte et dit quoi faire, rien n'est écrit (CA-AGT-050).
  await page.getByRole('button', { name: /^Ignorer l’alerte : Doublon/ }).click();
  const fenetre = page.getByRole('dialog');
  await expect(fenetre.getByRole('heading', { name: 'Ignorer cette alerte ?' })).toBeVisible();
  await fenetre.getByRole('button', { name: 'Ignorer l’alerte' }).click();
  await expect(fenetre.getByText('Indiquez un motif pour ignorer cette alerte.')).toBeVisible();
  expect((await alertes(seconde.id)).map(a => a.status)).toEqual(['OPEN']);
  await sansViolationAxe(page, '[role="dialog"]');

  // 3. Avec un motif : l'alerte est ignorée, le motif et le nom sont gardés, l'annonce reste en ligne.
  const motif = 'Même bien confié par deux propriétaires indivis, deux mandats.';
  await fenetre.getByLabel('Motif').fill(motif);
  await fenetre.getByRole('button', { name: 'Ignorer l’alerte' }).click();
  await expect(page.getByText('Alerte ignorée. Le motif est gardé.', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Alertes ignorées' })).toBeVisible();
  await expect(page.getByText(`Motif : ${motif}`)).toBeVisible();
  await expect(page.getByText(new RegExp(`Ignorée par ${admin.name}`))).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Alertes à traiter' })).toHaveCount(0);
  await expect(onglet).toHaveText(/^\s*Alertes\s*$/);
  const [ignoree] = await alertes(seconde.id);
  expect([ignoree.status, ignoree.ignoreReason, ignoree.closedByName]).toEqual(['IGNORED', motif, admin.name]);
  expect(await statut(seconde.id)).toBe('PUBLISHED');

  // 4. Un nouveau contrôle ne rouvre pas l'alerte ignorée ; deux photos en moins en ouvrent une autre (CA-AGT-048).
  const photos = await api.get<any[]>(`/api/v1/annonces/${seconde.id}/media`);
  for (const p of photos.slice(0, 2)) await api.send('DELETE', `/api/v1/annonces/${seconde.id}/media/${p.id}`);
  await expect.poll(async () => (await alertes(seconde.id, 'OPEN')).map(a => a.kind)).toEqual(['PHOTOS']);
  expect(await statut(seconde.id)).toBe('PUBLISHED');

  await page.reload();
  await expect(onglet).toHaveText(/Alertes\s*1/);
  await expect(page.getByText('Cette annonce n’a qu’une photo.')).toBeVisible();
  await expect(page.getByText(`Motif : ${motif}`)).toBeVisible();

  // 5. À 390 px : rien ne dépasse, et le bouton de l'alerte mène à l'onglet des photos.
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByRole('button', { name: 'Ajouter des photos' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Ajouter des photos' }).click();
  await expect(page).toHaveURL(/onglet=photos/);
  await expect(page.getByRole('tab', { name: 'Photos et description' })).toHaveAttribute('aria-selected', 'true');
});
