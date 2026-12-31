import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 47 — Liste des dossiers par type (SF-03 EX-CRM-049 et 050, CA-CRM-16) : l'agent choisit
 * « Mandat de vente », le filtre d'étape propose alors les étapes d'un mandat dans l'ordre du
 * serveur, et « Offre reçue » ne garde que le mandat à cette étape, là où « Rendez-vous »
 * confondait les deux. Le type et l'étape restent choisis au retour d'un dossier.
 */
test('liste des dossiers : filtre par type, compteurs et étapes du type', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-TYPES');
  const api = apiPour(admin);
  const offre = await api.nouveauLead('Vendeur Offre', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600020001' });
  const nego = await api.nouveauLead('Vendeur Négociation', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600020002' });
  for (const code of ['CRM_MANDATE_SIGNED', 'CRM_LISTED', 'CRM_OFFER_RECEIVED']) {
    await api.send('PATCH', `/api/v1/dossiers/${offre.id}/status`, { statusCode: code });
    await api.send('PATCH', `/api/v1/dossiers/${nego.id}/status`, { statusCode: code });
  }
  await api.send('PATCH', `/api/v1/dossiers/${nego.id}/status`, { statusCode: 'CRM_NEGOTIATION' });
  await api.nouveauLead('Acquéreur', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600020003' });
  await api.nouveauLead('Locataire', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600020004' });

  await connecter(page, admin);
  await page.goto('/pro/dossiers');
  const types = page.getByRole('group', { name: 'Type de dossier' });
  const etapes = page.getByRole('group', { name: 'Filtres des dossiers' });
  const liste = page.getByRole('list', { name: 'Liste des dossiers' });

  // 1. Sans type : le nombre de dossiers de chaque type, et les six états communs.
  await expect(types.getByRole('button', { name: 'Tous les types 4', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(types.getByRole('button', { name: 'Achat Acquéreurs 1', exact: true })).toBeVisible();
  await expect(types.getByRole('button', { name: 'Location Locataires 1', exact: true })).toBeVisible();
  await expect(types.getByRole('button', { name: 'Mandat de location Bailleurs 0', exact: true })).toBeVisible();
  await expect(types.getByRole('button', { name: 'Prospect Prospects 0', exact: true })).toBeVisible();
  await expect(etapes.getByRole('button')).toHaveText(
    ['Tous', 'Nouveaux 2', 'En qualification 0', 'Qualifiés 0', 'Rendez-vous 2', 'Gagnés 0', 'Perdus 0'], { useInnerText: true });
  await expect(liste.getByRole('listitem')).toHaveCount(4);

  // 2. « Mandat de vente » : deux dossiers, et les étapes d'un mandat à la place des états communs.
  await types.getByRole('button', { name: 'Mandat de vente Vendeurs 2', exact: true }).click();
  await expect(types.getByRole('button', { name: 'Mandat de vente Vendeurs 2', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(liste.getByRole('listitem')).toHaveCount(2);
  const serveur = await api.get('/api/v1/dossiers/facets?caseType=CRM_MANDATE_SALE');
  expect(serveur.stages.map((s: any) => s.statusCode)).toEqual(expect.arrayContaining(['CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION']));
  await expect(etapes.getByRole('button')).toHaveText(
    ['Tous', ...serveur.stages.map((s: any) => `${s.label} ${s.count}`)], { useInnerText: true });
  await expect(etapes.getByRole('button', { name: 'Rendez-vous' })).toHaveCount(0);

  // 3. « Offre reçue » : le seul mandat à cette étape.
  await etapes.getByRole('button', { name: 'Offre reçue 1', exact: true }).click();
  await expect(liste.getByRole('listitem')).toHaveCount(1);
  await expect(liste).toContainText(offre.leadName);
  await expect(liste).not.toContainText(nego.leadName);
  await expect(page).toHaveURL(/type=CRM_MANDATE_SALE/);
  await expect(page).toHaveURL(/etape=CRM_OFFER_RECEIVED/);
  const filtre = await api.get('/api/v1/dossiers?caseType=CRM_MANDATE_SALE&statusCode=CRM_OFFER_RECEIVED');
  expect(filtre.content.map((d: any) => d.id)).toEqual([offre.id]);
  // L'état commun, lui, confond les deux mandats.
  expect((await api.get('/api/v1/dossiers?caseType=CRM_MANDATE_SALE&status=APPOINTMENT')).totalElements).toBe(2);
  await sansViolationAxe(page, 'main');

  // 4. Au retour d'un dossier, le type et l'étape sont toujours choisis.
  await page.getByRole('link', { name: 'Ouvrir le dossier' }).click();
  await expect(page).toHaveURL(new RegExp(`/pro/dossiers/${offre.id}$`));
  // Pendant le changement de page, le titre de la liste peut encore être là : on vise celui de la fiche.
  const titreFiche = page.getByRole('heading', { level: 1 }).filter({ hasText: offre.leadName });
  await expect(titreFiche).toBeVisible();
  await page.goBack();
  await expect(types.getByRole('button', { name: 'Mandat de vente Vendeurs 2', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(etapes.getByRole('button', { name: 'Offre reçue 1', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(liste.getByRole('listitem')).toHaveCount(1);

  // Même chose par le lien « Dossiers » de la fiche, et non par le bouton Précédent du navigateur.
  await page.getByRole('link', { name: 'Ouvrir le dossier' }).click();
  await expect(titreFiche).toBeVisible();
  await page.getByRole('main').getByRole('link', { name: 'Dossiers', exact: true }).click();
  await expect(page).toHaveURL(/\/pro\/dossiers\?.*type=CRM_MANDATE_SALE/);
  await expect(page).toHaveURL(/etape=CRM_OFFER_RECEIVED/);
  await expect(types.getByRole('button', { name: 'Mandat de vente Vendeurs 2', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(etapes.getByRole('button', { name: 'Offre reçue 1', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(liste.getByRole('listitem')).toHaveCount(1);

  // 5. Le tableau ne montre que les dossiers du type choisi.
  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  await expect(page.getByRole('main').getByRole('article')).toHaveCount(2);
  await types.getByRole('button', { name: 'Tous les types 4', exact: true }).click();
  await expect(page.getByRole('main').getByRole('article')).toHaveCount(4);
});
