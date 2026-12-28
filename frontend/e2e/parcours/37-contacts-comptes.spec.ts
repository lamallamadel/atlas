import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 37 : un lead dont le téléphone est déjà connu. L'agent reconnaît la personne avant de
 * qualifier ; l'affaire gagnée ouvre un deuxième compte au même client.
 */
test('agent : un lead reconnu devient le même client, avec un compte de plus', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const statut = (id: number, statusCode: string) => api.send('PATCH', `/api/v1/dossiers/${id}/status`, { statusCode });
  const conclure = async (id: number) => {
    for (const s of ['CRM_QUALIFYING', 'CRM_QUALIFIED', 'CRM_VISIT_PLANNED']) await statut(id, s);
    await api.send('POST', `/api/v1/dossiers/${id}/sale`, { finalPrice: 900000, closedOn: new Date().toISOString().slice(0, 10) });
  };
  const telephone = '+2126' + String(Date.now()).slice(-8);
  const premier = await api.nouveauLead('Parcours Client', { leadPhone: telephone });
  await conclure(premier.id);
  const connu = (await api.get(`/api/v1/dossiers/${premier.id}/deal`)).contact;
  // Dossier gagné : le même téléphone peut revenir dans un nouveau dossier.
  const second = await api.nouveauLead('Parcours Retour', { leadPhone: telephone });

  // 1. Le lead attend dans son onglet.
  await page.goto('/pro/contacts?onglet=leads');
  await page.getByRole('searchbox').first().fill(second.leadName);
  const leads = page.getByRole('table', { name: 'Leads' });
  await expect(leads.locator('tbody tr')).toHaveCount(1);
  await sansViolationAxe(page, 'main');
  await leads.getByRole('link', { name: second.leadName }).click();

  // 2. Atlas propose la personne connue, l'agent confirme.
  const carte = page.getByRole('region', { name: /et intervenants/ });
  await carte.getByRole('button', { name: `Utiliser le contact ${premier.leadName}` }).click();
  await expect(carte.getByRole('button', { name: premier.leadName, exact: true })).toBeVisible();
  await conclure(second.id);

  // L'affaire conclue se retrouve parmi les opportunités gagnées.
  await page.goto('/pro/contacts?onglet=opportunites&etat=gagnees&type=achat');
  await page.getByRole('searchbox').first().fill(second.leadName);
  const affaires = page.getByRole('table', { name: 'Opportunités' });
  await expect(affaires.locator('tbody tr')).toHaveCount(1);
  await expect(affaires.getByRole('link', { name: second.leadName })).toBeVisible();
  await sansViolationAxe(page, 'main');

  // 3. Une seule fiche, deux dossiers, deux comptes.
  await page.goto(`/pro/contacts/${connu.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Parcours Client');
  await sansViolationAxe(page, 'main');
  const fiche = await api.get(`/api/v1/contacts/${connu.id}`);
  expect(fiche.dossiers).toHaveLength(2);
  expect(fiche.customers).toHaveLength(1);
  expect(fiche.customers[0].accounts).toHaveLength(2);
});
