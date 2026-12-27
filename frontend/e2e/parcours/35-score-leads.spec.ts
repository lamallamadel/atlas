import { agenceNeuve, cocher, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 35 — Administrateur : score des leads. Il voit ses dossiers classés avec le détail des
 * points, change le barème, active le passage automatique (coupé au départ) et recalcule.
 */
test('administrateur : barème des leads réglé, dossiers reclassés', async ({ page, apiPour }) => {
  const api = apiPour(await connecter(page, agenceNeuve('PARC-SCORE')));
  const lead = await api.nouveauLead('Score', { source: 'REFERRAL' });
  await api.send('POST', `/api/lead-scoring/calculate/${lead.id}`);

  await page.goto('/pro/score-leads');
  const ligne = page.getByRole('listitem').filter({ hasText: lead.leadName });
  await expect(ligne).toContainText('Provenance 25');

  const auto = page.getByRole('checkbox', { name: /Passer seul en qualification/ });
  await expect(auto).not.toBeChecked();
  await page.getByLabel('Seuil (points)').fill('90');
  await page.getByLabel('Recommandation').fill('40');
  await cocher(page, /Passer seul en qualification/);
  await page.getByRole('button', { name: 'Enregistrer le barème' }).click();
  // Le message est aussi lu aux lecteurs d'écran : on vise celui qui se voit.
  await expect(page.getByText(/^Barème enregistré/)).toBeVisible();

  const bareme = await api.get('/api/lead-scoring/config/active');
  expect(bareme).toMatchObject({ autoQualificationThreshold: 90, autoQualificationEnabled: true });
  expect(bareme.sourceWeights.referral).toBe(40);

  await page.getByRole('button', { name: 'Recalculer' }).click();
  await expect(ligne).toContainText('Provenance 40');
  // Sous le seuil : le statut n'a pas bougé.
  expect((await api.get(`/api/v1/dossiers/${lead.id}`)).statusCode).toBe('CRM_NEW');
  await sansViolationAxe(page);
});
