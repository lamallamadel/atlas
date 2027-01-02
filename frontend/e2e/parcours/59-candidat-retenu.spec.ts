import { agenceNeuve, connecter, etapeEnCours, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 59 — Candidat retenu d'un mandat de location (SF-03 EX-CRM-087 à 089, CA-CRM-49 et
 * 50). L'agent relie le mandat au dossier du locataire que le bailleur retient : la carte lit ses
 * pièces et dit ce qu'il en est de l'étape « Dossier complet », sans la bloquer. L'historique du
 * mandat ne nomme pas le candidat.
 */
test('mandat de location : candidat retenu, ses pièces et l’étape « Dossier complet »', async ({ page, apiPour }) => {
  test.setTimeout(240_000);
  const admin = agenceNeuve('PARC-CANDIDAT');
  const api = apiPour(admin);
  const studio = await api.annoncePubliee('Studio du bailleur', { type: 'RENT', category: 'STUDIO', price: 8_500, surface: 45 });
  const mandat = await api.nouveauLead('Bailleur Candidat', { caseType: 'CRM_MANDATE_RENT', leadPhone: '+212600059001', annonceId: studio.id });
  for (const code of ['CRM_MANDATE_SIGNED', 'CRM_LISTED']) {
    await api.send('PATCH', `/api/v1/dossiers/${mandat.id}/status`, { statusCode: code });
  }
  const autre = await api.nouveauLead('Locataire Ailleurs', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600059002' });
  const locataire = await api.nouveauLead('Locataire Studio', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600059003', annonceId: studio.id });
  const acheteur = await api.nouveauLead('Acheteur Hors Sujet', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600059004' });
  const retenu = () => api.get(`/api/v1/dossiers/${mandat.id}/retained-candidate`);
  const pieces = await api.get(`/api/v1/dossiers/${locataire.id}/pieces`);
  expect(pieces.total).toBeGreaterThan(0);

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${mandat.id}`);
  const carte = page.getByRole('region', { name: 'Candidat retenu' });
  const statut = page.getByRole('region', { name: 'Statut' });

  // 1. Aucun candidat : la carte dit à quoi elle sert.
  await expect(carte).toContainText('Reliez ce mandat au dossier du locataire que le bailleur retient');
  expect(await retenu()).toMatchObject({ candidate: null, completeStageReached: false, hint: 'NONE' });
  await sansViolationAxe(page, 'main');

  // 2. Le choix ne propose que des dossiers de locataire, celui du bien d'abord ; la recherche le trouve.
  await carte.getByRole('button', { name: 'Choisir un candidat' }).click();
  const choix = carte.getByRole('list', { name: 'Dossiers de locataire' });
  await expect(choix.getByRole('listitem')).toHaveCount(2);
  await expect(choix.getByRole('listitem').first()).toContainText(locataire.leadName);
  await expect(choix.getByRole('listitem').first()).toContainText('Sur une annonce de ce bien');
  await expect(choix).not.toContainText(acheteur.leadName);
  await sansViolationAxe(page, 'main');
  await carte.getByLabel('Rechercher un dossier de locataire').fill(autre.leadName);
  await expect(choix.getByRole('listitem')).toHaveCount(1);
  await expect(choix).toContainText(autre.leadName);
  await carte.getByLabel('Rechercher un dossier de locataire').fill(locataire.leadName);
  await expect(choix.getByRole('listitem')).toHaveCount(1);
  await carte.getByRole('button', { name: `Retenir ${locataire.leadName}` }).click();

  // 3. Retenu : un lien vers son dossier, ses pièces reçues et celles qui manquent.
  await expect(carte.getByRole('link', { name: locataire.leadName })).toHaveAttribute('href', `/pro/dossiers/${locataire.id}`);
  await expect(carte).toContainText(new RegExp(`Pièces reçues\\s*0 sur ${pieces.total}`));
  await expect(carte.getByRole('progressbar', { name: `Pièces du candidat reçues : 0 sur ${pieces.total}` })).toBeVisible();
  for (const p of pieces.pieces) await expect(carte).toContainText(p.label);
  await expect(carte).toContainText(`Retenu par ${admin.name}`);
  await sansViolationAxe(page, 'main');
  expect(await retenu()).toMatchObject({
    candidate: { dossierId: locataire.id, name: locataire.leadName, visible: true, received: 0, total: pieces.total, complete: false },
    completeStageReached: false, hint: 'NONE',
  });
  // Un dossier qui n'est pas celui d'un locataire, ou le mandat lui-même, est refusé : le candidat reste.
  for (const id of [acheteur.id, mandat.id]) {
    expect((await api.raw('PUT', `/api/v1/dossiers/${mandat.id}/retained-candidate`, { candidateDossierId: id })).status()).toBe(400);
  }
  expect((await retenu()).candidate.dossierId).toBe(locataire.id);

  // 4. Le mandat passe à « Dossier complet » alors qu'il manque des pièces : rien ne bloque, la carte le signale.
  for (const libelle of ['Candidature reçue', 'Dossier complet']) {
    await statut.getByRole('button', { name: libelle, exact: true }).click();
    await expect(etapeEnCours(page)).toContainText(libelle);
  }
  await expect(carte).toContainText('Le mandat est à « Dossier complet » alors qu’il manque des pièces au dossier du candidat.');
  expect(await retenu()).toMatchObject({ completeStageReached: true, hint: 'PIECES_MISSING' });
  await sansViolationAxe(page, 'main');

  // 5. Les pièces arrivent sur le dossier du locataire : la carte du mandat le lit, l'alerte s'efface.
  for (const p of pieces.pieces) {
    await api.send('PUT', `/api/v1/dossiers/${locataire.id}/pieces/${p.code}/seen`);
  }
  await page.reload();
  await expect(carte).toContainText(new RegExp(`Pièces reçues\\s*${pieces.total} sur ${pieces.total}`));
  await expect(carte).not.toContainText('il manque des pièces');
  expect(await retenu()).toMatchObject({ candidate: { received: pieces.total, missing: [], complete: true }, hint: 'NONE' });

  // 6. L'historique du mandat dit qu'un candidat a été retenu, sans le nommer.
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await expect(fil).toContainText(`${admin.name} a retenu un candidat`);
  await expect(fil).not.toContainText('CANDIDATE_');
  await expect(fil).not.toContainText(locataire.leadName);

  // 7. Sur téléphone, dans la partie « Bailleur » : le candidat se retire, la carte le dit de l'étape.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Bailleur' }).click();
  await expect(carte.getByRole('link', { name: locataire.leadName })).toBeVisible();
  await sansViolationAxe(page, 'main');
  await carte.getByRole('button', { name: 'Retirer le candidat retenu' }).click();
  await expect(carte.getByRole('button', { name: 'Choisir un candidat' })).toBeVisible();
  await expect(carte).toContainText('Le mandat est à « Dossier complet » sans candidat retenu');
  await sansViolationAxe(page, 'main');
  expect(await retenu()).toMatchObject({ candidate: null, completeStageReached: true, hint: 'NO_CANDIDATE' });
  // Retirer une seconde fois ne change rien ; un mandat de vente n'a pas de candidat retenu.
  expect((await api.raw('DELETE', `/api/v1/dossiers/${mandat.id}/retained-candidate`)).status()).toBe(200);
  const vente = await api.nouveauLead('Vendeur Sans Candidat', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600059005' });
  expect((await api.raw('GET', `/api/v1/dossiers/${vente.id}/retained-candidate`)).status()).toBe(409);
});
