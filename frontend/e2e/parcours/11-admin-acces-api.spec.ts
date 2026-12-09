import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 11 — Accès API (palier Réseau) : l'admin d'une agence neuve crée une clé, la voit une
 * seule fois, l'utilise sur l'API publique, ajoute un webhook (adresse interne refusée), puis
 * révoque la clé : l'API la refuse aussitôt. Un agent ne voit pas la rubrique.
 */
test('admin : clé d’API créée, utilisée puis révoquée ; webhook vers une adresse externe', async ({ page, browser, apiPour }) => {
  const admin = agenceNeuve('PARC-API');
  const api = apiPour(admin);
  await connecter(page, admin);
  await page.goto('/pro/parametres');
  await page.getByRole('link', { name: 'Accès API' }).click();
  await expect(page.getByRole('heading', { name: 'Accès API', level: 2 })).toBeVisible();
  const cles = page.getByRole('region', { name: 'Clés d’API' });

  await cles.getByRole('button', { name: 'Créer une clé' }).click();
  await cles.getByLabel('Nom de la clé').fill('Logiciel comptable');
  await cles.getByRole('button', { name: 'Créer la clé' }).click();
  const affichee = cles.getByRole('status').filter({ hasText: 'elle ne sera plus affichée' });
  await expect(affichee).toBeVisible();
  const cle = (await affichee.locator('code').textContent())!.trim();
  expect(cle.length).toBeGreaterThan(20);
  await sansViolationAxe(page, 'main');
  await affichee.getByRole('button', { name: 'J’ai copié la clé' }).click();
  await expect(page.getByText(cle)).toHaveCount(0);

  // La clé ouvre l'API publique de l'agence.
  const avec = await page.request.get('/api/public/v1/dossiers', { headers: { 'X-API-Key': cle } });
  expect(avec.status()).toBe(200);
  const enregistree = (await api.get('/api/v1/developer/api-keys')).find((k: any) => k.name === 'Logiciel comptable');
  expect(enregistree).toMatchObject({ status: 'ACTIVE', tier: 'FREE' });
  expect(enregistree.plainTextKey ?? null).toBeNull();

  // L'appel est compté : Utilisation de l'API (relue en changeant de période), par route et par clé.
  const usage = page.getByRole('region', { name: 'Utilisation de l’API' });
  await usage.getByLabel('Période', { exact: true }).selectOption({ label: '7 derniers jours' });
  await expect(usage.getByRole('list', { name: 'Totaux de la période' }).getByRole('listitem').first()).toContainText('1');
  await expect(usage.getByRole('img', { name: /Appels par jour sur 7 jours : 1 au total/ })).toBeVisible();
  await expect(usage.getByRole('row').filter({ hasText: 'GET /api/public/v1/dossiers' })).toBeVisible();
  await expect(usage.getByRole('row').filter({ hasText: 'Logiciel comptable' })).toContainText('60 / min');
  const stats = await api.get('/api/v1/developer/usage?days=7');
  expect(stats.totals.requests).toBe(1);
  await sansViolationAxe(page, 'main');

  // Webhook : l'adresse du réseau interne est refusée par le serveur, l'externe enregistrée.
  const hooks = page.getByRole('region', { name: 'Webhooks' });
  await hooks.getByRole('button', { name: 'Ajouter un webhook' }).click();
  await hooks.getByLabel('Nom').fill('ERP');
  await hooks.getByLabel('Adresse (https)').fill('https://127.0.0.1/hooks');
  await hooks.getByRole('button', { name: 'Enregistrer le webhook' }).click();
  await expect(hooks.getByRole('alert')).toBeVisible();
  await hooks.getByLabel('Adresse (https)').fill('https://erp.example.com/atlas');
  await hooks.getByRole('button', { name: 'Enregistrer le webhook' }).click();
  await expect(hooks.getByRole('listitem').filter({ hasText: 'https://erp.example.com/atlas' })).toContainText('Actif');
  const webhooks = await api.get('/api/v1/developer/webhooks');
  expect(webhooks.map((w: any) => w.url)).toEqual(['https://erp.example.com/atlas']);

  // Révocation : demandée puis confirmée ; la clé ne passe plus.
  const ligne = cles.getByRole('listitem').filter({ hasText: 'Logiciel comptable' });
  await ligne.getByRole('button', { name: 'Révoquer' }).click();
  await ligne.getByRole('button', { name: 'Révoquer définitivement' }).click();
  await expect(ligne).toContainText('Révoquée');
  const sans = await page.request.get('/api/public/v1/dossiers', { headers: { 'X-API-Key': cle } });
  expect(sans.status()).toBe(401);
  await sansViolationAxe(page, 'main');

  // Un agent de l'agence ne voit pas la rubrique et n'y entre pas.
  const agent = { ...admin, sub: `${admin.sub}-agent`, roles: ['AGENT'] };
  const agentPage = await (await browser.newContext()).newPage();
  await connecter(agentPage, agent);
  await agentPage.goto('/pro/parametres');
  await expect(agentPage.getByRole('link', { name: 'Profil' })).toBeVisible();
  await expect(agentPage.getByRole('link', { name: 'Accès API' })).toHaveCount(0);
  await agentPage.goto('/pro/parametres/api');
  await expect(agentPage.getByRole('heading', { name: 'Accès API', level: 2 })).toHaveCount(0);
});
