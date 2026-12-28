import { fauxBrainAssistant } from './faux-brain-assistant';
import { allumerIa, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 26 — Agent : Atlas IA. L'agent ouvre l'assistant par la pastille, pose une question sur un
 * client ; l'assistant cherche dans ses dossiers et répond avec un lien qui ouvre le dossier. La
 * conversation se retrouve dans l'historique, se renomme et se supprime.
 */
test('agent : question à Atlas IA, lien vers le dossier, historique', async ({ page, apiPour }) => {
  const brain = await fauxBrainAssistant();
  try {
    const agent = await connecter(page, 'demo-detroit-agent1');
    const api = apiPour(agent.sub);
    await allumerIa(apiPour, agent);
    const nom = `Parcours Assistant ${Date.now()}`;
    const lead = await api.nouveauLead(nom);

    await page.goto('/pro/dashboard');
    await page.getByRole('button', { name: 'Demander à Atlas' }).click();
    const panneau = page.getByRole('dialog', { name: 'Atlas IA' });
    await expect(panneau.getByText('Bonjour, que voulez-vous savoir ?')).toBeVisible();
    await sansViolationAxe(page, '[role="dialog"]');

    await panneau.getByLabel('Votre question').fill(`Où en est le dossier « ${nom} » ?`);
    await panneau.getByRole('button', { name: 'Envoyer' }).click();
    const lien = panneau.getByRole('link', { name: nom });
    await expect(lien).toBeVisible();
    await expect(panneau.getByText('A consulté : vos dossiers')).toBeVisible();
    expect(brain.turns[0].tools.map((t) => t.name)).not.toContain('chiffres_agence');

    await lien.click();
    await expect(page).toHaveURL(new RegExp(`/pro/dossiers/${lead.id}$`));
    await expect(panneau.getByText(`Dossier n° ${lead.id}`)).toBeVisible();

    // La conversation est enregistrée pour son auteur.
    const conversations = await api.get('/api/v1/assistant/conversations');
    expect(conversations[0].title).toContain(nom);

    await panneau.getByRole('button', { name: 'Historique' }).click();
    await panneau.getByLabel('Chercher dans l’historique').fill(nom);
    const titre = conversations[0].title as string;
    await panneau.getByRole('button', { name: `Renommer « ${titre} »` }).click();
    await panneau.getByLabel('Nouveau titre').fill('Suivi Parcours Assistant');
    await panneau.getByRole('button', { name: 'Enregistrer' }).click();
    await panneau.getByLabel('Chercher dans l’historique').fill('Suivi Parcours');
    await expect(panneau.getByRole('button', { name: /Suivi Parcours Assistant/ }).first()).toBeVisible();
    await sansViolationAxe(page, '[role="dialog"]');

    page.once('dialog', (d) => d.accept());
    await panneau.getByRole('button', { name: 'Supprimer « Suivi Parcours Assistant »' }).first().click();
    await expect.poll(async () =>
      (await api.get('/api/v1/assistant/conversations')).some((c: { id: number }) => c.id === conversations[0].id)).toBe(false);
  } finally {
    await brain.close();
  }
});
