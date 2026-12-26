import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 36 — Administrateur : rapports par e-mail. Sans annuaire (Keycloak absent ici), Atlas ne
 * peut pas vérifier les destinataires : l'écran le dit et rien n'est programmé.
 */
test('administrateur : aucun rapport programmé sans destinataire vérifié', async ({ page, apiPour }) => {
  const api = apiPour(await connecter(page, agenceNeuve('PARC-RAPPORT')));
  await page.goto('/pro/reports');
  await expect(page.getByRole('heading', { name: 'Envoi par e-mail' })).toBeVisible();
  await expect(page.getByText('Aucun envoi programmé.')).toBeVisible();

  await page.getByRole('button', { name: 'Programmer un envoi' }).click();
  const formulaire = page.getByRole('form', { name: 'Programmer un envoi' });
  await formulaire.getByLabel('Fréquence').selectOption({ label: 'Chaque mois' });
  await expect(formulaire.getByLabel('Jour du mois')).toBeVisible();
  await expect(formulaire.getByText(/La liste des managers et administrateurs n’est pas disponible/)).toBeVisible();
  await formulaire.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(formulaire.getByText('Choisissez au moins un destinataire.')).toBeVisible();

  expect((await api.get('/api/v1/scheduled-reports')).content).toHaveLength(0);
  await sansViolationAxe(page);
});
