import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 2 — Agent : dossier perdu avec sa raison ; le manager le retrouve dans
 * « Dossiers gagnés et perdus » (compte des dossiers clos et raisons de perte).
 */
test('agent : dossier perdu avec raison, visible dans les gagnés et perdus', async ({ browser, apiPour }) => {
  const agentApi = apiPour('demo-detroit-agent1');
  const managerApi = apiPour('demo-detroit-manager');
  const avant = await managerApi.get('/api/v1/learning/win-loss?months=12');
  const lead = await agentApi.nouveauLead('Parcours Perdu');
  await agentApi.send('PATCH', `/api/v1/dossiers/${lead.id}/status`, { statusCode: 'CRM_QUALIFYING' });

  // L'agent clôt le dossier : « Perdu » demande une raison avant de confirmer.
  const agentPage = await (await browser.newContext()).newPage();
  await connecter(agentPage, 'demo-detroit-agent1');
  await agentPage.goto(`/pro/dossiers/${lead.id}`);
  const statut = agentPage.getByRole('region', { name: 'Statut' });
  await statut.getByRole('button', { name: 'Perdu' }).click();
  const confirmer = statut.getByRole('button', { name: 'Confirmer' });
  await expect(confirmer).toBeDisabled();
  await statut.getByRole('combobox', { name: 'Raison — Perdu' }).selectOption({ label: 'Prix trop élevé' });
  await confirmer.click();
  await expect(statut).toContainText('Perdu');
  await expect(statut).toContainText('Dossier clôturé.');

  const dossier = await agentApi.get(`/api/v1/dossiers/${lead.id}`);
  expect(dossier.statusCode).toBe('CRM_CLOSED_LOST');
  expect(dossier.lossReason).toBe('PRICE_TOO_HIGH');

  // Le manager voit un dossier clos de plus, et la raison comptée.
  const apres = await managerApi.get('/api/v1/learning/win-loss?months=12');
  expect(apres.closed).toBe(avant.closed + 1);
  expect(apres.lost).toBe(avant.lost + 1);

  const managerPage = await (await browser.newContext()).newPage();
  await connecter(managerPage, 'demo-detroit-manager');
  await managerPage.goto('/pro/gagnes-perdus');
  await expect(managerPage.getByRole('heading', { level: 1, name: 'Dossiers gagnés et perdus' })).toBeVisible();
  await expect(managerPage.getByRole('main')).toContainText(new RegExp(`${apres.closed}\\s*Dossiers clos`));
  await expect(managerPage.getByRole('list', { name: 'Raisons de perte' })).toContainText('Prix trop élevé');
  await sansViolationAxe(managerPage, 'main');

  // Un agent n'a pas accès à cette page de pilotage.
  const refus = await agentApi.raw('GET', '/api/v1/learning/win-loss?months=12');
  expect(refus.status()).toBe(403);
});
