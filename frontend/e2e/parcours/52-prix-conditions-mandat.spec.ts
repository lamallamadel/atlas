import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 52 — Prix et positionnement d'un mandat de vente (SF-03 EX-CRM-070 à 072, 075,
 * CA-CRM-33 à 35). L'agent renseigne l'estimation de l'agence ; la carte situe le prix affiché
 * dans la fourchette, donne l'écart au repère de prix, et l'historique ne porte aucun montant.
 */
test('mandat de vente : estimation de l’agence, place du prix, repère de prix', async ({ page, apiPour }) => {
  test.setTimeout(240_000);
  const admin = agenceNeuve('PARC-PRIX');
  const api = apiPour(admin);
  // Une ville propre au parcours : le repère de prix ne compte que ces annonces.
  const ville = `Repère ${Date.now().toString(36).toUpperCase()}`;
  for (const n of [1, 2, 3]) {
    await api.annoncePubliee(`Villa comparable ${n}`, { category: 'HOUSE', city: ville, address: `Centre, ${ville}`, price: 2_000_000, surface: 200 });
  }
  const villa = await api.annoncePubliee('Villa du vendeur', { category: 'HOUSE', city: ville, address: `Corniche, ${ville}`, price: 2_400_000, surface: 200 });
  const dossier = await api.nouveauLead('Vendeur Prix', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600052001', annonceId: villa.id });

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${dossier.id}`);

  // 1. Sans estimation : le prix affiché, le repère de prix, et l'invitation à la renseigner.
  const carte = page.getByRole('region', { name: 'Prix et positionnement' });
  await expect(carte).toContainText(/Prix affiché\s*2\s400\s000 MAD/);
  await expect(carte).toContainText('L’estimation de l’agence situe le prix');
  await expect(carte).toContainText('Repère de prix : 20 % au-dessus du prix au m² des annonces comparables.');
  await expect(carte.getByRole('progressbar')).toHaveCount(0);
  await sansViolationAxe(page, 'main');
  expect(await api.get(`/api/v1/dossiers/${dossier.id}/mandate-terms`)).toMatchObject({
    kind: 'SALE', price: 2400000, priceSource: 'LISTING', listingId: villa.id, conditions: null,
    pricing: { estimateLow: null, estimateHigh: null, position: null, marketGap: 0.2, marketWellAbove: true },
  });

  // 2. Une borne seule ne part pas ; la fourchette complète situe le prix dedans.
  await carte.getByRole('button', { name: 'Renseigner l’estimation' }).click();
  const fenetre = page.getByRole('dialog');
  await fenetre.getByLabel('Estimation basse (MAD)').fill('2270000');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toContainText('Indiquez aussi l’estimation haute.');
  await sansViolationAxe(page, '[role="dialog"]');
  await fenetre.getByLabel('Estimation haute (MAD)').fill('2530000');
  await fenetre.getByLabel('Estimation haute (MAD)').press('Enter');
  await expect(fenetre).toBeHidden();
  await expect(carte.getByRole('progressbar', { name: 'Prix affiché sur l’estimation haute : 94,9 %' })).toBeVisible();
  await expect(carte).toContainText(/Estimation de l’agence\s*2\s270\s000 MAD à 2\s530\s000 MAD/);
  await expect(carte).toContainText('Dans la fourchette de l’estimation.');
  await expect(carte).toContainText(`Estimation renseignée par ${admin.name}`);
  await sansViolationAxe(page, 'main');
  expect((await api.get(`/api/v1/dossiers/${dossier.id}/mandate-terms`)).pricing).toMatchObject({
    estimateLow: 2270000, estimateHigh: 2530000, estimateSource: 'DOSSIER', priceOnHighPercent: 94.9, position: 'WITHIN', gapPercent: null,
  });

  // 3. Estimation revue à la baisse : le prix passe au-dessus, la carte le signale.
  await carte.getByRole('button', { name: 'Modifier l’estimation' }).click();
  await expect(fenetre.getByLabel('Estimation basse (MAD)')).toHaveValue('2270000');
  await fenetre.getByLabel('Estimation basse (MAD)').fill('2000000');
  await fenetre.getByLabel('Estimation haute (MAD)').fill('2300000');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte.getByRole('progressbar', { name: 'Prix affiché sur l’estimation haute : 104,3 %' })).toBeVisible();
  await expect(carte).toContainText('4,3 % au-dessus de l’estimation haute : à revoir si les visites ne donnent pas d’offre.');
  expect((await api.get(`/api/v1/dossiers/${dossier.id}/mandate-terms`)).pricing).toMatchObject({
    estimateLow: 2000000, estimateHigh: 2300000, priceOnHighPercent: 104.3, position: 'ABOVE', gapPercent: 4.3,
  });

  // 4. L'historique dit qui a mis à jour l'estimation, sans montant ; ni la fiche ni la liste ne la portent.
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await expect(fil).toContainText(`${admin.name} a mis à jour l’estimation de l’agence`);
  await expect(fil).not.toContainText('MANDATE_TERMS');
  await expect(fil).not.toContainText(/2\s?300\s?000|2\s?530\s?000/);
  expect(JSON.stringify(await api.get(`/api/v1/dossiers/${dossier.id}`))).not.toMatch(/estimate|2300000/);
  expect(JSON.stringify(await api.get('/api/v1/dossiers?size=50'))).not.toMatch(/estimate|2300000/);

  // 5. Sur téléphone, dans la partie « Vendeur » : la carte tient, puis l'estimation se retire.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Vendeur' }).click();
  await expect(carte.getByRole('progressbar', { name: 'Prix affiché sur l’estimation haute : 104,3 %' })).toBeVisible();
  await sansViolationAxe(page, 'main');
  await carte.getByRole('button', { name: 'Modifier l’estimation' }).click();
  await fenetre.getByLabel('Estimation basse (MAD)').fill('');
  await fenetre.getByLabel('Estimation haute (MAD)').fill('');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte.getByRole('button', { name: 'Renseigner l’estimation' })).toBeVisible();
  expect((await api.get(`/api/v1/dossiers/${dossier.id}/mandate-terms`)).pricing).toMatchObject({ estimateLow: null, estimateHigh: null, position: null });
});

/**
 * Conditions de location d'un mandat de location (SF-03 EX-CRM-073 et 074, CA-CRM-36 à 38) : la
 * carte lit et modifie celles de l'annonce du bien ; sans annonce, elle dit où elles se renseignent.
 */
test('mandat de location : les conditions se lisent et s’écrivent sur l’annonce', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-CONDITIONS');
  const api = apiPour(admin);
  const studio = await api.annoncePubliee('Studio du bailleur', { type: 'RENT', category: 'STUDIO', price: 8_500, surface: 45 });
  const dossier = await api.nouveauLead('Bailleur Conditions', { caseType: 'CRM_MANDATE_RENT', leadPhone: '+212600052011', annonceId: studio.id });
  const sansAnnonce = await api.nouveauLead('Bailleur sans annonce', { caseType: 'CRM_MANDATE_RENT', leadPhone: '+212600052012' });

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${dossier.id}`);

  // 1. Rien de renseigné : la carte invite à le faire.
  const carte = page.getByRole('region', { name: 'Conditions de location' });
  await expect(carte).toContainText('Charges, dépôt de garantie, durée minimale et date de disponibilité');
  await sansViolationAxe(page, 'main');

  // 2. Un dépôt hors bornes ne part pas ; les conditions valides s'affichent, caution en dirhams comprise.
  await carte.getByRole('button', { name: 'Renseigner les conditions' }).click();
  const fenetre = page.getByRole('dialog');
  await fenetre.getByLabel('Charges mensuelles (MAD)').fill('500');
  await fenetre.getByLabel('Charges comprises').selectOption({ label: 'Non' });
  await fenetre.getByLabel('Dépôt de garantie (mois)').fill('13');
  await fenetre.getByLabel('Durée minimale (mois)').fill('12');
  await fenetre.getByLabel('Disponible à partir du').fill('2027-01-20');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toContainText('Le dépôt de garantie se compte en mois entiers, de 0 à 12.');
  await sansViolationAxe(page, '[role="dialog"]');
  await fenetre.getByLabel('Dépôt de garantie (mois)').fill('2');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte).toContainText(/Charges\s*500 MAD \/ mois, en sus du loyer/);
  await expect(carte).toContainText(/Dépôt de garantie\s*2 mois \(17\s000 MAD\)/);
  await expect(carte).toContainText(/Durée minimale du bail\s*12 mois/);
  await expect(carte).toContainText(/Disponible à partir du\s*20 janvier 2027/);
  await expect(carte.getByRole('link', { name: 'Voir l’annonce' })).toHaveAttribute('href', `/pro/annonces/${studio.id}`);
  await sansViolationAxe(page, 'main');

  // 3. C'est l'annonce qui les porte : une seule source pour la fiche, le portail et l'appariement.
  expect((await api.get(`/api/v1/annonces/${studio.id}`)).rulesJson).toMatchObject({
    monthlyCharges: 500, chargesIncluded: false, depositMonths: 2, minLeaseMonths: 12, availableFrom: '2027-01-20',
  });
  expect(await api.get(`/api/v1/dossiers/${dossier.id}/mandate-terms`)).toMatchObject({
    kind: 'RENT', price: 8500, listingId: studio.id, pricing: null,
    conditions: { editable: true, monthlyCharges: 500, chargesIncluded: false, depositMonths: 2, depositAmount: 17000, minLeaseMonths: 12, availableFrom: '2027-01-20' },
  });
  await page.getByRole('tab', { name: 'Activité' }).click();
  await expect(page.getByRole('region', { name: 'Chronologie' })).toContainText(`${admin.name} a mis à jour les conditions de location`);

  // 4. Sur téléphone, dans la partie « Bailleur » : on retire le dépôt, le reste demeure.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Bailleur' }).click();
  await expect(carte).toContainText(/Dépôt de garantie\s*2 mois/);
  await sansViolationAxe(page, 'main');
  await carte.getByRole('button', { name: 'Modifier les conditions de location' }).click();
  await expect(fenetre.getByLabel('Charges mensuelles (MAD)')).toHaveValue('500');
  await fenetre.getByLabel('Dépôt de garantie (mois)').fill('');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte).not.toContainText('Dépôt de garantie');
  await expect(carte).toContainText(/Durée minimale du bail\s*12 mois/);
  const regles = (await api.get(`/api/v1/annonces/${studio.id}`)).rulesJson;
  expect(regles).toMatchObject({ monthlyCharges: 500, minLeaseMonths: 12 });
  expect(regles).not.toHaveProperty('depositMonths');

  // 5. Sans annonce de location : la carte dit où les conditions se renseignent, et le serveur refuse l'écriture.
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto(`/pro/dossiers/${sansAnnonce.id}`);
  await expect(carte).toContainText('Les conditions de location se renseignent sur l’annonce du bien');
  await expect(carte.getByRole('button')).toHaveCount(0);
  await sansViolationAxe(page, 'main');
  expect((await api.raw('PUT', `/api/v1/dossiers/${sansAnnonce.id}/mandate-terms`, { depositMonths: 2 })).status()).toBe(409);
  // Un mandat de location ne porte pas d'estimation.
  expect((await api.raw('PUT', `/api/v1/dossiers/${dossier.id}/mandate-terms`, { estimateLow: 1, estimateHigh: 2 })).status()).toBe(400);
});
