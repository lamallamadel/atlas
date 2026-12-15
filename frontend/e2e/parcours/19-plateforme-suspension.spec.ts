import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 19 — Console de la plateforme (SF-26) : l'équipe Atlas suspend une agence avec un motif.
 * L'administrateur de l'agence arrive sur une page qui explique, sans le motif ; son annonce quitte
 * le portail ; le journal garde la décision. La réactivation rétablit tout, sans ressaisie.
 */
test('l’équipe Atlas suspend une agence, puis la réactive', async ({ page, browser, apiPour }) => {
  const admin = agenceNeuve('PARC-SUSP');
  const api = apiPour(admin);
  // La fiche de l'agence (Paramètres → Informations) crée son organisation.
  const nom = `Agence ${admin.orgId}`;
  await api.send('PUT', '/api/v1/agency/identity', { name: nom, city: 'Tanger' });
  const annonce = await api.annoncePubliee(`Appartement ${admin.orgId}`);
  const portail = `/api/v1/portal/annonces/${annonce.id}`;
  expect((await page.request.get(portail)).status()).toBe(200);

  // 1. Suspension, depuis l'ancienne adresse d'un écran de la plateforme puis le menu.
  const atlas = await (await browser.newContext()).newPage();
  await connecter(atlas, 'demo-superadmin');
  await atlas.goto('/pro/abonnements');
  await expect(atlas).toHaveURL(/\/plateforme\/abonnements$/);
  await atlas.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'Organisations' }).click();
  await atlas.getByLabel('Nom ou identifiant').fill(admin.orgId);
  await atlas.getByRole('button', { name: 'Rechercher', exact: true }).click();
  const ligne = atlas.getByRole('table', { name: 'Organisations' }).getByRole('row').filter({ hasText: admin.orgId });
  await ligne.getByRole('button', { name: `Suspendre ${nom}` }).click();
  await ligne.getByRole('button', { name: 'Confirmer la suspension' }).click();
  await expect(ligne.getByText('Indiquez un motif de 3 caractères au moins.')).toBeVisible();
  await sansViolationAxe(atlas, 'main');
  await ligne.getByLabel(/^Motif/).fill('Annonces signalées comme fictives');
  await ligne.getByRole('button', { name: 'Confirmer la suspension' }).click();
  await expect(ligne.getByText('Suspendue')).toBeVisible();

  // 2. L'agence : une page qui explique, sans le motif ; le portail ne montre plus l'annonce.
  await connecter(page, admin);
  await page.goto('/pro/dashboard');
  await expect(page.getByRole('heading', { level: 1, name: 'Le compte de votre organisation est suspendu' })).toBeVisible();
  await expect(page.getByText('Vos données sont conservées. Contactez l’équipe Atlas pour en savoir plus.')).toBeVisible();
  // L'espace Pro s'efface d'abord (transition de page).
  await expect(page.getByRole('main')).toHaveCount(1);
  await expect(page.getByRole('main')).not.toContainText('fictives');
  await sansViolationAxe(page, 'main');
  expect((await page.request.get(portail)).status()).toBe(404);
  expect((await api.raw('GET', '/api/v1/dossiers')).status()).toBe(403);

  // 3. Le journal garde qui, quoi et pourquoi.
  await atlas.getByRole('link', { name: 'Journal de la plateforme' }).click();
  await atlas.getByLabel('Identifiant de l’organisation').fill(admin.orgId);
  await atlas.getByRole('button', { name: 'Filtrer', exact: true }).click();
  const journal = atlas.getByRole('table', { name: 'Journal de la plateforme' });
  const decision = journal.getByRole('row').filter({ hasText: admin.orgId }).filter({ hasText: 'Organisation suspendue' });
  await expect(decision).toContainText('Annonces signalées comme fictives');
  await expect(decision).toContainText('Équipe Atlas');
  await sansViolationAxe(atlas, 'main');

  // 4. Réactivation : l'accès et l'annonce reviennent, au statut qu'elle avait.
  await atlas.getByRole('link', { name: 'Organisations' }).click();
  await atlas.getByLabel('Nom ou identifiant').fill(admin.orgId);
  await atlas.getByRole('button', { name: 'Rechercher', exact: true }).click();
  await ligne.getByRole('button', { name: `Réactiver ${nom}` }).click();
  await ligne.getByLabel(/^Motif/).fill('Vérification faite');
  await ligne.getByRole('button', { name: 'Confirmer la réactivation' }).click();
  await expect(ligne.getByText('Active', { exact: true })).toBeVisible();
  expect((await page.request.get(portail)).status()).toBe(200);
  expect((await api.get(`/api/v1/annonces/${annonce.id}`)).status).toBe('PUBLISHED');
  await page.goto('/pro/dashboard');
  await expect(page).toHaveURL(/\/pro\/dashboard$/);
});

test('le modérateur ouvre la modération et les signalements, sans aucun refus, et rien d’autre', async ({ page }) => {
  const refus: string[] = [];
  page.on('response', r => { if (r.status() === 401 || r.status() === 403) refus.push(`${r.status()} ${new URL(r.url()).pathname}`); });
  await connecter(page, 'demo-moderateur');
  await page.goto('/dashboard');
  await expect(page).toHaveURL(/\/plateforme\/moderation$/);
  await expect(page.getByRole('heading', { name: 'Agences à vérifier' }).or(page.getByRole('heading', { level: 1 })).first()).toBeVisible();
  await page.waitForLoadState('networkidle');
  expect(refus).toEqual([]);
  const menu = page.getByRole('navigation', { name: 'Navigation principale', exact: true });
  await expect(menu.getByRole('link')).toHaveText(['Annonces à vérifier', 'Annonces signalées']);
  await sansViolationAxe(page, 'main');

  await page.goto('/plateforme/journal');
  await expect(page.getByRole('heading', { level: 1, name: 'Cette page ne fait pas partie de vos droits' })).toBeVisible();
});
