import { codeOtp, connecter, expect, sansViolationAxe, tailleJournal, test } from './support';

/**
 * Parcours 6 — Propriétaire : demande de mandat → proposition d'une agence vérifiée → acceptation
 * par code → mandat, et le dossier côté agence.
 */
test('propriétaire : demande de mandat, proposition, acceptation, mandat', async ({ page, browser, apiPour }) => {
  const owner = apiPour('demo-owner-02');
  const titre = `Parcours Mandat ${Date.now().toString(36).toUpperCase()}`;
  const bien = await owner.send('POST', '/api/v1/owner/properties', {
    title: titre, propertyType: 'Appartement', transactionType: 'SALE', city: 'Tanger', district: 'Malabata',
    address: '12 rue des Oliviers', surface: 95, rooms: 4, expectedPrice: 1_400_000,
    description: 'Appartement familial de quatre pièces, lumineux, proche des écoles et du tramway.',
  });
  await connecter(page, 'demo-owner-02');
  await page.goto(`/proprietaire/biens/${bien.id}`);
  await page.getByRole('button', { name: 'Demander des propositions' }).click();
  const demande = page.getByRole('dialog', { name: 'Confier mon bien à un agent' });
  await demande.getByRole('textbox', { name: 'Message aux agences' }).fill('Vente sous trois mois, visites le samedi.');
  await demande.getByRole('button', { name: 'Envoyer la demande' }).click();
  await expect(demande).toBeHidden();

  const agencePage = await (await browser.newContext()).newPage();
  await connecter(agencePage, 'demo-detroit-directeur');
  await agencePage.goto('/pro/mandats');
  const ligne = agencePage.getByRole('row', { name: /Malabata, Tanger Vente · Appartement · 95 m²/ });
  await ligne.first().click();
  await expect(agencePage.getByRole('heading', { level: 1, name: 'Vente à Malabata' })).toBeVisible();
  await expect(agencePage.getByRole('main')).toContainText('Appartement, 95 m², 4 pièces');
  const proposition = agencePage.getByRole('complementary').filter({ has: agencePage.getByRole('heading', { name: 'Faire une proposition' }) });
  await proposition.getByRole('combobox', { name: 'Mandat' }).selectOption({ label: 'Mandat exclusif' });
  await proposition.getByRole('spinbutton', { name: 'Estimation basse (MAD)' }).fill('1350000');
  await proposition.getByRole('spinbutton', { name: 'Estimation haute (MAD)' }).fill('1450000');
  await proposition.getByRole('textbox', { name: 'Message au propriétaire' }).fill('Nous vendons à Malabata depuis dix ans.');
  await proposition.getByRole('button', { name: 'Envoyer la proposition' }).click();
  await expect(agencePage.getByRole('heading', { level: 2, name: 'Votre proposition' })).toBeVisible();

  await page.getByRole('button', { name: 'Voir la demande' }).click();
  const recues = page.getByRole('region', { name: 'Propositions reçues' });
  await expect(recues).toContainText('Agence du Détroit');
  await expect(recues).toContainText('Mandat exclusif, 3 mois');
  await expect(recues).toContainText('2,5 %');
  await recues.getByRole('button', { name: 'Accepter' }).click();
  const confier = page.getByRole('dialog', { name: 'Confier mon bien à cette agence' });
  await expect(confier).toContainText('Mandat exclusif · 3 mois');
  const marque = tailleJournal();
  await confier.getByRole('button', { name: 'Recevoir le code' }).click();
  const code = await codeOtp(marque);
  await confier.getByRole('textbox', { name: 'Code reçu par SMS' }).fill(code);
  await confier.getByRole('button', { name: 'Confirmer' }).click();
  await expect(confier).toBeHidden();

  // Mandat en place des deux côtés, et le dossier de l'agence avec les coordonnées du propriétaire.
  const mandats = await owner.get('/api/v1/owner/mandates');
  const mandat = mandats.find((m: any) => m.propertyId === bien.id);
  expect(mandat).toBeTruthy();
  expect(mandat.mandateType).toBe('EXCLUSIVE');
  await expect(page.getByRole('main')).toContainText('Agence du Détroit');

  const agence = apiPour('demo-detroit-directeur');
  const cote = await agence.get(`/api/v1/marketplace/mandates/${mandat.id}`);
  expect(cote.dossierId).toBeTruthy();
  const dossier = await agence.get(`/api/v1/dossiers/${cote.dossierId}`);
  expect(dossier.caseType).toBe('CRM_MANDATE_SALE');
  expect(dossier.leadPhone).toBeTruthy();

  await agencePage.goto('/pro/mandats');
  await agencePage.getByRole('tab', { name: 'Mandats' }).click();
  await expect(agencePage.getByRole('main')).toContainText('Malabata');
  await sansViolationAxe(agencePage, 'main');
  await sansViolationAxe(page, 'main');
});
