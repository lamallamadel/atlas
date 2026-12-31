import { agenceNeuve, connecter, deposer, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 13 — Règles des dossiers : l'admin d'une agence neuve personnalise les règles « Achat »
 * (plus de visite directe depuis « Nouveau » ; la qualification réservée aux managers), publie,
 * active : le dossier ne propose plus ce passage, le tableau le refuse. Puis retour aux règles standard.
 */
test('admin : règles des dossiers personnalisées, publiées, actives, puis retour au standard', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-REGLES');
  const api = apiPour(admin);
  const lead = await api.nouveauLead('Acheteur règles');
  const cibles = async () =>
    (await api.get(`/api/v1/dossiers/${lead.id}/transitions`)).transitions.map((t: any) => t.statusCode);
  expect(await cibles()).toContain('CRM_VISIT_PLANNED');

  await connecter(page, admin);
  await page.goto('/pro/dashboard');
  await page.getByRole('navigation').getByRole('link', { name: 'Règles des dossiers' }).click();
  await expect(page.getByText('Les règles standard d’Atlas s’appliquent à ce type de dossier.')).toBeVisible();
  await page.getByRole('button', { name: 'Personnaliser les règles' }).click();
  await page.getByRole('group', { name: 'Affichage des règles' }).getByRole('button', { name: 'Liste' }).click();

  const depuisNouveau = page.getByRole('group', { name: 'Depuis « Nouveau »' });
  await depuisNouveau.getByRole('checkbox', { name: /^Nouveau → Visite/ }).uncheck();
  await page.getByRole('combobox', { name: /^Qui peut faire Nouveau → Qualifi/ }).selectOption('MANAGERS');
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Enregistrer le brouillon' }).click();
  await page.getByRole('button', { name: 'Publier' }).click();
  await page.getByRole('button', { name: 'Activer pour l’agence' }).click();
  await expect(page.getByText(/Les règles de l’agence s’appliquent \(version \d+\)/)).toBeVisible();

  // Le dossier suit les nouvelles règles.
  expect(await cibles()).not.toContain('CRM_VISIT_PLANNED');
  const versions = (await api.get('/api/v1/workflow/definitions?caseType=CRM_LEAD_BUY')).content;
  const active = versions.find((v: any) => v.isActive);
  expect(active).toMatchObject({ isPublished: true, caseType: 'CRM_LEAD_BUY' });
  const qualif = active.transitionsJson.find((t: any) => t.fromState === 'CRM_NEW' && t.toState === 'CRM_QUALIFIED');
  expect(qualif.allowedRoles).toEqual(['MANAGER', 'ADMIN', 'SUPER_ADMIN']);

  // Le tableau suit les mêmes règles : la carte déposée sur « Visite planifiée » revient (SF-03 CA-CRM-18).
  await page.goto('/pro/dossiers?type=CRM_LEAD_BUY');
  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  const tableau = page.getByRole('region', { name: 'Tableau des dossiers' });
  const colonne = (nom: string) => tableau.getByLabel(`Colonne ${nom}`, { exact: true });
  await deposer(page, colonne('Nouveau').getByRole('article', { name: lead.leadName }), colonne('Visite planifiée'));
  await expect(page.getByRole('alert').filter({ hasText: 'Passage non permis : de « Nouveau » vers « Visite planifiée ».' })).toBeVisible();
  await expect(colonne('Nouveau').getByRole('article', { name: lead.leadName })).toBeVisible();
  expect((await api.get(`/api/v1/dossiers/${lead.id}`)).statusCode).toBe('CRM_NEW');

  // Retour au standard.
  await page.goto('/pro/workflow-admin');
  await page.getByRole('button', { name: 'Revenir aux règles standard' }).click();
  await page.getByRole('button', { name: 'Oui, revenir au standard' }).click();
  await expect(page.getByText('Les règles standard d’Atlas s’appliquent à ce type de dossier.')).toBeVisible();
  expect(await cibles()).toContain('CRM_VISIT_PLANNED');
  await sansViolationAxe(page, 'main');
});

/**
 * Parcours 13 bis — Graphe des règles : l'admin déplace un statut, choisit le passage « Nouveau →
 * Qualifié », y ajoute une tâche automatique, enregistre, teste les règles, publie et active ; un
 * dossier qualifié reçoit la tâche.
 */
test('admin : graphe des règles, tâche automatique sur un passage, essai, puis effet réel', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-GRAPHE');
  const api = apiPour(admin);
  const lead = await api.nouveauLead('Acheteur graphe');

  await connecter(page, admin);
  await page.goto('/pro/workflow-admin');
  await page.getByRole('button', { name: 'Personnaliser les règles' }).click();

  const nouveau = page.getByRole('button', { name: /^Nouveau Départ/ });
  // Sans cela, la page défile au survol et la position lue avant n'est plus la bonne.
  await nouveau.scrollIntoViewIfNeeded();
  const avant = await nouveau.boundingBox();
  await nouveau.hover();
  await page.mouse.down();
  await page.mouse.move(avant!.x + avant!.width / 2 + 60, avant!.y + avant!.height / 2 + 40, { steps: 6 });
  await page.mouse.up();
  await expect(page.getByText('Changements non enregistrés')).toBeVisible();

  await nouveau.click();
  const reglages = page.getByRole('complementary', { name: 'Réglages' });
  await reglages.getByRole('button', { name: /^→ Qualifi/ }).click();
  const passage = reglages.getByRole('region', { name: /^Passage Nouveau → Qualifi/ });
  await passage.getByRole('button', { name: 'Ajouter une tâche' }).click();
  await passage.getByLabel('Titre de la tâche').fill('Proposer trois biens');
  await passage.getByLabel('À faire sous (jours)').fill('2');
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Enregistrer le brouillon' }).click();
  await expect(page.getByText('Changements non enregistrés')).toHaveCount(0);

  const essai = page.getByRole('region', { name: 'Tester les règles' });
  await essai.getByRole('button', { name: 'Tester' }).click();
  const resultat = essai.getByRole('list', { name: 'Résultat de l’essai' });
  await expect(resultat.getByRole('listitem').filter({ hasText: 'Qualifié' }).first()).toContainText('Tâche « Proposer trois biens », à faire sous 2 jours');
  await sansViolationAxe(page, 'main');

  await page.getByRole('button', { name: 'Publier' }).click();
  await page.getByRole('button', { name: 'Activer pour l’agence' }).click();
  await expect(page.getByText(/Les règles de l’agence s’appliquent \(version \d+\)/)).toBeVisible();

  // Positions et action enregistrées, puis effet sur un vrai passage.
  const active = (await api.get('/api/v1/workflow/definitions?caseType=CRM_LEAD_BUY')).content.find((v: any) => v.isActive);
  const depart = active.statesJson.find((st: any) => st.stateCode === 'CRM_NEW');
  expect(depart.positionX).toBeGreaterThan(24);
  await api.send('PATCH', `/api/v1/dossiers/${lead.id}/status`, { statusCode: 'CRM_QUALIFIED' });
  await expect.poll(async () =>
    (await api.get(`/api/v1/tasks?dossierId=${lead.id}`)).content.map((t: any) => t.title)).toContain('Proposer trois biens');
});
