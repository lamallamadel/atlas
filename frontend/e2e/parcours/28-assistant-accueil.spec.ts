import { fauxBrainAssistant } from './faux-brain-assistant';
import { allumerIa, agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 28 — Administrateur d'une agence neuve : accueil d'Atlas IA. Le menu mène à l'accueil,
 * « À traiter aujourd'hui » montre la tâche en retard créée avant, son bouton envoie la question
 * au panneau. Sur la page Compétences, l'administrateur coupe « Biens pour un client » : elle
 * disparaît de l'accueil.
 */
test('administrateur : accueil d’Atlas IA, tâche en retard, compétence coupée', async ({ page, apiPour }) => {
  const brain = await fauxBrainAssistant();
  try {
    const admin = await connecter(page, agenceNeuve('PARC-IA'));
    const api = apiPour(admin);
    await allumerIa(apiPour, admin);
    const hier = new Date(Date.now() - 86_400_000).toISOString().slice(0, 19);
    await api.send('POST', '/api/v1/tasks', {
      title: 'Envoyer le mandat signé', dueDate: hier, priority: 'MEDIUM', assignedTo: admin.sub, status: 'TODO',
    });

    await page.goto('/pro/dashboard');
    await page.getByRole('navigation', { name: 'Navigation principale', exact: true }).getByRole('link', { name: 'Atlas IA' }).click();
    await expect(page).toHaveURL(/\/pro\/assistant$/);
    // L'accueil du CRM salue aussi par le prénom : on attend qu'il ait quitté la page.
    await expect(page.locator('app-dashboard')).toHaveCount(0);
    await expect(page.getByRole('main').getByRole('heading', { level: 1, name: /Bonjour/ })).toBeVisible();
    const jour = page.getByRole('region', { name: 'À traiter aujourd’hui' });
    await expect(jour.getByRole('heading', { name: '1 tâche en retard' })).toBeVisible();
    await expect(jour).toContainText('Envoyer le mandat signé');
    await sansViolationAxe(page, 'main');

    await jour.getByRole('button', { name: 'Voir les tâches' }).click();
    const panneau = page.getByRole('dialog', { name: 'Atlas IA' });
    await expect(panneau.getByText('Quelles sont mes tâches en retard, et par laquelle commencer ?')).toBeVisible();
    await expect.poll(() => brain.turns.length).toBeGreaterThan(0);
    await panneau.getByRole('button', { name: 'Fermer l’assistant' }).click();

    // Compétences : l'administrateur coupe « Biens pour un client ».
    await page.getByRole('link', { name: 'Compétences' }).click();
    await expect(page).toHaveURL(/\/pro\/assistant\/competences$/);
    const interrupteur = page.getByRole('checkbox', { name: 'Biens pour un client' });
    await expect(interrupteur).toBeChecked();
    await interrupteur.locator('xpath=ancestor::label[1]').click();
    await expect(interrupteur).not.toBeChecked();
    await expect.poll(async () =>
      (await api.get('/api/v1/assistant/skills')).find((s: { code: string }) => s.code === 'BIENS_POUR_CLIENT').enabled).toBe(false);
    await sansViolationAxe(page, 'main');

    await page.goto('/pro/assistant');
    const competences = page.getByRole('region', { name: 'Compétences' });
    await expect(competences.getByRole('button', { name: 'Mes relances' })).toBeVisible();
    await expect(competences.getByRole('button', { name: 'Biens pour un client' })).toHaveCount(0);
  } finally {
    await brain.close();
  }
});
