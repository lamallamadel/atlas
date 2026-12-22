import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 29 — Administrateur d'une agence neuve : tâches programmées d'Atlas IA. Il active le brief du matin, le reçoit
 * tout de suite pour le voir (rangé dans ses conversations, ouvert dans le panneau), le retrouve en
 * « Dernier brief », puis par le lien que portent la notification et l'e-mail. Aucun modèle d'IA
 * n'est appelé : la page est tirée de ses dossiers.
 */
test('administrateur : brief du matin activé, reçu tout de suite, rouvert par son lien', async ({ page, apiPour }) => {
  const admin = await connecter(page, agenceNeuve('PARC-BRIEF'));
  const api = apiPour(admin);
  await api.nouveauLead(`Brief ${Date.now()}`);

  await page.goto('/pro/assistant');
  await page.getByRole('link', { name: 'Programmées' }).click();
  await expect(page).toHaveURL(/\/pro\/assistant\/programmees$/);
  const brief = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: 'Brief du matin' }) });
  const interrupteur = brief.getByRole('checkbox', { name: 'Brief du matin' });
  await expect(interrupteur).not.toBeChecked();
  await interrupteur.locator('xpath=ancestor::label[1]').click();
  await expect.poll(async () =>
    (await api.get('/api/v1/assistant/schedules')).find((s: { kind: string }) => s.kind === 'BRIEF').enabled).toBe(true);
  await expect(brief.getByLabel('Recevoir aussi par e-mail')).toBeChecked();

  await brief.getByRole('button', { name: 'Recevoir maintenant' }).click();
  const panneau = page.getByRole('dialog', { name: 'Atlas IA' });
  await expect(panneau.getByText('Nouveaux dossiers').first()).toBeVisible();
  const apercu = page.getByRole('region', { name: 'Dernier brief' });
  await expect(apercu).toContainText('Brief du');
  await sansViolationAxe(page, 'main');

  const derniere = (await api.get('/api/v1/assistant/schedules')).find((s: { kind: string }) => s.kind === 'BRIEF');
  await panneau.getByRole('button', { name: 'Fermer l’assistant' }).click();
  await page.goto(`/pro/assistant?conversation=${derniere.lastConversationId}`);
  await expect(page.getByRole('dialog', { name: 'Atlas IA' }).getByText('Nouveaux dossiers').first()).toBeVisible();
});
