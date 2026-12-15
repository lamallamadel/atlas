import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 21 — Signalement traité par Atlas (SF-26, lot 3) : un visiteur signale une annonce,
 * l'agence écarte le signalement ; le modérateur la suspend quand même, avec un message. L'agence
 * le lit et ne peut pas republier. Atlas lève la suspension : l'agence remet elle-même en ligne.
 */
test('Atlas suspend une annonce signalée que l’agence avait laissée en ligne', async ({ page, browser, apiPour }) => {
  const admin = agenceNeuve('PARC-SIGN');
  const api = apiPour(admin);
  await api.send('PUT', '/api/v1/agency/identity', { name: `Agence ${admin.orgId}`, city: 'Tanger' });
  const titre = `Studio signalé ${admin.orgId}`;
  const annonce = await api.annoncePubliee(titre);
  const portail = `/api/v1/portal/annonces/${annonce.id}`;

  // 1. Le visiteur signale depuis la fiche du portail.
  const visiteur = await (await browser.newContext()).newPage();
  await visiteur.goto(`/annonces/${annonce.id}`);
  await visiteur.getByRole('button', { name: 'Signaler l\'annonce' }).click();
  const dialogue = visiteur.getByRole('dialog');
  await dialogue.getByRole('combobox').selectOption({ value: 'REPORT_FRAUD' });
  await dialogue.getByRole('button', { name: 'Envoyer le signalement' }).click();
  await expect(visiteur.getByText('Merci pour votre signalement')).toBeVisible();

  // 2. L'agence l'écarte : l'annonce reste en ligne.
  await connecter(page, admin);
  await page.goto(`/pro/annonces/${annonce.id}`);
  await page.getByRole('button', { name: 'Écarter' }).click();
  await expect(page.getByText('Écarté par')).toBeVisible();
  expect((await page.request.get(portail)).status()).toBe(200);

  // 3. Le modérateur la retrouve et la suspend, avec un message.
  const atlas = await (await browser.newContext()).newPage();
  await connecter(atlas, 'demo-moderateur');
  await atlas.goto('/plateforme');
  await atlas.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'Annonces signalées' }).click();
  // L'accueil « À traiter » a aussi une liste « Afficher » : attendre qu'il soit parti.
  await expect(atlas.getByRole('combobox', { name: 'Afficher' })).toHaveCount(1);
  await expect(atlas.getByRole('heading', { level: 1 })).toHaveText(/Annonces\s+signalées/);
  await atlas.getByRole('combobox', { name: 'Afficher' }).selectOption({ label: 'Écartés par l’agence, encore en ligne' });
  const carte = atlas.getByRole('article', { name: titre });
  await expect(carte).toContainText('Écarté par l’agence');
  await carte.getByRole('button', { name: `Suspendre l’annonce ${titre}` }).click();
  await carte.getByRole('button', { name: 'Confirmer la suspension' }).click();
  await expect(carte.getByText('Écrivez 3 caractères au moins.')).toBeVisible();
  await expect(atlas.getByRole('main')).toHaveCount(1);
  await sansViolationAxe(atlas, 'main');
  const message = 'L’adresse ne correspond à aucun bien.';
  await carte.getByLabel(/^Message à l’agence/).fill(message);
  await carte.getByRole('button', { name: 'Confirmer la suspension' }).click();
  await expect(carte).toHaveCount(0);
  expect((await page.request.get(portail)).status()).toBe(404);

  // 4. L'agence lit le message ; republier est impossible, à l'écran comme au serveur.
  await page.reload();
  await expect(page.getByText('Annonce suspendue par l’équipe Atlas.')).toBeVisible();
  await expect(page.getByText(message).first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Republier' })).toBeDisabled();
  await sansViolationAxe(page, 'main');
  const refus = await api.raw('POST', `/api/v1/annonces/${annonce.id}/transitions`, { transitionCode: 'ANN_T_PUBLISH' });
  expect(refus.status()).toBe(400);

  // 5. Atlas lève la suspension ; c'est l'agence qui republie.
  await atlas.getByRole('combobox', { name: 'Afficher' }).selectOption({ label: 'Suspendues par Atlas' });
  await carte.getByRole('button', { name: `Lever la suspension de ${titre}` }).click();
  await carte.getByLabel('Motif (interne)').fill('Adresse corrigée');
  await carte.getByRole('button', { name: 'Lever la suspension' }).click();
  await expect(carte).toHaveCount(0);
  expect((await page.request.get(portail)).status()).toBe(404);
  await page.reload();
  await page.getByRole('button', { name: 'Republier' }).click();
  await expect.poll(async () => (await page.request.get(portail)).status()).toBe(200);
});
