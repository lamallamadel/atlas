import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 58 — Console de la plateforme, « Assistant du portail » (SF-33, EX-AGT-110 à 112,
 * CA-AGT-053 à 055). L'équipe Atlas règle le plafond de conversations par jour du portail commun :
 * le serveur le garde et le journal de la plateforme en porte la ligne. Éteindre se confirme ; y
 * renoncer ne change rien. Elle y lit la neutralité entre annonceurs (seuil de 20 points sur 30
 * jours) et, par agence, des volumes et des requêtes d'IA, sans interrupteur ni contenu. Un
 * administrateur d'agence n'ouvre pas la page, et le serveur lui refuse le réglage comme les mesures.
 *
 * L'écart au-delà du seuil et sa ligne « À traiter » sont tenus par
 * `PlatformPortalAssistantNeutralityBackendE2ETest` : le parcours ne fabrique pas de visiteurs.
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
  // Le message est aussi annoncé aux lecteurs d'écran : on lit celui qui s'affiche.
  await expect(page.getByRole('alert').filter({ hasText: 'Réglages enregistrés. Le changement est au journal de la plateforme.' })).toBeVisible();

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

  // 5. Neutralité entre annonceurs : le seuil arrêté, et le verdict que le serveur rend.
  const neutralite = await atlas.get('/api/v1/admin/portal-assistant/neutrality');
  expect(neutralite.threshold).toBe(20);
  expect(neutralite.days).toBe(30);
  await expect(page.getByRole('heading', { level: 2, name: 'Neutralité entre annonceurs' })).toBeVisible();
  await expect(page.getByText(/Seuil : 20 points d’écart, sur 30 jours\. Cette mesure n’est lue que par l’équipe Atlas\./)).toBeVisible();
  const verdict = !neutralite.measured ? 'Pas assez de visiteurs transmis pour mesurer' : neutralite.beyond ? 'Écart au-delà du seuil' : 'Dans le seuil';
  await expect(page.getByTestId('portal-assistant-neutrality-state')).toHaveText(verdict);

  // 6. Volumes : les trois nombres du portail commun, puis les agences, sans interrupteur ni contenu.
  const volumes = await atlas.get('/api/v1/admin/portal-assistant/volumes');
  expect(volumes.days).toBe(30);
  await expect(page.getByRole('heading', { level: 2, name: '30 derniers jours' })).toBeVisible();
  const periode = page.getByTestId('portal-assistant-period');
  await expect(periode.getByText('Conversations ouvertes', { exact: true })).toBeVisible();
  await expect(periode.getByText('Visiteurs transmis', { exact: true })).toBeVisible();
  await expect(periode.getByText('Échecs', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: 'Agences : volumes et coûts' })).toBeVisible();
  await expect(page.getByText(/jamais le contenu d’une conversation, d’un dossier ou d’un plan/)).toBeVisible();
  const agences = page.getByRole('table', { name: 'Volumes et coûts de l’assistant du portail par agence, sur 30 jours' });
  await expect(agences.getByRole('row')).toHaveCount(volumes.agencies.length ? volumes.agencies.length + 1 : 0);
  await expect(agences.getByRole('switch')).toHaveCount(0);
  await expect(agences.getByRole('button')).toHaveCount(0);
  for (const a of volumes.agencies) expect(Object.keys(a).sort()).toEqual(['aiFailures', 'aiRequests', 'assistant', 'conversations', 'handoffs', 'name', 'orgId', 'refused']);
  await sansViolationAxe(page, 'main');

  // 7. Un administrateur d'agence n'a ni l'entrée de menu, ni la page, ni les routes.
  const agence = await (await browser.newContext()).newPage();
  await connecter(agence, 'demo-detroit-directeur');
  await agence.goto('/pro/dashboard');
  await expect(agence.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'Assistant du portail' })).toHaveCount(0);
  await agence.goto('/plateforme/assistant-portail');
  await expect(agence.getByRole('heading', { level: 1, name: 'Cette page ne fait pas partie de vos droits' })).toBeVisible();
  const directeur = apiPour('demo-detroit-directeur');
  expect((await directeur.raw('PUT', '/api/v1/admin/portal-assistant', { enabled: false })).status()).toBe(403);
  expect((await directeur.raw('GET', '/api/v1/admin/portal-assistant/neutrality')).status()).toBe(403);
  expect((await directeur.raw('GET', '/api/v1/admin/portal-assistant/volumes')).status()).toBe(403);
  expect((await atlas.get('/api/v1/admin/portal-assistant')).enabled).toBe(true);
});
