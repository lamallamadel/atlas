import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 58 — Honoraires d'un mandat de vente conclu hors d'Atlas (SF-03 EX-CRM-086,
 * CA-CRM-48). Sans mandat signé sur Atlas, la carte ne connaît pas les honoraires : l'agent les
 * saisit dans le dossier, et le net vendeur se calcule. L'historique ne porte aucun montant.
 */
test('mandat papier : les honoraires saisis dans le dossier donnent le net vendeur', async ({ page, apiPour }) => {
  test.setTimeout(240_000);
  const admin = agenceNeuve('PARC-HONORAIRES');
  const api = apiPour(admin);
  const villa = await api.annoncePubliee('Villa du mandat papier', { category: 'HOUSE', price: 2_400_000, surface: 200 });
  const dossier = await api.nouveauLead('Vendeur Papier', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600058001', annonceId: villa.id });
  const honoraires = async () => (await api.get(`/api/v1/dossiers/${dossier.id}/mandate-terms`)).fees;

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${dossier.id}`);
  const carte = page.getByRole('region', { name: 'Prix et positionnement' });
  const fenetre = page.getByRole('dialog');

  // 1. Rien de saisi : la carte dit pourquoi le net vendeur manque, et où le renseigner.
  await expect(carte).toContainText(/Prix affiché\s*2\s400\s000 MAD/);
  await expect(carte).toContainText('Honoraires non renseignés : sans eux, le net vendeur ne se calcule pas.');
  await expect(carte).not.toContainText('Net vendeur');
  expect(await honoraires()).toMatchObject({ commissionKind: null, commissionValue: null, commissionPayer: null, source: null, editable: true });
  await sansViolationAxe(page, 'main');

  // 2. Un taux hors bornes, ou sans payeur, ne part pas ; des honoraires valides donnent le net vendeur.
  await carte.getByRole('button', { name: 'Renseigner l’estimation et les honoraires' }).click();
  await expect(fenetre).toContainText('Estimation et honoraires');
  await fenetre.getByLabel('Honoraires', { exact: true }).selectOption({ label: 'Pourcentage du prix' });
  await fenetre.getByLabel('Taux (% du prix)').fill('12');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toContainText('Le taux ne peut pas dépasser 10 %.');
  await expect(fenetre).toContainText('Indiquez qui paie les honoraires.');
  await sansViolationAxe(page, '[role="dialog"]');
  expect((await honoraires()).source).toBeNull();
  await fenetre.getByLabel('Taux (% du prix)').fill('5');
  await fenetre.getByLabel('À la charge de').selectOption({ label: 'Propriétaire' });
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte).toContainText(/Honoraires\s*5 % · Propriétaire/);
  await expect(carte).toContainText('Saisis dans le dossier : le mandat a été conclu hors d’Atlas.');
  await expect(carte).toContainText(/Net vendeur\s*2\s280\s000 MAD/);
  await expect(carte).toContainText(/Après 120\s000 MAD d’honoraires à sa charge, hors impôts et frais de notaire\./);
  await expect(carte).toContainText(`Honoraires renseignés par ${admin.name}`);
  await expect(carte).not.toContainText('Honoraires non renseignés');
  await sansViolationAxe(page, 'main');
  expect(await honoraires()).toMatchObject({ commissionKind: 'PERCENT', commissionValue: 5, commissionPayer: 'SELLER', source: 'DOSSIER', editable: true });

  // 3. L'historique dit qui a mis à jour les honoraires, sans montant ; ni la fiche ni la liste ne les portent.
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await expect(fil).toContainText(`${admin.name} a mis à jour les honoraires du mandat`);
  await expect(fil).not.toContainText('MANDATE_TERMS');
  await expect(fil).not.toContainText(/120\s?000|2\s?280\s?000/);
  expect(JSON.stringify(await api.get(`/api/v1/dossiers/${dossier.id}`))).not.toMatch(/commissionValue|commissionPayer/);
  expect(JSON.stringify(await api.get('/api/v1/dossiers?size=50'))).not.toMatch(/commissionValue|commissionPayer/);

  // 4. Sur téléphone, dans la partie « Vendeur » : un montant fixe partagé, puis les honoraires se retirent.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Vendeur' }).click();
  await carte.getByRole('button', { name: 'Modifier l’estimation et les honoraires' }).click();
  await expect(fenetre.getByLabel('Taux (% du prix)')).toHaveValue('5');
  await fenetre.getByLabel('Honoraires', { exact: true }).selectOption({ label: 'Montant fixe' });
  await fenetre.getByLabel('Montant (MAD)').fill('100000');
  await fenetre.getByLabel('À la charge de').selectOption({ label: 'Partagés entre les deux' });
  await sansViolationAxe(page, '[role="dialog"]');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte).toContainText(/Net vendeur\s*2\s350\s000 MAD/);
  await sansViolationAxe(page, 'main');
  expect(await honoraires()).toMatchObject({ commissionKind: 'FLAT', commissionValue: 100000, commissionPayer: 'SHARED', source: 'DOSSIER' });

  await carte.getByRole('button', { name: 'Modifier l’estimation et les honoraires' }).click();
  await fenetre.getByLabel('Honoraires', { exact: true }).selectOption({ label: 'Non renseignés' });
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte).toContainText('Honoraires non renseignés');
  await expect(carte).not.toContainText('Net vendeur');
  expect(await honoraires()).toMatchObject({ commissionKind: null, source: null, editable: true });

  // 5. Un mandat de location ne porte pas d'honoraires de vente : le serveur refuse.
  const bailleur = await api.nouveauLead('Bailleur Papier', { caseType: 'CRM_MANDATE_RENT', leadPhone: '+212600058002' });
  const refus = await api.raw('PUT', `/api/v1/dossiers/${bailleur.id}/mandate-terms`, { commissionKind: 'PERCENT', commissionValue: 5, commissionPayer: 'SELLER' });
  expect(refus.status()).toBe(400);
});
