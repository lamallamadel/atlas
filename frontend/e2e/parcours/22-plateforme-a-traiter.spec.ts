import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 22 — « À traiter » (SF-26, lot 4) : une agence demande à payer par virement ; la ligne
 * apparaît à l'accueil de la plateforme et disparaît quand le virement est validé. Puis les réglages
 * d'une agence sur sa fiche, et ceux du serveur, sans leur valeur.
 */
test('l’accueil de la plateforme montre un virement, puis l’oublie une fois validé', async ({ page, browser, apiPour }) => {
  const admin = agenceNeuve('PARC-TODO');
  const api = apiPour(admin);
  const nom = `Agence ${admin.orgId}`;
  await api.send('PUT', '/api/v1/agency/identity', { name: nom, city: 'Tanger' });
  await api.send('POST', '/api/v1/billing/subscription', { plan: 'ESSENTIEL', period: 'MONTHLY', extraUsers: 0, method: 'TRANSFER' });

  const atlas = await (await browser.newContext()).newPage();
  await connecter(atlas, 'demo-superadmin');
  await atlas.goto('/plateforme');
  await expect(atlas).toHaveURL(/\/plateforme\/a-traiter$/);
  const liste = atlas.getByRole('list', { name: 'À traiter' });
  const ligne = liste.getByRole('listitem').filter({ hasText: nom });
  await atlas.getByRole('combobox', { name: 'Afficher' }).selectOption({ value: 'TRANSFER' });
  await expect(ligne).toContainText('Virement à valider');
  await expect(atlas.getByRole('main')).toHaveCount(1);
  await sansViolationAxe(atlas, 'main');

  // La ligne mène à l'écran où le virement se valide.
  await ligne.getByRole('link', { name: nom }).click();
  await expect(atlas).toHaveURL(/\/plateforme\/abonnements$/);
  const abonnement = atlas.getByRole('table', { name: 'Abonnements des agences' }).getByRole('row').filter({ hasText: nom });
  await abonnement.getByRole('button', { name: /^Virement reçu/ }).click();
  await abonnement.getByLabel('Référence du virement').fill('VIR-22');
  await abonnement.getByRole('button', { name: 'Confirmer' }).click();
  await expect(abonnement.getByRole('button', { name: /^Virement reçu/ })).toHaveCount(0);
  await atlas.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'À traiter' }).click();
  await expect(atlas.getByRole('heading', { level: 1, name: 'À traiter' })).toBeVisible();
  await expect(ligne).toHaveCount(0);

  // Réglages de l'agence : une limite propre, puis la limite standard.
  await atlas.goto(`/plateforme/organisations/${admin.orgId}`);
  const limite = atlas.getByRole('region', { name: 'Limite de requêtes' });
  await limite.getByLabel('Requêtes par minute').fill('5');
  await limite.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(limite.getByText('Indiquez un nombre entre 30 et 5000.')).toBeVisible();
  await limite.getByLabel('Requêtes par minute').fill('240');
  await limite.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(limite).toContainText('Limite propre à cette agence : 240');
  await sansViolationAxe(atlas, 'main');
  await limite.getByRole('button', { name: 'Revenir à la limite standard' }).click();
  await expect(limite).toContainText('Limite standard');

  // Réglages du serveur : noms seulement.
  await atlas.goto('/plateforme/reglages');
  const manquants = atlas.getByRole('region', { name: 'À remplir' });
  await expect(manquants).toContainText('Paiement par carte');
  await expect(atlas.getByRole('region', { name: 'Remplis' })).toContainText('Paiement par virement');
  await expect(atlas.getByRole('main')).toHaveCount(1);
  await sansViolationAxe(atlas, 'main');
});
