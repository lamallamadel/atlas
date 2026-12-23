import { fauxBrainLlm } from './faux-brain-llm';
import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 33 — Administrateur d'agence : il apporte sa propre clé pour Atlas IA. Une clé refusée
 * n'est pas enregistrée ; une clé acceptée l'est, est nettoyée des espaces collés, et ne se relit
 * jamais à l'écran ni dans l'API (SF-29, EX-IAF-002/003).
 */
test('administrateur : clé d’IA testée, refusée puis enregistrée, jamais relue', async ({ page, apiPour }) => {
  const brain = await fauxBrainLlm();
  try {
    const admin = await connecter(page, 'demo-detroit-directeur');
    const api = apiPour(admin.sub);

    await page.goto('/pro/parametres/mcp?onglet=fournisseur');
    await expect(page.getByRole('heading', { name: 'Fournisseur d’IA' })).toBeVisible();
    await expect(page.getByTestId('llm-current')).toContainText('Atlas (défaut)');

    await page.getByLabel('Modèle', { exact: true }).fill('claude-sonnet-5-6');
    await page.getByLabel('Clé d’API', { exact: true }).fill('sk-ant-mauvaise');
    await page.getByRole('checkbox', { name: /J’accepte que les données de l’agence/ }).check({ force: true });
    await page.getByRole('button', { name: 'Tester et enregistrer' }).click();
    await expect(page.getByRole('alert')).toContainText('Le fournisseur a refusé cette clé.');
    await sansViolationAxe(page, 'main');

    await page.getByLabel('Clé d’API', { exact: true }).fill('  sk-ant-bon\n');
    await page.getByRole('button', { name: 'Tester et enregistrer' }).click();
    await expect(page.getByRole('status')).toContainText('Fournisseur vérifié et enregistré.');
    expect(brain.keysSeen).toEqual(['sk-ant-mauvaise', 'sk-ant-bon']);

    // Relu par l'API : la configuration est là, la clé ne l'est pas.
    await expect.poll(async () => (await api.get('/api/v1/integrations/llm/agency'))?.ownedByAgency).toBe(true);
    const relue = JSON.stringify(await api.get('/api/v1/integrations/llm/agency'));
    expect(relue).not.toContain('sk-ant');

    await page.reload();
    await expect(page.getByTestId('llm-current')).toContainText('Votre clé');
    await expect(page.getByLabel('Clé d’API', { exact: true })).toHaveValue('');
    expect(await page.content()).not.toContain('sk-ant-bon');
    await sansViolationAxe(page, 'main');
  } finally {
    await brain.close();
  }
});
