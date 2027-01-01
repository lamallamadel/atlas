import { fauxBrainClauses } from './faux-brain-clauses';
import { allumerIa, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 18 — Agent : conditions particulières du compromis. L'agent écrit les points convenus,
 * l'IA les rédige en clauses, Atlas signale une durée qui n'était pas dans les points, l'agent
 * corrige, enregistre, et le projet de compromis reprend les clauses.
 */
test('agent : conditions particulières rédigées par l’IA, relues et reprises au compromis', async ({ page, apiPour }) => {
  const brain = await fauxBrainClauses();
  try {
    const agent = await connecter(page, 'demo-detroit-agent1');
    const api = apiPour(agent.sub);
    await allumerIa(apiPour, agent);
    const lead = await api.nouveauLead('Parcours Clauses', { caseType: 'CRM_MANDATE_SALE' });

    await page.goto(`/pro/dossiers/${lead.id}`);
    // Un mandat de vente : l'onglet des documents porte le nom du type (EX-CRM-054).
    await page.getByRole('tab', { name: 'Mandat et documents' }).click();
    await page.getByLabel('Points convenus entre les parties').fill('- cuisine équipée laissée\n- départ du vendeur 2 mois après l’acte');
    await page.getByRole('button', { name: 'Rédiger les clauses avec l’IA' }).click();

    const propositions = page.getByRole('region', { name: /Propositions de l’IA/ });
    await expect(propositions.getByRole('listitem')).toHaveCount(2);
    await expect(propositions.getByRole('listitem').nth(1)).toContainText('À vérifier : 3 ne figure pas dans vos points.');
    expect(brain.points[0]).toContain('cuisine équipée laissée');

    await propositions.getByRole('button', { name: 'Garder' }).first().click();
    await expect(propositions.getByRole('listitem')).toHaveCount(1);
    await propositions.getByRole('button', { name: 'Garder' }).click();
    const clause2 = page.getByLabel('Texte de la clause 2');
    await expect(page.getByText('À vérifier : 3 ne figure pas dans vos points.')).toBeVisible();
    await clause2.fill('Le vendeur libère les lieux dans un délai de 2 mois à compter de la signature de l’acte.');
    await page.getByRole('button', { name: 'Enregistrer les clauses' }).click();
    await expect(page.getByText('Clauses enregistrées : elles entrent dans le projet de compromis.').first()).toBeVisible();

    // Relu par l'API (la réponse peut précéder de peu la validation de la transaction).
    await expect.poll(async () => (await api.get(`/api/v1/dossiers/${lead.id}/closing/clauses`)).clauses).toEqual([
      { text: 'Le vendeur laisse dans le bien la cuisine équipée, comprise dans le prix.', aiDrafted: true },
      { text: 'Le vendeur libère les lieux dans un délai de 2 mois à compter de la signature de l’acte.', aiDrafted: true },
    ]);

    await page.getByRole('button', { name: 'Prévisualiser' }).click();
    const projet = page.getByRole('article');
    await expect(projet.getByRole('heading', { name: 'Conditions particulières' })).toBeVisible();
    await expect(projet).toContainText('délai de 2 mois');
    await sansViolationAxe(page, 'main');
  } finally {
    await brain.close();
  }
});
