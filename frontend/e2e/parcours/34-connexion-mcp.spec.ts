import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 34 — L'administrateur connecte Claude à l'agence après avoir accepté la sortie des
 * données ; un agent trouve l'adresse et l'identifiant à coller, sans pouvoir rien couper ;
 * l'administrateur coupe la connexion (SF-29, EX-MCP-002, 003, 005).
 */
test('assistant connecté par l’administrateur, branché par un agent, puis coupé', async ({ page, apiPour }) => {
  const chef = await connecter(page, agenceNeuve('mcp'));
  const api = apiPour(chef);

  await page.goto('/pro/parametres/mcp');
  await expect(page.getByRole('heading', { name: 'Connecter un assistant' })).toBeVisible();
  await page.getByRole('button', { name: 'Connecter à l’agence' }).click();
  await expect(page.getByRole('alert')).toContainText('Acceptez l’envoi des données');
  expect((await api.get('/api/v1/integrations/mcp')).connections).toHaveLength(0);

  await page.getByRole('checkbox', { name: /J’accepte que des données de l’agence partent/ }).check({ force: true });
  await page.getByRole('button', { name: 'Connecter à l’agence' }).click();
  const carte = page.getByRole('region', { name: 'Claude', exact: true });
  await expect(carte).toContainText('Connecteurs');
  const lu = await api.get('/api/v1/integrations/mcp');
  expect(lu.connections).toHaveLength(1);
  await expect(carte).toContainText(lu.serverUrl);
  await expect(carte).toContainText(lu.connections[0].clientId);
  await sansViolationAxe(page, 'main');

  // Un agent de la même agence.
  await connecter(page, { ...chef, sub: `${chef.sub}-agent`, roles: ['AGENT'] });
  await page.goto('/pro/parametres/mcp');
  await expect(page.getByRole('region', { name: 'Claude', exact: true })).toContainText(lu.connections[0].clientId);
  await expect(page.getByRole('button', { name: /Couper/ })).toHaveCount(0);
  await expect(page.getByRole('tab', { name: 'Fournisseur d’IA' })).toHaveCount(0);
  await page.getByRole('tab', { name: 'Mes accès' }).click();
  await expect(page).toHaveURL(/onglet=acces/);
  await expect(page.getByText('Vous n’avez branché aucun assistant.')).toBeVisible();

  await connecter(page, chef);
  await page.goto('/pro/parametres/mcp');
  await page.getByRole('button', { name: 'Couper Claude pour l’agence' }).click();
  await expect(page.getByText(/Tous les membres perdent aussitôt l’accès/)).toBeVisible();
  await page.getByRole('button', { name: 'Couper Claude', exact: true }).click();
  await expect(page.getByRole('region', { name: 'Claude', exact: true })).toHaveCount(0);
  await expect.poll(async () => (await api.get('/api/v1/integrations/mcp')).connections.length).toBe(0);
});

test('équipe Atlas : la console se branche sur un assistant', async ({ page }) => {
  await connecter(page, 'demo-superadmin');
  await page.goto('/plateforme/mcp');
  await expect(page.getByRole('heading', { name: 'La console dans votre assistant' })).toBeVisible();
  await expect(page.getByText('atlas-mcp-platform')).toBeVisible();
  await sansViolationAxe(page, 'main');
});
