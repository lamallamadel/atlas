import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 44 — Écrans du quotidien : une tâche créée avec une échéance puis modifiée, le message
 * d'un visiteur gardé quand l'agent réécrit les notes, et des préférences qui restent.
 */
test('agent : tâche avec échéance, créée puis modifiée', async ({ page, apiPour }) => {
  const titre = `Rappeler le notaire ${Date.now().toString(36).toUpperCase()}`;
  await connecter(page, 'demo-detroit-agent1');
  await page.goto('/pro/tasks');
  await page.getByRole('button', { name: 'Nouvelle tâche' }).first().click();
  const creation = page.getByRole('dialog').last();
  await creation.getByLabel('Titre').fill(titre);
  await creation.getByLabel('Échéance').fill('2027-03-01');
  await sansViolationAxe(page, '[role="dialog"]');
  await creation.getByRole('button', { name: 'Créer' }).click();
  await expect(page.getByText('Tâche créée', { exact: true })).toBeVisible();
  await expect(creation).toBeHidden();

  const api = apiPour('demo-detroit-agent1');
  const tache = async () => {
    const taches = await api.get('/api/v1/tasks?size=1000');
    return taches.content.find((t: { title: string }) => t.title.startsWith(titre));
  };
  expect((await tache()).dueDate).toBe('2027-03-01T09:00:00');

  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Liste' }).click();
  await page.getByRole('row', { name: new RegExp(titre) }).getByRole('button', { name: 'Modifier la tâche' }).click();
  const edition = page.getByRole('dialog').last();
  await expect(edition.getByLabel('Échéance')).toHaveValue('2027-03-01');
  await edition.getByLabel('Titre').fill(`${titre} (acte)`);
  await edition.getByLabel('Échéance').fill('2027-03-02');
  await edition.getByRole('button', { name: 'Mettre à jour' }).click();
  await expect(page.getByText('Tâche mise à jour', { exact: true })).toBeVisible();
  expect(await tache()).toEqual(expect.objectContaining({ title: `${titre} (acte)`, dueDate: '2027-03-02T09:00:00' }));
});

test('agent : le message du visiteur reste quand les notes changent', async ({ page, apiPour }) => {
  const agent = apiPour('demo-detroit-agent1');
  const annonce = await agent.annoncePubliee(`Parcours Message ${Date.now().toString(36).toUpperCase()}`);
  const visiteur = `Visiteuse ${Date.now().toString(36).toUpperCase()}`;
  const mots = 'Je cherche un trois pièces avec terrasse';
  await agent.send('POST', '/api/v1/portal/leads', {
    annonceId: annonce.id, name: visiteur, phone: '+2126' + String(Date.now()).slice(-8), requestType: 'CONTACT', message: mots, consent: true,
  });
  const dossier = (await agent.get(`/api/v1/dossiers?q=${encodeURIComponent(visiteur)}`)).content[0];
  await agent.send('PATCH', `/api/v1/dossiers/${dossier.id}/notes`, { notes: 'Note de l’agent' });

  await connecter(page, 'demo-detroit-agent1');
  await page.goto(`/pro/dossiers/${dossier.id}`);
  await page.getByRole('tab', { name: /^Activité/ }).click();
  const demande = page.getByRole('main').getByRole('listitem').filter({ hasText: 'Demande du client' });
  await expect(demande).toContainText(mots);
  await expect(demande.getByRole('button', { name: /Actions pour la note/ })).toHaveCount(0);
  await sansViolationAxe(page, 'main');
});

test('agent : ses préférences sont enregistrées', async ({ page, apiPour }) => {
  const api = apiPour('demo-detroit-agent1');
  await api.send('PUT', '/api/v1/user/preferences/shortcuts', { preferences: { keyboardShortcutsEnabled: true } });
  await connecter(page, 'demo-detroit-agent1');
  await page.goto('/pro/parametres/preferences');
  const raccourcis = page.getByRole('checkbox', { name: 'Activer les raccourcis clavier' });
  await expect(raccourcis).toBeChecked();
  await raccourcis.press('Space');
  await expect(raccourcis).not.toBeChecked();
  await page.getByRole('button', { name: 'Enregistrer les modifications' }).click();
  await expect(page.getByText('Préférences enregistrées avec succès', { exact: true })).toBeVisible();
  expect((await api.get('/api/v1/user/preferences')).shortcuts.keyboardShortcutsEnabled).toBe(false);

  await page.reload();
  await expect(raccourcis).not.toBeChecked();
  await sansViolationAxe(page, 'main');
  // Remis comme avant pour les autres parcours.
  await api.send('PUT', '/api/v1/user/preferences/shortcuts', { preferences: { keyboardShortcutsEnabled: true } });
});
