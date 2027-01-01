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
  await expect(agencePage.getByRole('tab', { name: 'Bourse' })).toBeVisible();
  // Le lien de l'alerte reçue par l'agence ouvre la bourse sur cette demande.
  const demandeId = (await owner.get('/api/v1/owner/mandate-requests')).find((d: any) => d.propertyId === bien.id).id;
  await agencePage.goto(`/pro/mandats/demandes/${demandeId}`);
  await expect(agencePage).toHaveURL(new RegExp(`/pro/mandats\\?demande=${demandeId}$`));
  const fiche = agencePage.getByRole('region', { name: 'Demande choisie' });
  await expect(fiche.getByRole('heading', { level: 2, name: 'Appartement à vendre' })).toBeVisible();
  await expect(fiche).toContainText('Malabata, Tanger · 95 m² · 4 pièces');
  await expect(fiche).not.toContainText('12 rue des Oliviers');
  const proposition = fiche.getByRole('form', { name: 'Votre proposition' });
  await proposition.getByRole('combobox', { name: 'Mandat' }).selectOption({ label: 'Exclusif' });
  await proposition.getByRole('spinbutton', { name: 'Estimation basse (MAD)' }).fill('1350000');
  await proposition.getByRole('spinbutton', { name: 'Estimation haute (MAD)' }).fill('1450000');
  await proposition.getByRole('textbox', { name: 'Message au propriétaire' }).fill('Nous vendons à Malabata depuis dix ans.');
  await sansViolationAxe(agencePage, 'main');
  await proposition.getByRole('button', { name: 'Envoyer la proposition' }).click();
  await expect(fiche).toContainText('Le propriétaire compare les propositions');
  await fiche.getByRole('link', { name: 'Écrire au propriétaire' }).click();
  const echanges = agencePage.getByRole('region', { name: 'Échanges avec le propriétaire' });
  await echanges.getByRole('textbox', { name: 'Écrire au propriétaire' }).fill('Nous pouvons visiter samedi. Mon numéro : 0661223344.');
  await echanges.getByRole('button', { name: 'Envoyer' }).click();
  await expect(echanges).toContainText('Nous pouvons visiter samedi.');
  await expect(echanges).not.toContainText('0661223344');
  await sansViolationAxe(agencePage, 'main');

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

  // Le mandat : coordonnées données à l'agence, signature déclarée, puis une offre transmise.
  await agencePage.goto('/pro/mandats');
  await agencePage.getByRole('tab', { name: 'Mandats' }).click();
  await agencePage.goto(`/pro/mandats?onglet=mandats&mandat=${mandat.id}`);
  const suivi = agencePage.getByRole('region', { name: 'Mandat choisi' });
  await expect(suivi).toContainText('12 rue des Oliviers, Malabata, Tanger');
  await suivi.getByRole('button', { name: 'Déclarer le mandat signé' }).click();
  await expect(suivi.getByRole('heading', { name: 'Offres transmises' })).toBeVisible();
  const offre = suivi.getByRole('form', { name: 'Transmettre une offre' });
  await offre.getByRole('spinbutton', { name: 'Montant (MAD)' }).fill('1380000');
  await offre.getByRole('textbox', { name: 'Acquéreur' }).fill('Couple, prêt accordé');
  await offre.getByRole('button', { name: 'Transmettre au propriétaire' }).click();
  await expect(suivi).toContainText('Offre en attente de réponse');
  const offres = await agence.get(`/api/v1/marketplace/mandates/${mandat.id}/offers`);
  expect(offres).toHaveLength(1);
  expect(offres[0]).toMatchObject({ amount: 1380000, status: 'OFFER_PENDING' });
  await sansViolationAxe(agencePage, 'main');
  await sansViolationAxe(page, 'main');

  // La fiche du dossier de mandat montre le bien confié, le mandat et sa diffusion (SF-03 EX-CRM-055).
  await agencePage.goto(`/pro/dossiers/${cote.dossierId}`);
  await expect(agencePage.getByRole('heading', { level: 1, name: /^Mandat de vente / })).toBeVisible();
  await expect(agencePage.getByRole('tab', { name: 'Mandat et documents' })).toBeVisible();
  const confie = agencePage.getByRole('region', { name: 'Bien confié' });
  await expect(confie).toContainText(titre);
  await expect(confie).toContainText('95 m² · 4 pièces');
  await expect(confie).toContainText('12 rue des Oliviers');
  const fait = agencePage.getByRole('region', { name: 'Mandat', exact: true });
  await expect(fait).toContainText('Mandat exclusif');
  await expect(fait).toContainText('3 mois');
  await expect(fait).toContainText('2,5 %');
  await expect(fait).toContainText('Actif');
  const diffusion = agencePage.getByRole('region', { name: 'Diffusion' });
  await expect(diffusion).toContainText('Aucune annonce pour ce bien');
  await expect(diffusion.getByRole('definition')).toHaveText(['0', '1']);
  // Sans annonce en ligne, la carte des clients dit quoi faire au lieu de rester vide (CA-CRM-20).
  await expect(agencePage.getByRole('region', { name: 'Acquéreurs pour ce bien' })).toContainText('Publiez d’abord l’annonce');
  // Prix et positionnement (SF-03 EX-CRM-070 à 072) : le prix demandé, le net vendeur sur les honoraires
  // du mandat, et l'estimation de la proposition que le propriétaire a acceptée.
  const prix = agencePage.getByRole('region', { name: 'Prix et positionnement' });
  await expect(prix).toContainText(/Prix demandé\s*1\s400\s000 MAD/);
  await expect(prix).toContainText(/Net vendeur\s*1\s365\s000 MAD/);
  await expect(prix).toContainText(/Après 35\s000 MAD d’honoraires à sa charge, hors impôts et frais de notaire\./);
  await expect(prix).toContainText(/Estimation de l’agence\s*1\s350\s000 MAD à 1\s450\s000 MAD/);
  await expect(prix).toContainText('Celle de la proposition que le propriétaire a acceptée.');
  await expect(prix.getByRole('progressbar', { name: 'Prix demandé sur l’estimation haute : 96,6 %' })).toBeVisible();
  // L'agence revoit son estimation dans le dossier : le propriétaire ne la lit nulle part (R-CRM-21).
  await agence.send('PUT', `/api/v1/dossiers/${cote.dossierId}/mandate-terms`, { estimateLow: 1_287_000, estimateHigh: 1_393_000 });
  expect((await agence.get(`/api/v1/dossiers/${cote.dossierId}/mandate-terms`)).pricing).toMatchObject({ estimateSource: 'DOSSIER', position: 'ABOVE' });
  const vuParLeProprietaire = JSON.stringify([
    await owner.get('/api/v1/owner/mandates'), await owner.get(`/api/v1/owner/mandates/${mandat.id}`),
    await owner.get(`/api/v1/owner/mandate-requests/${demandeId}`), await owner.get(`/api/v1/owner/properties/${bien.id}`),
  ]);
  expect(vuParLeProprietaire).not.toMatch(/1287000|1393000/);
  const feuille = await agence.get(`/api/v1/dossiers/${cote.dossierId}/mandate-sheet`);
  expect(feuille).toMatchObject({ offers: 1, matchAnnonceId: null, mandate: { origin: 'ATLAS', mandateType: 'EXCLUSIVE' } });
  await sansViolationAxe(agencePage, 'main');
});
