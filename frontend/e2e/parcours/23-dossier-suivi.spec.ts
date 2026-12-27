import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 23 : tout le travail sur un acheteur depuis l'onglet « Suivi » de son dossier. L'agent
 * décrit le projet, planifie la visite d'un bien proposé, garde une note, puis retrouve la journée
 * dans la chronologie.
 */
test('agent : projet, bien, visite et note sans quitter le dossier', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const lead = await api.nouveauLead('Parcours Suivi');
  await page.goto(`/pro/dossiers/${lead.id}`);

  // 1. Son projet : les biens de l'agence suivent aussitôt.
  await page.getByRole('button', { name: 'Décrire son projet' }).click();
  const projet = page.getByRole('dialog', { name: 'Projet du client' });
  await projet.getByRole('button', { name: 'Appartement' }).click();
  await projet.getByRole('textbox', { name: 'Villes (séparées par des virgules)' }).fill('Tanger');
  await projet.getByRole('spinbutton', { name: 'Budget maximum' }).fill('1800000');
  await sansViolationAxe(page, '[role="dialog"]');
  await projet.getByRole('button', { name: 'Enregistrer', exact: true }).click();
  await expect(projet).toBeHidden();
  await expect(page.getByRole('region', { name: 'Son projet' })).toContainText(/1\s800\s000 MAD/);
  const biens = page.getByRole('region', { name: /biens? pour Parcours$/ });
  await expect(biens.getByRole('list', { name: 'Biens proposés' }).getByRole('listitem').first()).toContainText('Dans le budget');

  // 2. Visite d'un bien, sans passer par l'annonce.
  const visite = biens.getByRole('button', { name: /^Visite de / }).first();
  const titre = (await visite.getAttribute('aria-label'))!.replace('Visite de ', '');
  await visite.click();
  await biens.getByRole('button', { name: 'Créer le rendez-vous' }).click();
  await expect(biens.getByText('Visite planifiée')).toBeVisible();
  await expect(page.getByRole('region', { name: 'Prochain rendez-vous' })).toContainText(titre);

  // 3. Note enregistrée toute seule, relue après rechargement.
  const notes = page.getByRole('region', { name: 'Notes du dossier' });
  await notes.getByRole('textbox', { name: 'Notes du dossier' }).fill('Préfère un étage élevé.');
  await expect(notes.getByRole('status')).toHaveText('Enregistré');
  await page.reload();
  await expect(notes.getByRole('textbox', { name: 'Notes du dossier' })).toHaveValue('Préfère un étage élevé.');
  await expect(biens.getByText('Visite planifiée')).toBeVisible();
  await sansViolationAxe(page, 'main');

  // 4. Chronologie : note sur place, filtre, textes lisibles.
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await fil.getByRole('textbox', { name: 'Nouvelle note' }).fill('Rappeler après la visite.');
  await fil.getByRole('button', { name: 'Ajouter', exact: true }).click();
  const jour = fil.getByRole('list', { name: 'Aujourd’hui' });
  await expect(jour.getByRole('listitem').first()).toContainText('Rappeler après la visite.');
  await expect(jour).toContainText('Rendez-vous créé');
  await expect(jour).toContainText('Dossier créé');
  await expect(jour).not.toContainText('CRM_');
  await fil.getByRole('button', { name: 'Notes', exact: true }).click();
  await expect(jour.getByRole('listitem')).toHaveCount(1);
  await sansViolationAxe(page, 'main');

  const rendezVous = await api.get(`/api/v1/appointments?dossierId=${lead.id}`);
  expect(rendezVous.content).toHaveLength(1);
  expect((await api.get(`/api/v1/dossiers/${lead.id}`)).notes).toBe('Préfère un étage élevé.');
});
