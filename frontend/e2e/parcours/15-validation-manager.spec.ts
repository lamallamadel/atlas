import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 15 — Validation d'un passage par un manager : l'admin règle « Nouveau → Qualifié » pour
 * qu'un manager le valide ; l'agent le demande depuis le dossier (le dossier ne bouge pas) ; le
 * manager valide depuis « Passages à valider » ; le dossier passe « Qualifié ».
 */
test('agent demande, manager valide : le passage s’applique après validation', async ({ browser, page, apiPour }) => {
  const admin = agenceNeuve('PARC-VALID');
  const membre = (role: 'AGENT' | 'MANAGER'): DemoAccount =>
    ({ ...admin, sub: `${admin.orgId.toLowerCase()}-${role.toLowerCase()}`, name: `${role === 'AGENT' ? 'Agent' : 'Manager'} ${admin.orgId}`, roles: [role] }) as DemoAccount;
  const api = apiPour(admin);
  const lead = await api.nouveauLead('Acheteur à valider');

  // Admin : la règle, à l'écran.
  await connecter(page, admin);
  await page.goto('/pro/workflow-admin');
  await page.getByRole('button', { name: 'Personnaliser les règles' }).click();
  await page.getByRole('button', { name: /^Nouveau Départ/ }).click();
  const reglages = page.getByRole('complementary', { name: 'Réglages' });
  await reglages.getByRole('button', { name: /^→ Qualifié$/ }).click();
  await reglages.getByRole('checkbox', { name: /Validation d’un manager avant le passage/ }).check();
  await page.getByRole('button', { name: 'Enregistrer le brouillon' }).click();
  await page.getByRole('button', { name: 'Publier' }).click();
  await page.getByRole('button', { name: 'Activer pour l’agence' }).click();
  await expect(page.getByText(/Les règles de l’agence s’appliquent \(version \d+\)/)).toBeVisible();

  // Agent : demande depuis le dossier.
  const agentCtx = await browser.newContext();
  const agentPage = await agentCtx.newPage();
  await connecter(agentPage, membre('AGENT'));
  await agentPage.goto(`/pro/dossiers/${lead.id}`);
  const statut = agentPage.getByRole('region', { name: 'Statut' });
  await expect(statut.getByText('Validé par un manager avant de s’appliquer')).toBeVisible();
  await statut.getByRole('button', { name: 'Qualifié', exact: true }).click();
  await expect(statut.getByRole('status')).toContainText('Passage vers « Qualifié » en attente de la validation d’un manager.');
  await sansViolationAxe(agentPage, 'main');
  expect((await api.get(`/api/v1/dossiers/${lead.id}`)).statusCode).toBe('CRM_NEW');
  await agentCtx.close();

  // Manager : valide depuis « Passages à valider ».
  const managerCtx = await browser.newContext();
  const managerPage = await managerCtx.newPage();
  await connecter(managerPage, membre('MANAGER'));
  await managerPage.goto('/pro/dashboard');
  await managerPage.getByRole('navigation').getByRole('link', { name: 'Passages à valider' }).click();
  const demande = managerPage.getByRole('list', { name: 'Demandes de passage' }).getByRole('listitem').filter({ hasText: lead.leadName });
  await expect(demande).toContainText('Nouveau → Qualifié');
  await demande.getByLabel('Note pour l’agent').fill('Budget vérifié');
  await sansViolationAxe(managerPage, 'main');
  await demande.getByRole('button', { name: 'Valider' }).click();
  await expect(managerPage.getByText('Aucun passage n’attend de validation.')).toBeVisible();
  await sansViolationAxe(managerPage, 'main');
  await managerCtx.close();

  expect((await api.get(`/api/v1/dossiers/${lead.id}`)).statusCode).toBe('CRM_QUALIFIED');
  const [req] = await api.get(`/api/v1/status-change-requests?dossierId=${lead.id}`);
  expect(req).toMatchObject({ status: 'APPROVED', decisionNote: 'Budget vérifié', toCode: 'CRM_QUALIFIED' });
});
