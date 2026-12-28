import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { fauxBrainAssistant } from './faux-brain-assistant';
import { agenceNeuve, cocher, connecter, creneauLibre, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 41 — IA de l'agence : coupée au départ, l'administrateur accepte l'annexe et l'allume,
 * l'agent interroge Atlas IA (le nom du client ne part pas chez le modèle), reprend un critère lu
 * dans ses notes, ne peut pas noter « Absent » avant l'heure, puis l'administrateur coupe tout.
 */
test('administrateur et agent : IA allumée par accord, noms masqués, puis coupée', async ({ page, browser, apiPour }) => {
  const brain = await fauxBrainAssistant();
  try {
    const admin = agenceNeuve('PARC-ACCORD');
    const agent = { ...admin, sub: `${admin.orgId.toLowerCase()}-agent`, name: `Agent ${admin.orgId}`, roles: ['AGENT'] } as DemoAccount;
    const api = apiPour(agent);
    const lead = await api.nouveauLead('Cliente Discrète');
    const question = { text: `Où en est « ${lead.leadName} » ?` };

    // 1. Coupée : rien ne part.
    expect((await api.raw('POST', '/api/v1/assistant/messages', question)).status()).toBe(403);
    expect(brain.turns).toHaveLength(0);

    // 2. L'accord est demandé avant d'allumer.
    await connecter(page, admin);
    await page.goto('/pro/parametres/mcp?onglet=ia');
    await expect(page.getByTestId('ai-state')).toHaveText('Coupée');
    await page.getByRole('button', { name: 'Allumer l’IA' }).click();
    await expect(page.getByRole('alert')).toContainText('Acceptez l’annexe IA');
    await cocher(page, /J’accepte l’annexe IA/);
    await page.getByRole('button', { name: 'Allumer l’IA' }).click();
    await expect(page.getByTestId('ai-state')).toHaveText('Allumée');
    await sansViolationAxe(page, 'main');

    // 3. L'agent interroge Atlas IA : vrai nom dans la réponse, repère chez le modèle.
    const reponse = await api.send('POST', '/api/v1/assistant/messages', question);
    expect(JSON.stringify(reponse)).toContain(lead.leadName);
    expect(brain.turns.length).toBeGreaterThan(0);
    expect(JSON.stringify(brain.turns)).not.toContain('Discrète');

    // 4. Un critère lu dans ses notes, avec sa solidité ; rien n'est enregistré sans lui.
    await api.send('PATCH', `/api/v1/dossiers/${lead.id}/notes`, { notes: 'Cherche un appartement à Tanger, budget 900 000 dh maximum' });
    const lu = await api.send('POST', `/api/v1/dossiers/${lead.id}/search-criteria/suggest`);
    expect(lu.suggestion.cities).toEqual(['Tanger']);
    expect(lu.levels.cities).toBe('POSSIBLE');

    const chezAgent = await (await browser.newContext()).newPage();
    await connecter(chezAgent, agent);
    await chezAgent.goto(`/pro/dossiers/${lead.id}?onglet=ia`);
    await chezAgent.getByRole('tab', { name: 'IA', exact: true }).click();
    await expect(chezAgent.getByRole('heading', { name: 'En attente' })).toBeVisible();
    await sansViolationAxe(chezAgent, 'main');

    // 5. « Absent » se note après l'heure, jamais avant.
    const { jour, heure } = await creneauLibre(api);
    const fin = `${String(Number(heure.slice(0, 2)) + 1).padStart(2, '0')}:00`;
    const rdv = await api.send('POST', '/api/v1/appointments', {
      dossierId: lead.id, startTime: `${jour}T${heure}:00`, endTime: `${jour}T${fin}:00`, status: 'SCHEDULED',
    });
    expect((await api.raw('PUT', `/api/v1/appointments/${rdv.id}`, { status: 'NO_SHOW' })).status()).toBe(400);

    // 6. Coupée : l'effet est immédiat.
    const avant = brain.turns.length;
    await page.getByRole('button', { name: 'Couper l’IA' }).click();
    await expect(page.getByTestId('ai-state')).toHaveText('Coupée');
    expect((await api.raw('POST', '/api/v1/assistant/messages', question)).status()).toBe(403);
    expect(brain.turns).toHaveLength(avant);
  } finally {
    await brain.close();
  }
});
