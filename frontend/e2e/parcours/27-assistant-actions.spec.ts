import { fauxBrainAssistant } from './faux-brain-assistant';
import { allumerIa, connecter, creneauLibre, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 27 — Agent : Atlas IA prépare, l'agent décide. Sur la page du dossier, l'assistant
 * propose une visite : rien n'existe avant « Confirmer », puis le rendez-vous est dans le dossier.
 * Ensuite l'agent cite le client avec @ pour une tâche, corrige le titre, puis annule : aucune tâche.
 */
test('agent : visite confirmée depuis une carte, tâche citée avec @ puis annulée', async ({ page, apiPour }) => {
  const libre = await creneauLibre(apiPour('demo-detroit-agent1'));
  const brain = await fauxBrainAssistant({ debut: `${libre.jour} ${libre.heure}` });
  try {
    const agent = await connecter(page, 'demo-detroit-agent1');
    const api = apiPour(agent.sub);
    await allumerIa(apiPour, agent);
    const jeton = `Carte${Date.now()}`;
    const nom = `Parcours ${jeton}`;
    const lead = await api.nouveauLead(nom);
    const rendezVous = async () =>
      ((await api.get(`/api/v1/appointments?dossierId=${lead.id}`)).content ?? []).length;
    const taches = async () =>
      ((await api.get(`/api/v1/tasks?dossierId=${lead.id}`)).content ?? []).length;

    await page.goto(`/pro/dossiers/${lead.id}`);
    await page.getByRole('button', { name: 'Demander à Atlas' }).click();
    const panneau = page.getByRole('dialog', { name: 'Atlas IA' });

    await panneau.getByLabel('Votre question').fill(`Planifie une visite demain pour « ${nom} »`);
    await panneau.getByRole('button', { name: 'Envoyer' }).click();
    const carte = panneau.getByRole('article', { name: /Planifier un rendez-vous avec/ });
    await expect(carte).toContainText('Rien n’est fait avant votre confirmation.');
    expect(await rendezVous()).toBe(0);
    await sansViolationAxe(page, '[role="dialog"]');

    await carte.getByRole('button', { name: 'Confirmer' }).click();
    await expect(carte.getByRole('status')).toContainText('Rendez-vous planifié.');
    await expect.poll(rendezVous).toBe(1);

    // Tâche : le client est cité avec @, choisi dans la liste.
    await panneau.getByRole('button', { name: 'Nouvelle conversation' }).click();
    const saisie = panneau.getByLabel('Votre question');
    await saisie.fill(`Crée une tâche pour @${jeton}`);
    await panneau.getByRole('option', { name: new RegExp(nom) }).click();
    await expect(panneau.getByText(`@${nom}`).first()).toBeVisible();
    await panneau.getByRole('button', { name: 'Envoyer' }).click();
    const tache = panneau.getByRole('article', { name: /Créer une tâche/ });
    await tache.getByLabel('Titre de la tâche').fill('Rappeler pour la visite');
    await tache.getByRole('button', { name: 'Annuler' }).click();
    await expect(tache).toContainText('Annulé, rien n’a été fait.');
    expect(await taches()).toBe(0);
    await sansViolationAxe(page, '[role="dialog"]');
  } finally {
    await brain.close();
  }
});
