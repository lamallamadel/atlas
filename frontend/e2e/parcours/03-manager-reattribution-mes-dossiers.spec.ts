import { compte, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 3 — L'admin active « chaque agent ne voit que ses dossiers » ; le manager attribue
 * deux dossiers d'un coup à une autre agente ; l'agent de départ ne les voit plus (liste, fiche, API).
 */
test('manager : attribution groupée, puis l’agent ne voit plus les dossiers', async ({ browser, apiPour }) => {
  const agent1 = apiPour('demo-detroit-agent1');
  const admin = apiPour('demo-detroit-directeur');
  const prefixe = `Parcours Lot ${Date.now().toString(36).toUpperCase()}`;
  const a = await agent1.nouveauLead(`${prefixe} A`);
  const b = await agent1.nouveauLead(`${prefixe} B`);
  const imane = compte('demo-detroit-agent2');

  try {
    // 1. L'admin restreint les agents à leurs dossiers (Paramètres → Équipe).
    const adminPage = await (await browser.newContext()).newPage();
    await connecter(adminPage, 'demo-detroit-directeur');
    await adminPage.goto('/pro/parametres/equipe');
    const restriction = adminPage.getByRole('checkbox', { name: 'Chaque agent ne voit que ses dossiers' });
    await expect(restriction).not.toBeChecked();
    await restriction.locator('xpath=ancestor::label[1]').click();
    await expect(restriction).toBeChecked();
    await expect.poll(async () => (await admin.get('/api/v1/team/settings')).restrictAgentsToOwnDossiers).toBe(true);

    // 2. Le manager coche les deux dossiers et les attribue à Imane.
    const managerPage = await (await browser.newContext()).newPage();
    await connecter(managerPage, 'demo-detroit-manager');
    await managerPage.goto('/pro/dossiers');
    await managerPage.getByRole('searchbox', { name: 'Rechercher lead, téléphone, annonce…' }).fill(prefixe);
    const tableau = managerPage.getByRole('table', { name: 'Liste des dossiers' });
    await expect(tableau.getByRole('row')).toHaveCount(3);
    await tableau.getByRole('checkbox', { name: `Sélectionner ${a.leadName}` }).check();
    await tableau.getByRole('checkbox', { name: `Sélectionner ${b.leadName}` }).check();
    const barre = managerPage.getByRole('region', { name: 'Attribution groupée' });
    await expect(barre).toContainText('2 dossiers sélectionnés');
    await barre.getByRole('combobox', { name: 'Attribuer à' }).selectOption({ label: imane.name });
    await barre.getByRole('button', { name: 'Attribuer' }).click();
    await expect(managerPage.getByText(`2 dossiers attribués à ${imane.name}.`, { exact: true })).toBeVisible();
    await expect(barre).toBeHidden();
    await expect(tableau).toContainText(imane.name);
    await sansViolationAxe(managerPage, 'main');

    const manager = apiPour('demo-detroit-manager');
    for (const d of [a, b]) {
      expect((await manager.get(`/api/v1/dossiers/${d.id}`)).assignedTo).toBe(imane.sub);
    }

    // 3. L'agent de départ ne les voit plus : ni dans sa liste, ni par leur adresse, ni par l'API.
    const agentPage = await (await browser.newContext()).newPage();
    await connecter(agentPage, 'demo-detroit-agent1');
    await agentPage.goto('/pro/dossiers');
    await agentPage.getByRole('searchbox', { name: 'Rechercher lead, téléphone, annonce…' }).fill(prefixe);
    await expect(agentPage.getByRole('table', { name: 'Liste des dossiers' })).not.toContainText(prefixe);
    expect((await agent1.raw('GET', `/api/v1/dossiers/${a.id}`)).status()).toBe(404);
    await agentPage.goto(`/pro/dossiers/${a.id}`);
    await expect(agentPage.getByText('Dossier introuvable')).toBeVisible();
    await expect(agentPage.getByText(a.leadName)).toHaveCount(0);

    // Imane, elle, les voit.
    expect((await apiPour(imane.sub).get(`/api/v1/dossiers/${a.id}`)).leadName).toBe(a.leadName);
  } finally {
    await admin.send('PUT', '/api/v1/team/settings', { restrictAgentsToOwnDossiers: false });
  }
});
