import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 38 : bien confié de vive voix par un propriétaire qui veut rester anonyme. L'agent garde
 * son nom pour lui ; un collègue ne voit qu'un propriétaire confidentiel et le dossier ne le nomme pas.
 */
test('agent : bien confié sans mandat Atlas, propriétaire confidentiel', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const nom = `Discret ${Date.now().toString(36).toUpperCase()}`;
  const annonce = await api.send('POST', '/api/v1/annonces', {
    title: `Villa ${nom}`, category: 'VILLA', type: 'SALE', city: 'Tanger', address: 'Marshan, Tanger', price: 4_200_000, currency: 'MAD',
  });
  await page.goto(`/pro/annonces/${annonce.id}`);
  await page.getByRole('tab', { name: 'Le bien' }).click();
  const carte = page.getByRole('region', { name: 'Propriétaire', exact: true });
  await carte.getByRole('button', { name: 'Accord verbal' }).click();
  await expect(carte.getByText(/Confié à l’agence/)).toBeVisible();
  await expect(carte.getByText(/Accord verbal/)).toBeVisible();

  await carte.getByRole('button', { name: 'Ajouter un propriétaire' }).click();
  await carte.getByRole('textbox', { name: 'Nom (facultatif)' }).fill(nom);
  await carte.getByRole('spinbutton', { name: 'Part du bien, en %' }).fill('60');
  await carte.getByRole('checkbox', { name: /Nom confidentiel/ }).check();
  await sansViolationAxe(page, 'main');
  await carte.getByRole('button', { name: 'Ajouter', exact: true }).click();
  await expect(carte.getByRole('link', { name: nom })).toBeVisible();

  const vue = await api.get(`/api/v1/annonces/${annonce.id}/entrustment`);
  expect(vue.owners[0]).toMatchObject({ name: nom, confidential: true, share: 60 });
  expect((await api.get(`/api/v1/dossiers/${vue.dossierId}`)).leadName).not.toContain(nom);

  // Un collègue : le bien, mais pas le nom.
  const collegue = await connecter(page, 'demo-detroit-agent2');
  await page.goto(`/pro/annonces/${annonce.id}`);
  await page.getByRole('tab', { name: 'Le bien' }).click();
  await expect(carte.getByText('Propriétaire confidentiel')).toBeVisible();
  await expect(carte.getByText(nom)).toHaveCount(0);
  await sansViolationAxe(page, 'main');
  const autre = await apiPour(collegue.sub).get(`/api/v1/annonces/${annonce.id}/entrustment`);
  expect(autre.owners[0].name).toBeNull();
});
