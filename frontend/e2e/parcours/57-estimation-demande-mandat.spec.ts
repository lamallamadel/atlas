import { expect, agenceNeuve, connecter, sansViolationAxe, test } from './support';

/**
 * Parcours 57 — Estimation du bien d'une demande de mandat (SF-33, lot 4.3 ; EX-AGT-091 à 095 ;
 * R-AGT-29, 30 ; CA-AGT-066 à 068). Un particulier demande une proposition à une agence vérifiée.
 * L'agence estime le bien depuis la demande : le bien vient de la demande, elle ne saisit que l'étage
 * et l'état. Tant que la proposition n'est pas envoyée, le particulier ne lit rien de l'estimation.
 * L'agent éteint, l'estimation faite reste lisible et peut encore être reprise. « Reprendre la
 * fourchette » remplit les deux montants ; la proposition envoyée, le particulier lit la fourchette et
 * la mention « Calculé sur des prix affichés, pas sur des prix de vente. », sur sa demande puis dans la
 * fenêtre « Confier mon bien à cette agence ». Il ne lit ni les comparables, ni la médiane, ni l'avis de
 * valeur. Chaque état est relu auprès du serveur.
 *
 * La ville est propre au parcours : les annonces des autres parcours n'entrent pas dans le calcul.
 */
test('estimation d’une demande de mandat : l’agence estime, reprend la fourchette, le particulier lit la mention', async ({ page, browser, apiPour }) => {
  test.setTimeout(180_000);
  const owner = apiPour('demo-owner-02');
  const agence = apiPour('demo-detroit-directeur');
  const confrereA = apiPour(agenceNeuve('PARC-EDMA'));
  const confrereB = apiPour(agenceNeuve('PARC-EDMB'));
  const suffixe = Date.now().toString(36).toUpperCase();
  const ville = `Ville ${suffixe}`;
  const bien = (surface: number, price: number) => ({ city: ville, district: 'Centre', address: `Centre, ${ville}`, surface, price });

  // Trois annonces comparables dans le quartier, d'autres annonceurs que l'agence qui estime.
  await confrereA.annoncePubliee(`Confrère 1 ${suffixe}`, bien(100, 1_300_000));
  await confrereA.annoncePubliee(`Confrère 2 ${suffixe}`, bien(100, 1_400_000));
  await confrereB.annoncePubliee(`Confrère 3 ${suffixe}`, bien(100, 1_500_000));
  const agentAvant = (await agence.get('/api/v1/agents')).agents.find((a: any) => String(a.key).toLowerCase() === 'valuation');
  await agence.send('PUT', '/api/v1/agents/valuation', { enabled: true });

  // Le particulier : son bien, puis une demande adressée à l'agence. Son prix souhaité est hors de la
  // fourchette : un montant de l'estimation qu'il lirait ne pourrait venir que de la proposition.
  const propriete = await owner.send('POST', '/api/v1/owner/properties', {
    title: `Appartement à confier ${suffixe}`, propertyType: 'Appartement', transactionType: 'SALE', city: ville, district: 'Centre',
    address: '4 rue du Parcours', surface: 100, rooms: 4, expectedPrice: 1_620_000,
    description: 'Appartement familial de quatre pièces, lumineux, proche des écoles et du tramway.',
  });
  const demande = await owner.send('POST', '/api/v1/owner/mandate-requests', {
    propertyId: propriete.id, visibility: 'MREQ_DIRECT', targetAgencyOrgId: agence.account.orgId, mandateTypes: ['EXCLUSIVE'],
  });
  const estimations = () => agence.get(`/api/v1/marketplace/requests/${demande.id}/valuations`);
  const vuParLeParticulier = async () => JSON.stringify([
    await owner.get(`/api/v1/owner/mandate-requests/${demande.id}`),
    (await owner.get('/api/v1/owner/mandate-requests')).filter((d: any) => d.id === demande.id),
    await owner.get(`/api/v1/owner/properties/${propriete.id}`),
  ]);
  expect((await estimations()).latest ?? null).toBeNull();

  // 1. L'agence ouvre la demande : le bloc « Estimation » montre le bien de la demande.
  await connecter(page, 'demo-detroit-directeur');
  await page.goto(`/pro/mandats/demandes/${demande.id}`);
  const fiche = page.getByRole('region', { name: 'Demande choisie' });
  const bloc = fiche.getByRole('region', { name: 'Estimation', exact: true });
  await expect(bloc).toContainText('Appartement · à vendre · 100 m²');
  await expect(bloc).toContainText(`Centre, ${ville}`);
  const formulaire = bloc.getByRole('form', { name: 'Estimer le bien de cette demande' });
  await expect(formulaire.getByRole('combobox', { name: 'Étage' })).toBeVisible();
  await expect(formulaire.getByRole('combobox', { name: 'État' })).toBeVisible();
  await expect(formulaire.getByLabel('Quartier')).toHaveCount(0);
  await expect(formulaire.getByLabel('Surface, en m²')).toHaveCount(0);
  await expect(bloc).not.toContainText('4 rue du Parcours');
  await sansViolationAxe(page, 'main');

  // 2. « Estimer ce bien » : la fourchette, la fiabilité, la mention. Le serveur garde l'estimation.
  await formulaire.getByRole('button', { name: 'Estimer ce bien' }).click();
  await expect(bloc).toContainText('Fourchette de prix, en MAD');
  const estimation = (await estimations()).latest;
  expect([estimation.mandateRequestId, estimation.annonceId ?? null, estimation.scope, estimation.comparablesCount, estimation.median, estimation.rulesVersion])
    .toEqual([demande.id, null, 'DISTRICT', 3, 1_400_000, 1]);
  expect(estimation.low).toBeLessThan(estimation.median);
  expect(estimation.high).toBeGreaterThan(estimation.median);
  const nombre = (v: number) => new RegExp(new Intl.NumberFormat('fr-FR').format(v).replace(/\s/g, '\\s'));
  const chiffres = bloc.getByRole('list', { name: 'Fourchette de prix, en MAD' }).getByRole('listitem');
  await expect(chiffres).toHaveText([/Basse$/, /Médiane$/, /Haute$/]);
  await expect(chiffres.nth(0)).toContainText(nombre(estimation.low));
  await expect(chiffres.nth(1)).toContainText(nombre(estimation.median));
  await expect(chiffres.nth(2)).toContainText(nombre(estimation.high));
  await expect(bloc).toContainText(/Fiabilité (Bonne|Moyenne|Faible)/);
  await expect(bloc).toContainText('3 annonces comparables dans le quartier Centre · règles version 1');
  await expect(bloc).toContainText('Calculé sur des prix affichés, pas sur des prix de vente.');
  await expect(bloc).toContainText('Le propriétaire ne lit rien de cette estimation tant que vous n’avez pas envoyé votre proposition.');
  await expect(bloc).not.toContainText('Confrère');
  await sansViolationAxe(page, 'main');

  // 3. Rien n'est parti : le particulier ne lit ni montant ni proposition.
  const avant = await vuParLeParticulier();
  expect(avant).not.toContain(String(estimation.low));
  expect(avant).not.toContain(String(estimation.high));
  expect(avant).not.toContain('estimateFromCalculation');
  expect((await owner.get(`/api/v1/owner/mandate-requests/${demande.id}`)).proposals).toEqual([]);

  // 4. L'agent éteint : l'estimation faite reste lisible, on ne peut plus estimer. Puis rallumé.
  await agence.send('PUT', '/api/v1/agents/valuation', { enabled: false });
  await page.reload();
  await expect(bloc).toContainText('Estimation du bien est éteint pour votre agence. Les estimations déjà faites restent lisibles.');
  await expect(chiffres.nth(1)).toContainText(nombre(estimation.median));
  await expect(bloc.getByRole('button', { name: 'Estimer à nouveau' })).toHaveCount(0);
  await expect(bloc.getByRole('button', { name: 'Reprendre la fourchette' })).toBeVisible();
  expect((await agence.raw('POST', `/api/v1/marketplace/requests/${demande.id}/valuations`, {})).status()).toBe(409);
  await sansViolationAxe(page, 'main');
  await agence.send('PUT', '/api/v1/agents/valuation', { enabled: true });
  await page.reload();
  await expect(bloc.getByRole('button', { name: 'Estimer à nouveau' })).toBeVisible();
  expect((await estimations()).count).toBe(1);

  // 5. « Reprendre la fourchette » remplit les deux montants ; la proposition part avec la mention.
  const proposition = fiche.getByRole('form', { name: 'Votre proposition' });
  await bloc.getByRole('button', { name: 'Reprendre la fourchette' }).click();
  await expect(proposition.getByRole('spinbutton', { name: 'Estimation basse (MAD)' })).toHaveValue(String(estimation.low));
  await expect(proposition.getByRole('spinbutton', { name: 'Estimation haute (MAD)' })).toHaveValue(String(estimation.high));
  await expect(proposition.getByText('Fourchette reprise du calcul. Le propriétaire lira : « Calculé sur des prix affichés, pas sur des prix de vente. »')).toBeVisible();
  // Un montant changé : la mention ne partirait plus. Remis à la valeur du calcul, elle repart.
  await proposition.getByRole('spinbutton', { name: 'Estimation haute (MAD)' }).fill(String(estimation.high + 50_000));
  await expect(proposition.getByText('Montants modifiés : la proposition partira avec vos montants, sans la mention du calcul.')).toBeVisible();
  await proposition.getByRole('spinbutton', { name: 'Estimation haute (MAD)' }).fill(String(estimation.high));
  await expect(proposition.getByText(/^Fourchette reprise du calcul\./)).toBeVisible();

  // 6. À 390 px, le bloc et le formulaire tiennent dans l'écran.
  const bureau = page.viewportSize()!;
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(bloc).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(page, 'main');
  await page.setViewportSize(bureau);

  await proposition.getByRole('button', { name: 'Envoyer la proposition' }).click();
  await expect(fiche).toContainText('Le propriétaire compare les propositions');
  await expect(fiche).toContainText('Calculé sur des prix affichés, pas sur des prix de vente.');
  const envoyee = (await agence.get(`/api/v1/marketplace/requests/${demande.id}`)).myProposal;
  expect([envoyee.estimateMin, envoyee.estimateMax, envoyee.estimateFromCalculation]).toEqual([estimation.low, estimation.high, true]);
  await sansViolationAxe(page, 'main');

  // 7. Le particulier lit la fourchette et la mention ; rien d'autre de l'estimation ne lui parvient.
  const particulier = await (await browser.newContext()).newPage();
  await connecter(particulier, 'demo-owner-02');
  await particulier.goto(`/proprietaire/demandes/${demande.id}`);
  const recues = particulier.getByRole('region', { name: 'Propositions reçues' });
  await expect(recues).toContainText('Agence du Détroit');
  await expect(recues).toContainText(nombre(estimation.low));
  await expect(recues).toContainText(nombre(estimation.high));
  await expect(recues.getByText('Calculé sur des prix affichés, pas sur des prix de vente.', { exact: true })).toBeVisible();
  await expect(particulier.getByRole('main')).not.toContainText(/comparable|Fiabilité|Médiane|avis de valeur/i);
  const lue = (await owner.get(`/api/v1/owner/mandate-requests/${demande.id}`)).proposals;
  expect(lue).toHaveLength(1);
  expect([lue[0].estimateMin, lue[0].estimateMax, lue[0].estimateFromCalculation]).toEqual([estimation.low, estimation.high, true]);
  const apres = await vuParLeParticulier();
  for (const cache of ['comparables', 'reliability', 'pricePerM2', 'rulesVersion', 'valuationId', String(estimation.median), 'Confrère']) {
    expect(apres, cache).not.toContain(cache);
  }
  expect((await owner.raw('GET', `/api/v1/valuations/${estimation.id}`)).status()).toBe(403);
  expect((await owner.raw('GET', `/api/v1/valuations/${estimation.id}/pdf`)).status()).toBe(403);
  await sansViolationAxe(particulier, 'main');

  // 8. La fenêtre « Confier mon bien à cette agence » redit la mention sous la fourchette.
  await recues.getByRole('button', { name: 'Accepter' }).click();
  const confier = particulier.getByRole('dialog', { name: 'Confier mon bien à cette agence' });
  await expect(confier).toContainText(nombre(estimation.low));
  await expect(confier.getByText('Calculé sur des prix affichés, pas sur des prix de vente.', { exact: true })).toBeVisible();
  await sansViolationAxe(particulier);
  await confier.getByRole('button', { name: 'Annuler' }).click();
  await expect(confier).toBeHidden();

  // 9. À 390 px, la proposition et sa mention tiennent dans l'écran du particulier.
  await particulier.setViewportSize({ width: 390, height: 844 });
  await expect(recues.getByText('Calculé sur des prix affichés, pas sur des prix de vente.', { exact: true })).toBeVisible();
  expect(await particulier.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(particulier, 'main');

  // L'agent de l'agence de démo retrouve l'état qu'il avait avant le parcours.
  await agence.send('PUT', '/api/v1/agents/valuation', { enabled: !!agentAvant?.enabled });
});
