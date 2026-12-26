import { expect, sansViolationAxe, connecter, test } from './support';

/**
 * Parcours 20 — Agences de la plateforme (SF-26, lot 2) : une personne demande l'ouverture de son
 * agence sans mot de passe ; l'équipe Atlas la crée depuis la demande, puis y entre par un accès
 * support motivé, en lecture seule, et en sort. Le journal garde chaque étape.
 */
test('une demande devient une agence, que l’équipe Atlas consulte sans la modifier', async ({ page, browser }) => {
  const suffixe = Date.now().toString(36).toUpperCase();
  const nom = `Agence Parcours ${suffixe}`;
  const email = `parcours-${suffixe.toLowerCase()}@exemple.ma`;

  // 1. Le visiteur : ce qui manque est signalé, puis la demande part.
  await page.goto('/signup');
  await page.getByRole('button', { name: 'Envoyer ma demande' }).click();
  await expect(page.getByText('Indiquez le nom de l’agence.')).toBeVisible();
  await expect(page.getByLabel(/mot de passe/i)).toHaveCount(0);
  await sansViolationAxe(page, 'form');
  await page.getByLabel('Nom de l’agence').fill(nom);
  await page.getByLabel('Ville').fill('Tanger');
  await page.getByLabel('Prénom').fill('Imane');
  await page.getByLabel('Nom', { exact: true }).fill('Zerouali');
  await page.getByLabel('E-mail professionnel').fill(email);
  await page.getByLabel('Téléphone').fill('0662000222');
  await page.getByText('J’accepte que l’équipe Atlas Immobilier').click();
  await page.getByRole('button', { name: 'Envoyer ma demande' }).click();
  await expect(page.getByRole('heading', { name: 'Votre demande est envoyée' })).toBeVisible();

  // 2. L'équipe Atlas reprend la demande.
  const atlas = await (await browser.newContext()).newPage();
  await connecter(atlas, 'demo-superadmin');
  await atlas.goto('/plateforme/demandes');
  const demande = atlas.getByRole('table', { name: 'Demandes d’agences' }).getByRole('row').filter({ hasText: nom });
  await expect(demande).toContainText(email);
  await sansViolationAxe(atlas, 'main');
  await demande.getByRole('link', { name: `Créer l’agence ${nom}` }).click();
  await expect(atlas.getByLabel('E-mail de connexion')).toHaveValue(email);
  await expect(atlas.getByRole('main')).toHaveCount(1);
  await sansViolationAxe(atlas, 'main');
  await atlas.getByRole('button', { name: 'Créer l’agence' }).click();
  await expect(atlas.getByRole('heading', { name: `${nom} est créée` })).toBeVisible();
  // Sans annuaire ni envoi d'e-mails ici : l'écran le dit au lieu d'annoncer un envoi.
  await expect(atlas.getByText('n’est pas parti')).toBeVisible();

  // 3. La fiche : essai ouvert, puis accès support avec un motif.
  await atlas.getByRole('link', { name: 'Ouvrir la fiche' }).click();
  await expect(atlas.getByRole('heading', { level: 1, name: nom })).toBeVisible();
  const orgId = new URL(atlas.url()).pathname.split('/').pop()!;
  await expect(atlas.getByText('Essai gratuit', { exact: true })).toBeVisible();
  await expect(atlas.getByRole('main')).toHaveCount(1);
  await sansViolationAxe(atlas, 'main');
  await atlas.getByRole('button', { name: 'Entrer dans l’agence' }).click();
  await expect(atlas.getByText('Indiquez un motif de 3 caractères au moins.')).toBeVisible();
  await atlas.getByLabel('Motif de l’accès').fill('Aide à la prise en main');
  await atlas.getByRole('button', { name: 'Entrer dans l’agence' }).click();

  // 4. Dans l'agence : le bandeau la nomme, le serveur lit et refuse d'écrire.
  const bandeau = atlas.getByRole('region', { name: 'Accès support en cours' });
  await expect(bandeau).toContainText(nom);
  await expect(atlas).toHaveURL(/\/pro\/dashboard$/);
  await sansViolationAxe(atlas, 'main');
  const jeton = await atlas.evaluate(() => localStorage.getItem('auth_token') ?? '');
  const headers = { Authorization: `Bearer ${jeton}`, 'X-Org-Id': orgId };
  const dossiers = 'http://localhost:8080/api/v1/dossiers';
  expect((await atlas.request.get(dossiers, { headers })).status()).toBe(200);
  const ecriture = await atlas.request.post(dossiers, { headers, data: { leadName: 'Refusé' } });
  expect((await ecriture.json()).code).toBe('SUPPORT_READ_ONLY');
  await atlas.goto('/pro/dossiers');
  await expect(bandeau).toContainText(nom);

  // 5. Sortie : retour à la fiche, l'agence n'est plus lisible, le journal a tout gardé.
  await bandeau.getByRole('button', { name: 'Quitter l’agence' }).click();
  await expect(atlas).toHaveURL(new RegExp(`/plateforme/organisations/${orgId}$`));
  await expect(bandeau).toHaveCount(0);
  for (const action of ['Agence créée', 'Accès support ouvert', 'Accès support fermé']) {
    await expect(atlas.getByRole('listitem').filter({ hasText: action })).toBeVisible();
  }
  const refus = await atlas.request.get(dossiers, { headers });
  expect((await refus.json()).code).toBe('SUPPORT_ACCESS_REQUIRED');
});
