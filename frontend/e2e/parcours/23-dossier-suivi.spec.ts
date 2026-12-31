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
  // La visite devient la prochaine action du dossier, dans une seule carte (SF-03 EX-CRM-056).
  const action = page.getByRole('region', { name: 'Prochaine action' });
  await expect(action).toContainText('Rendez-vous');
  await expect(action).toContainText(titre);
  await expect(page.getByRole('region', { name: 'Prochain rendez-vous' })).toHaveCount(0);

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

/**
 * Le type se lit partout où un dossier est cité (SF-03 EX-CRM-047, CA-CRM-13) : un mandat de
 * location ne s'appelle plus « Location » comme le dossier d'un locataire.
 */
test('agent : le titre et le rôle disent le type du dossier, sur la fiche comme dans la liste', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const mandat = await api.nouveauLead('Parcours Bailleur', { caseType: 'CRM_MANDATE_RENT' });
  const location = await api.nouveauLead('Parcours Locataire', { caseType: 'CRM_LEAD_RENT' });

  await page.goto(`/pro/dossiers/${mandat.id}`);
  await expect(page.getByRole('heading', { level: 1, name: `Mandat de location ${mandat.leadName}` })).toBeVisible();
  const sousTitre = (id: number) => page.getByRole('paragraph').filter({ hasText: `Dossier #${id} ·` });
  await expect(sousTitre(mandat.id)).toContainText('Bailleur');
  await expect(page.getByRole('tab', { name: 'Mandat et documents' })).toBeVisible();

  await page.goto(`/pro/dossiers/${location.id}`);
  await expect(page.getByRole('heading', { level: 1, name: `Location ${location.leadName}` })).toBeVisible();
  await expect(sousTitre(location.id)).toContainText('Locataire');
  // L'onglet des documents porte le nom du type ; l'ancien lien l'ouvre toujours (EX-CRM-054, CA-CRM-19).
  await page.goto(`/pro/dossiers/${location.id}?onglet=documents`);
  await expect(page.getByRole('tab', { name: 'Bail et documents' })).toHaveAttribute('aria-selected', 'true');
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await sansViolationAxe(page, 'main');

  // La liste écrit le même mot, à côté du repère.
  await page.goto('/pro/dossiers');
  const liste = page.getByRole('list', { name: 'Liste des dossiers' });
  const chercher = page.getByRole('searchbox', { name: 'Nom ou téléphone' });
  await chercher.fill(location.leadName);
  await expect(liste.getByRole('button', { name: new RegExp(location.leadName) })).toContainText(`Location · `);
  await chercher.fill(mandat.leadName);
  const ligne = liste.getByRole('button', { name: new RegExp(mandat.leadName) });
  await expect(ligne).toContainText('Mandat de location · ');
  await ligne.click();
  await expect(page.getByRole('region', { name: 'Aperçu du dossier' })).toContainText(`Mandat de location · Bailleur · n° ${mandat.id}`);
  await sansViolationAxe(page, 'main');

  expect((await api.get(`/api/v1/dossiers/${mandat.id}`)).caseType).toBe('CRM_MANDATE_RENT');
});

/**
 * Fiche par type (SF-03 lot 5) : une seule carte « Prochaine action », le client joignable depuis
 * l'en-tête, et un prospect précisé en Location sans changer d'étape ni de numéro (EX-CRM-053, 056, 057).
 */
test('agent : prochaine action, accès direct au client et prospect précisé en Location', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const prospect = await api.nouveauLead('Parcours Prospect', { caseType: 'CRM_LEAD' });
  const avant = await api.get(`/api/v1/dossiers/${prospect.id}`);
  await page.goto(`/pro/dossiers/${prospect.id}`);
  await expect(page.getByRole('heading', { level: 1, name: `Prospect ${prospect.leadName}` })).toBeVisible();

  // En-tête : appeler et écrire sans chercher le numéro.
  const joindre = page.getByRole('group', { name: 'Joindre le client' });
  await expect(joindre.getByRole('link', { name: 'Appeler' })).toHaveAttribute('href', `tel:${avant.leadPhone}`);
  await expect(joindre.getByRole('link', { name: 'WhatsApp' })).toHaveAttribute('href', `https://wa.me/${avant.leadPhone.replace('+', '')}`);

  // Rien de prévu : la carte le dit, et la tâche créée d'ici devient la prochaine action du dossier.
  const action = page.getByRole('region', { name: 'Prochaine action' });
  await expect(action).toContainText('Aucune action prévue');
  await action.getByRole('button', { name: 'Nouvelle tâche' }).click();
  const tache = page.getByRole('dialog', { name: 'Nouvelle tâche' });
  await tache.getByRole('textbox', { name: 'Titre' }).fill('Rappeler pour le budget');
  await tache.getByRole('button', { name: 'Créer' }).click();
  await expect(tache).toBeHidden();
  await expect(action).toContainText('Rappeler pour le budget');
  await expect(action).not.toContainText('Aucune action prévue');
  const [resume] = await api.get(`/api/v1/dossiers/summaries?ids=${prospect.id}`);
  expect(resume.next).toMatchObject({ kind: 'TASK', title: 'Rappeler pour le budget' });

  // Projet à préciser : Location. Rien n'est envoyé avant la confirmation.
  const choix = page.getByRole('region', { name: 'Projet à préciser' });
  await choix.getByRole('button', { name: /^Location/ }).click();
  await expect(choix).toContainText('Le dossier devient un dossier Location, à la même étape.');
  expect((await api.get(`/api/v1/dossiers/${prospect.id}`)).caseType).toBe('CRM_LEAD');
  await sansViolationAxe(page, 'main');
  await choix.getByRole('button', { name: 'Confirmer : Location' }).click();
  await expect(page.getByRole('heading', { level: 1, name: `Location ${prospect.leadName}` })).toBeVisible();
  await expect(choix).toHaveCount(0);
  await expect(page.getByRole('tab', { name: 'Bail et documents' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Son projet' })).toBeVisible();
  const apres = await api.get(`/api/v1/dossiers/${prospect.id}`);
  expect(apres).toMatchObject({ id: prospect.id, caseType: 'CRM_LEAD_RENT', statusCode: avant.statusCode });

  // La tâche faite quitte la carte.
  await action.getByRole('button', { name: 'Marquer comme faite' }).click();
  await expect(action).toContainText('Aucune action prévue');
  expect((await api.get(`/api/v1/dossiers/summaries?ids=${prospect.id}`))[0].next).toBeNull();
  await sansViolationAxe(page, 'main');

  // L'historique porte le changement de type.
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await expect(fil).toContainText('a précisé le projet : dossier Location (était Prospect)');
  await expect(fil).not.toContainText('CASE_TYPE_CHANGED');
});
