import { agenceNeuve, connecter, etapeEnCours, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 53 — Parcours du mandat de location après les visites (SF-03 EX-CRM-076, 077,
 * CA-CRM-39). L'agent fait avancer le dossier étape par étape : candidature reçue, dossier
 * complet, accord du bailleur, bail signé. Les étapes du mandat de vente ne sont ni proposées ni
 * acceptées, et « Gagné » ne s'ouvre qu'au bail signé.
 */
test('mandat de location : de la candidature au bail signé, étape par étape', async ({ page, apiPour }) => {
  test.setTimeout(240_000);
  const admin = agenceNeuve('PARC-BAIL');
  const api = apiPour(admin);
  const dossier = await api.nouveauLead('Bailleur Parcours', { caseType: 'CRM_MANDATE_RENT', leadPhone: '+212600053001' });
  for (const code of ['CRM_MANDATE_SIGNED', 'CRM_LISTED']) {
    await api.send('PATCH', `/api/v1/dossiers/${dossier.id}/status`, { statusCode: code });
  }
  const etat = () => api.get(`/api/v1/dossiers/${dossier.id}/transitions`);
  const codes = async () => (await etat()).transitions.map((t: any) => t.statusCode);

  // 1. Les étapes du type, dans l'ordre du serveur : plus d'offre, de négociation ni de compromis.
  const { stages } = await api.get('/api/v1/dossiers/facets?caseType=CRM_MANDATE_RENT');
  expect(stages.map((s: any) => s.statusCode)).toEqual([
    'CRM_MANDATE_PENDING', 'CRM_MANDATE_SIGNED', 'CRM_LISTED', 'CRM_VISIT_PLANNED', 'CRM_VISIT_DONE',
    'CRM_APPLICATION_RECEIVED', 'CRM_APPLICATION_COMPLETE', 'CRM_LANDLORD_APPROVED', 'CRM_LEASE_SIGNED',
    'CRM_CLOSED_WON', 'CRM_CLOSED_LOST',
  ]);

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${dossier.id}`);
  const statut = page.getByRole('region', { name: 'Statut' });
  const etapes = page.getByRole('list', { name: 'Étapes du dossier' });
  await expect(etapeEnCours(page)).toContainText('En commercialisation');
  await expect(etapes).toContainText('Candidature reçue');
  await expect(etapes).toContainText('Bail signé');
  await expect(etapes).not.toContainText('Offre reçue');
  await expect(etapes).not.toContainText('Compromis signé');
  await expect(statut.getByRole('button', { name: 'Offre reçue', exact: true })).toHaveCount(0);
  await sansViolationAxe(page, 'main');

  // 2. Une étape du mandat de vente, ou une étape sautée, est refusée : rien ne bouge.
  for (const code of ['CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION', 'CRM_COMPROMISE_SIGNED', 'CRM_LANDLORD_APPROVED']) {
    const refus = await api.raw('PATCH', `/api/v1/dossiers/${dossier.id}/status`, { statusCode: code });
    expect(refus.status(), code).toBe(400);
  }
  expect((await etat()).statusCode).toBe('CRM_LISTED');

  // 3. L'agent avance, une étape à la fois ; « Gagné » n'est pas proposé avant le bail signé.
  for (const [libelle, code] of [
    ['Candidature reçue', 'CRM_APPLICATION_RECEIVED'],
    ['Dossier complet', 'CRM_APPLICATION_COMPLETE'],
    ['Accord du bailleur', 'CRM_LANDLORD_APPROVED'],
  ]) {
    await statut.getByRole('button', { name: libelle, exact: true }).click();
    await expect(etapeEnCours(page)).toContainText(libelle);
    expect((await etat()).statusCode).toBe(code);
    expect(await codes()).not.toContain('CRM_CLOSED_WON');
    await expect(statut.getByRole('button', { name: 'Gagné', exact: true })).toHaveCount(0);
  }
  // Le candidat peut encore se retirer : retour en commercialisation possible.
  expect(await codes()).toEqual(expect.arrayContaining(['CRM_LEASE_SIGNED', 'CRM_LISTED', 'CRM_CLOSED_LOST']));
  await sansViolationAxe(page, 'main');

  // 4. Sur téléphone : le bail se signe, et le dossier peut alors être gagné.
  await page.setViewportSize({ width: 390, height: 844 });
  await statut.getByRole('button', { name: 'Bail signé', exact: true }).click();
  await expect(etapeEnCours(page)).toContainText('Bail signé');
  await expect(statut.getByRole('button', { name: 'Gagné', exact: true })).toBeVisible();
  await sansViolationAxe(page, 'main');
  const fin = await etat();
  expect(fin).toMatchObject({ caseType: 'CRM_MANDATE_RENT', statusCode: 'CRM_LEASE_SIGNED', statusLabel: 'Bail signé', stage: 'OPEN' });
  expect(fin.transitions.map((t: any) => t.statusCode).sort()).toEqual(['CRM_CLOSED_LOST', 'CRM_CLOSED_WON']);
  expect((await api.get(`/api/v1/dossiers/${dossier.id}`)).status).toBe('APPOINTMENT');
  await page.setViewportSize({ width: 1280, height: 800 });

  // 5. La liste range le dossier à sa nouvelle étape.
  await page.goto('/pro/dossiers?type=CRM_MANDATE_RENT');
  const liste = page.getByRole('list', { name: 'Liste des dossiers' });
  await expect(liste.getByRole('button', { name: new RegExp(dossier.leadName) })).toContainText('Bail signé');
  const filtre = await api.get('/api/v1/dossiers?caseType=CRM_MANDATE_RENT&statusCode=CRM_LEASE_SIGNED');
  expect(filtre.content.map((d: any) => d.id)).toEqual([dossier.id]);
  await sansViolationAxe(page, 'main');
});
