import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 58 — Console de la plateforme, « Assistant du portail » (SF-33, EX-AGT-110, CA-AGT-053).
 * L'équipe Atlas règle le plafond de conversations par jour du portail commun : le serveur le
 * garde et le journal de la plateforme en porte la ligne. Éteindre se confirme ; y renoncer ne
 * change rien. Un administrateur d'agence n'ouvre pas la page, et le serveur lui refuse le réglage.
 *
 * Le parcours n'éteint pas l'assistant pour de bon : le réglage vaut pour tout le portail commun,
 * dont dépendent les parcours 51 et 52. L'extinction elle-même est tenue par
 * `PlatformPortalAssistantBackendE2ETest`.
 */
test('l’équipe Atlas règle l’assistant du portail commun, et le journal le garde', async ({ page, browser, apiPour }) => {
  const atlas = apiPour('demo-superadmin');
  const avant = await atlas.get('/api/v1/admin/portal-assistant');
  // Rejouable : un plafond différent de celui en place, dans les bornes.
  const plafond = avant.dailyCap >= 100 && avant.dailyCap < 20000 ? avant.dailyCap + 1 : 1500;

  // 1. La page s'ouvre depuis le menu de la plateforme.
  await connecter(page, 'demo-superadmin');
  await page.goto('/plateforme/a-traiter');
  await page.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'Assistant du portail' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Assistant du portail' })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: 'Réglages du portail commun' })).toBeVisible();
  const interrupteur = page.getByLabel('Allumer l’assistant du portail commun');
  await expect(interrupteur).toBeChecked();

  // 2. Un plafond sous le minimum est refusé à l'écran ; un plafond valable est enregistré.
  const champ = page.getByLabel('Conversations par jour, au plus');
  await champ.fill('50');
  await expect(page.getByText('Indiquez un plafond d’au moins 100 conversations par jour.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Enregistrer', exact: true })).toBeDisabled();
  await champ.fill(String(plafond));
  await page.getByRole('button', { name: 'Enregistrer', exact: true }).click();
  await expect(page.getByText('Réglages enregistrés. Le changement est au journal de la plateforme.')).toBeVisible();

  const apres = await atlas.get('/api/v1/admin/portal-assistant');
  expect(apres.dailyCap).toBe(plafond);
  expect(apres.enabled).toBe(true);
  expect(apres.saved).toBe(true);

  // 3. La ligne est au journal de la plateforme, lue sur la page.
  const journal = page.getByRole('table', { name: 'Derniers changements de l’assistant du portail commun' });
  await expect(journal.getByRole('row').filter({ hasText: `Plafond : ${plafond} conversations par jour` }).first()).toBeVisible();
  await expect(page.getByText(/^\s*Dernier changement : /)).toBeVisible();

  // 4. Éteindre se confirme ; « Laisser allumé » ne change rien.
  await interrupteur.press('Space');
  const dialogue = page.getByRole('dialog');
  await expect(dialogue.getByText('Éteindre l’assistant du portail commun ?')).toBeVisible();
  await expect(dialogue.getByText(/Les agences gardent leur assistant sur leur domaine/)).toBeVisible();
  await dialogue.getByRole('button', { name: 'Laisser allumé' }).click();
  await expect(dialogue).toHaveCount(0);
  await expect(interrupteur).toBeChecked();
  expect((await atlas.get('/api/v1/admin/portal-assistant')).enabled).toBe(true);
  expect((await (await page.request.get('/api/v1/portal/assistant/config')).json()).enabled).toBe(true);
  await sansViolationAxe(page, 'main');

  // 5. Un administrateur d'agence n'a ni l'entrée de menu, ni la page, ni la route.
  const agence = await (await browser.newContext()).newPage();
  await connecter(agence, 'demo-detroit-directeur');
  await agence.goto('/pro/dashboard');
  await expect(agence.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'Assistant du portail' })).toHaveCount(0);
  await agence.goto('/plateforme/assistant-portail');
  await expect(agence.getByRole('heading', { level: 1, name: 'Cette page ne fait pas partie de vos droits' })).toBeVisible();
  expect((await apiPour('demo-detroit-directeur').raw('PUT', '/api/v1/admin/portal-assistant', { enabled: false })).status()).toBe(403);
  expect((await atlas.get('/api/v1/admin/portal-assistant')).enabled).toBe(true);
});
