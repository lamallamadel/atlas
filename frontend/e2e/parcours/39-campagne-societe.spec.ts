import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 39 : le manager crée une campagne, un lead y est rattaché depuis son dossier, son contact
 * y est inscrit puis relié à sa société.
 */
test('manager : campagne, origine d’un lead, contact inscrit et société', async ({ page, apiPour }) => {
  const manager = await connecter(page, 'demo-detroit-manager');
  const api = apiPour(manager.sub);
  const cle = Date.now().toString(36).toUpperCase();

  // 1. Nouvelle campagne, en trois étapes : la campagne et son canal, la période, les contacts.
  await page.goto('/pro/campagnes');
  await page.getByRole('button', { name: 'Nouvelle campagne' }).click();
  const creation = page.getByRole('form', { name: 'Nouvelle campagne' });
  await creation.getByRole('textbox', { name: 'Nom' }).fill(`Salon ${cle}`);
  await creation.getByRole('radio', { name: /Salon ou événement/ }).check();
  await sansViolationAxe(page, 'main');
  await creation.getByRole('button', { name: 'Continuer' }).click();
  await expect(creation.getByRole('group', { name: 'Période' })).toBeVisible();
  await creation.getByRole('button', { name: 'Continuer' }).click();
  await expect(creation.getByRole('group', { name: 'Contacts à inscrire (facultatif)' })).toBeVisible();
  await sansViolationAxe(page, 'main');
  await creation.getByRole('button', { name: 'Créer la campagne' }).click();
  await expect(page.getByRole('heading', { level: 1, name: `Campagne Salon ${cle}` })).toBeVisible();
  const campagne = Number(page.url().match(/campagnes\/(\d+)/)?.[1]);
  expect((await api.get(`/api/v1/campaigns/${campagne}`)).channel).toBe('EVENT');

  // 2. Origine du lead, depuis son dossier.
  const lead = await api.nouveauLead('Parcours Campagne');
  await page.goto(`/pro/dossiers/${lead.id}`);
  const carte = page.getByRole('region', { name: /et intervenants/ });
  await carte.getByRole('combobox', { name: 'Campagne d’origine' }).selectOption({ label: `Salon ${cle}` });
  await expect.poll(async () => (await api.get(`/api/v1/campaigns/${campagne}`)).leads).toBe(1);

  // 3. Le contact né de la qualification est inscrit.
  for (const statusCode of ['CRM_QUALIFYING', 'CRM_QUALIFIED']) await api.send('PATCH', `/api/v1/dossiers/${lead.id}/status`, { statusCode });
  await page.goto(`/pro/campagnes/${campagne}`);
  await expect(page.getByRole('main')).toContainText('1 lead · 1 qualifié · 0 gagné');
  await sansViolationAxe(page, 'main');
  await page.getByRole('tab', { name: /Contacts inscrits/ }).click();
  await page.getByRole('searchbox', { name: 'Inscrire un contact' }).fill(lead.leadName);
  await page.getByRole('button', { name: `Inscrire ${lead.leadName}` }).click();
  const inscrits = page.getByRole('list', { name: 'Contacts inscrits' });
  await expect(inscrits.getByRole('listitem')).toHaveCount(1);
  await sansViolationAxe(page, 'main');

  // 4. Sa société, créée depuis sa fiche.
  await inscrits.getByRole('link', { name: lead.leadName }).click();
  await page.getByRole('button', { name: 'Nouvelle société' }).click();
  const societe = page.getByRole('form', { name: 'Nouvelle société' });
  await societe.getByRole('textbox', { name: 'Raison sociale' }).fill(`SCI ${cle}`);
  await societe.getByRole('button', { name: 'Créer et relier' }).click();
  await page.getByRole('link', { name: `SCI ${cle}` }).click();
  await expect(page.getByRole('list', { name: 'Contacts de la société' })).toContainText(lead.leadName);
  await sansViolationAxe(page, 'main');
});
