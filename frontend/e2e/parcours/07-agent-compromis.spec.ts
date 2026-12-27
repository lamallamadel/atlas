import { connecter, expect, sansViolationAxe, test, etapeEnCours } from './support';

/**
 * Parcours 7 — Agent : compromis signé → conditions suspensives créées → une condition levée →
 * brouillon de compromis enregistré dans les documents du dossier.
 */
test('agent : compromis signé, conditions suspensives, brouillon de compromis', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const lead = await api.nouveauLead('Parcours Compromis', { caseType: 'CRM_MANDATE_SALE' });
  for (const code of ['CRM_MANDATE_SIGNED', 'CRM_LISTED', 'CRM_OFFER_RECEIVED']) {
    await api.send('PATCH', `/api/v1/dossiers/${lead.id}/status`, { statusCode: code });
  }

  await page.goto(`/pro/dossiers/${lead.id}`);
  const statut = page.getByRole('region', { name: 'Statut' });
  await statut.getByRole('button', { name: 'Compromis signé', exact: true }).click();
  await expect(etapeEnCours(page)).toContainText('Compromis signé');

  // Les conditions suspensives sont posées à la signature (après validation de la transaction).
  await page.getByRole('tab', { name: 'Compromis et documents' }).click();
  const conditions = page.getByRole('list', { name: 'Conditions suspensives et étapes jusqu’à l’acte' });
  await expect(conditions.getByRole('listitem')).toHaveCount(7);
  const certificat = 'Certificat de propriété récent (conservation foncière)';
  await conditions.getByRole('button', { name: `Marquer levée : ${certificat}` }).click();
  await expect(conditions.getByRole('listitem').filter({ hasText: certificat })).toContainText('Levée');
  await expect(page.getByRole('main')).toContainText('6 en attente');

  const enBase = await api.get(`/api/v1/dossiers/${lead.id}/closing`);
  const levee = (enBase.conditions ?? enBase).find((c: any) => c.label === certificat);
  expect(levee.status).toBe('MET');

  // Brouillon : prix en lettres, rien d'inventé, puis rangé dans les documents.
  await page.getByRole('button', { name: 'Enregistrer dans les documents' }).click();
  await expect(page.getByText(/enregistré dans les documents/).first()).toBeVisible();
  const documents = await api.get(`/api/v1/documents/dossier/${lead.id}`);
  expect(JSON.stringify(documents)).toMatch(/[Cc]ompromis/);
  // La liste des documents, à côté, se met à jour.
  await expect(page.locator('app-document-list')).toContainText(/[Cc]ompromis/);
  await sansViolationAxe(page, 'main');
});
