import { agenceNeuve, connecter, creneauLibre, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 48 — Colonnes et aperçu par type dans la liste des dossiers (SF-03 EX-CRM-051,
 * CA-CRM-17) : chaque ligne dit ce que cherche un acquéreur ou un locataire, ou quel bien un
 * vendeur a confié, le montant qui compte pour ce type et la prochaine action, en retard ou non.
 * Avec un type choisi, les en-têtes parlent de ce type. Sur téléphone, la carte dit la même chose.
 */
test('liste des dossiers : colonnes, aperçu et carte selon le type', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-COLONNES');
  const api = apiPour(admin);

  const acquereur = await api.nouveauLead('Acquéreur', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600030001' });
  await api.send('PUT', `/api/v1/dossiers/${acquereur.id}/search-criteria`, {
    categories: ['APARTMENT'], cities: ['Tanger'], districts: ['Malabata'], budgetMax: 2_400_000, roomsMin: 3, surfaceMin: 90,
  });
  await api.send('POST', '/api/v1/tasks', { dossierId: acquereur.id, title: 'Rappeler le client', priority: 'HIGH', dueDate: '2020-03-04T00:00:00' });

  const locataire = await api.nouveauLead('Locataire', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600030002' });
  await api.send('PUT', `/api/v1/dossiers/${locataire.id}/search-criteria`, { categories: ['STUDIO'], cities: ['Tanger'], budgetMax: 8_000 });
  const { jour, heure } = await creneauLibre(api);
  const fin = `${String(Number(heure.slice(0, 2)) + 1).padStart(2, '0')}:00`;
  await api.send('POST', '/api/v1/appointments', {
    dossierId: locataire.id, startTime: `${jour}T${heure}:00`, endTime: `${jour}T${fin}:00`, status: 'SCHEDULED', location: 'Agence Malabata',
  });

  const villa = await api.annoncePubliee('Villa Cap Spartel', { category: 'HOUSE', address: 'Cap Spartel, Tanger', price: 4_800_000, surface: 310 });
  const vendeur = await api.nouveauLead('Vendeur', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600030003', annonceId: villa.id });
  const prospect = await api.nouveauLead('Prospect', { caseType: 'CRM_LEAD', leadPhone: '+212600030004' });

  // Ce que le serveur résume : c'est lui, et non l'écran, qui choisit le montant et la prochaine action.
  const ids = [acquereur.id, locataire.id, vendeur.id, prospect.id];
  const resumes: any[] = await api.get(`/api/v1/dossiers/summaries?ids=${ids.join(',')}`);
  expect(resumes.map(r => r.id)).toEqual(ids);
  expect(resumes.map(r => r.amount?.kind ?? null)).toEqual(['BUDGET_MAX', 'RENT_MAX', 'LISTED_PRICE', null]);
  expect(resumes.map(r => r.amount?.value ?? null)).toEqual([2_400_000, 8_000, 4_800_000, null]);
  expect(resumes.map(r => r.subject?.kind ?? null)).toEqual(['SEARCH', 'SEARCH', 'PROPERTY', null]);
  expect(resumes.map(r => r.next?.kind ?? null)).toEqual(['TASK', 'APPOINTMENT', null, null]);
  expect(resumes[0].next.late).toBe(true);
  expect(resumes[1].next.late).toBe(false);

  // Écran large : la liste a la place d'une colonne par information.
  await page.setViewportSize({ width: 1920, height: 1080 });
  await connecter(page, admin);
  await page.goto('/pro/dossiers');
  const types = page.getByRole('group', { name: 'Type de dossier' });
  const liste = page.getByRole('list', { name: 'Liste des dossiers' });
  const ligne = (nom: string) => liste.getByRole('listitem').filter({ hasText: nom });
  await expect(liste.getByRole('listitem')).toHaveCount(4);

  // 1. Tous types mêlés : chaque ligne dit son type, et chaque montant dit ce qu'il mesure.
  await expect(page.getByText('Recherche ou bien', { exact: true })).toBeVisible();
  await expect(ligne(acquereur.leadName)).toContainText('Achat');
  await expect(ligne(acquereur.leadName)).toContainText('Appartement · 3 pièces min. · 90 m² min.');
  await expect(ligne(acquereur.leadName)).toContainText('Malabata · Tanger');
  await expect(ligne(acquereur.leadName)).toContainText(/Budget maximum : 2\s400\s000 MAD/);
  await expect(ligne(acquereur.leadName)).toContainText('Rappeler le client');
  await expect(ligne(acquereur.leadName)).toContainText('En retard · 4 mars 2020');
  await expect(ligne(locataire.leadName)).toContainText('Studio');
  await expect(ligne(locataire.leadName)).toContainText(/Loyer maximum : 8\s000 MAD/);
  await expect(ligne(locataire.leadName).getByText('Loyer max., par mois', { exact: true })).toBeVisible();
  await expect(ligne(locataire.leadName)).toContainText('Rendez-vous · Agence Malabata');
  await expect(ligne(vendeur.leadName)).toContainText('Villa Cap Spartel');
  await expect(ligne(vendeur.leadName)).toContainText(/Prix affiché : 4\s800\s000 MAD/);
  await expect(ligne(vendeur.leadName)).toContainText('Aucune action prévue');
  await expect(ligne(prospect.leadName)).toContainText('Aucune action prévue');
  await expect(ligne(prospect.leadName)).not.toContainText('MAD');
  await sansViolationAxe(page, 'main');

  // 2. L'aperçu met en avant le chiffre clé du type et la prochaine action.
  await ligne(acquereur.leadName).getByRole('button').click();
  const apercu = page.getByRole('region', { name: 'Aperçu du dossier' });
  await expect(apercu).toContainText(/Budget maximum\s+2\s400\s000 MAD/);
  await expect(apercu).toContainText('Secteurs');
  await expect(apercu.getByRole('heading', { name: 'Prochaine action' })).toBeVisible();
  await expect(apercu).toContainText('Rappeler le client');
  await ligne(vendeur.leadName).getByRole('button').click();
  await expect(apercu).toContainText(/Prix affiché\s+4\s800\s000 MAD/);
  await expect(apercu).toContainText('Bien confié');
  await expect(apercu).toContainText('Villa Cap Spartel');
  await sansViolationAxe(page, 'main');

  // 3. Un type choisi : les en-têtes parlent de ce type, et la ligne ne répète plus son libellé.
  await types.getByRole('button', { name: 'Achat Acquéreurs 1', exact: true }).click();
  await expect(liste.getByRole('listitem')).toHaveCount(1);
  await expect(page.getByText('Recherche ou bien', { exact: true })).toHaveCount(0);
  await expect(page.getByText('Budget', { exact: true })).toBeVisible();
  await expect(ligne(acquereur.leadName).getByText(`n° ${acquereur.id}`, { exact: true })).toBeVisible();
  await types.getByRole('button', { name: 'Mandat de vente Vendeurs 1', exact: true }).click();
  await expect(liste.getByRole('listitem')).toHaveCount(1);
  await expect(page.getByText('Vendeur', { exact: true })).toBeVisible();
  await expect(page.getByText('Prix affiché', { exact: true }).first()).toBeVisible();
  await sansViolationAxe(page, 'main');

  // 4. À 1280 px, l'aperçu prend la place des colonnes : la ligne dit tout sans en-tête.
  await page.setViewportSize({ width: 1280, height: 900 });
  await expect(page.getByText('Vendeur', { exact: true })).toBeHidden();
  await expect(ligne(vendeur.leadName)).toContainText('Villa Cap Spartel');
  await expect(ligne(vendeur.leadName)).toContainText(/Prix affiché : 4\s800\s000 MAD/);
  await types.getByRole('button', { name: /^Tous les types/ }).click();
  await expect(liste.getByRole('listitem')).toHaveCount(4);
  await expect(ligne(acquereur.leadName)).toContainText('En retard · 4 mars 2020');
  await sansViolationAxe(page, 'main');

  // 5. Sur téléphone, la carte dit la même chose en toutes lettres.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/pro/dossiers');
  const cartes = page.getByRole('list', { name: 'Dossiers mobile' });
  const carte = (nom: string) => cartes.getByRole('listitem').filter({ hasText: nom });
  await expect(cartes.getByRole('listitem')).toHaveCount(4);
  await expect(carte(acquereur.leadName)).toContainText('Recherche');
  await expect(carte(acquereur.leadName)).toContainText('Appartement · 3 pièces min. · 90 m² min.');
  await expect(carte(acquereur.leadName)).toContainText(/Budget maximum\s*2\s400\s000 MAD/);
  await expect(carte(acquereur.leadName)).toContainText('Rappeler le client · En retard · 4 mars 2020');
  await expect(carte(vendeur.leadName)).toContainText('Bien confié');
  await expect(carte(vendeur.leadName)).toContainText(/Prix affiché\s*4\s800\s000 MAD/);
  await expect(carte(prospect.leadName)).toContainText('Aucune action prévue');
  await sansViolationAxe(page, 'main');
});

/**
 * Parcours 48 bis — Cartes du tableau (SF-03 EX-CRM-051 et 052) : dans le kanban, chaque carte dit
 * la même chose que la ligne de la liste : la recherche ou le bien confié, le chiffre clé du type et
 * la prochaine action, en retard ou non. Avec un type choisi, la carte ne répète plus son type.
 */
test('tableau des dossiers : chaque carte dit la recherche ou le bien, le chiffre clé et la prochaine action', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-CARTES');
  const api = apiPour(admin);

  const acquereur = await api.nouveauLead('Acquéreur', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600031001' });
  await api.send('PUT', `/api/v1/dossiers/${acquereur.id}/search-criteria`, {
    categories: ['APARTMENT'], cities: ['Tanger'], districts: ['Malabata'], budgetMax: 2_400_000, roomsMin: 3, surfaceMin: 90,
  });
  const tache = await api.send('POST', '/api/v1/tasks', { dossierId: acquereur.id, title: 'Rappeler le client', priority: 'HIGH', dueDate: '2020-03-04T00:00:00' });

  const locataire = await api.nouveauLead('Locataire', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600031002' });
  await api.send('PUT', `/api/v1/dossiers/${locataire.id}/search-criteria`, { categories: ['STUDIO'], cities: ['Tanger'], budgetMax: 8_000 });
  const { jour, heure } = await creneauLibre(api);
  const fin = `${String(Number(heure.slice(0, 2)) + 1).padStart(2, '0')}:00`;
  await api.send('POST', '/api/v1/appointments', {
    dossierId: locataire.id, startTime: `${jour}T${heure}:00`, endTime: `${jour}T${fin}:00`, status: 'SCHEDULED', location: 'Agence Malabata',
  });

  const villa = await api.annoncePubliee('Villa Cap Spartel', { category: 'HOUSE', address: 'Cap Spartel, Tanger', price: 4_800_000, surface: 310 });
  const vendeur = await api.nouveauLead('Vendeur', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600031003', annonceId: villa.id });
  const prospect = await api.nouveauLead('Prospect', { caseType: 'CRM_LEAD', leadPhone: '+212600031004' });

  // Ce que le serveur résume pour ces quatre dossiers : la carte l'écrit, elle ne le calcule pas.
  const ids = [acquereur.id, locataire.id, vendeur.id, prospect.id];
  const resumes: any[] = await api.get(`/api/v1/dossiers/summaries?ids=${ids.join(',')}`);
  expect(resumes.map(r => r.amount?.value ?? null)).toEqual([2_400_000, 8_000, 4_800_000, null]);
  expect(resumes.map(r => r.next?.kind ?? null)).toEqual(['TASK', 'APPOINTMENT', null, null]);
  expect(resumes[0].next.late).toBe(true);

  await connecter(page, admin);
  await page.goto('/pro/dossiers');
  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  const tableau = page.getByRole('region', { name: 'Tableau des dossiers' });
  const carte = (nom: string) => tableau.getByRole('article', { name: nom });
  await expect(tableau.getByRole('article')).toHaveCount(4);

  // 1. Tous types mêlés : la carte dit son type, sa recherche ou son bien, et ce que mesure le montant.
  await expect(carte(acquereur.leadName)).toContainText('Achat · Appartement · 3 pièces min. · 90 m² min.');
  await expect(carte(acquereur.leadName)).toContainText('Malabata · Tanger');
  await expect(carte(acquereur.leadName)).toContainText(/Budget maximum : 2\s400\s000 MAD/);
  await expect(carte(acquereur.leadName).getByText('Budget', { exact: true })).toBeVisible();
  await expect(carte(acquereur.leadName)).toContainText('Rappeler le client · En retard · 4 mars 2020');
  await expect(carte(locataire.leadName)).toContainText('Location · Studio');
  await expect(carte(locataire.leadName)).toContainText(/Loyer maximum : 8\s000 MAD/);
  await expect(carte(locataire.leadName).getByText('Loyer max., par mois', { exact: true })).toBeVisible();
  await expect(carte(locataire.leadName)).toContainText('Rendez-vous · Agence Malabata');
  await expect(carte(vendeur.leadName)).toContainText('Mandat de vente · Villa Cap Spartel');
  await expect(carte(vendeur.leadName)).toContainText(/Prix affiché : 4\s800\s000 MAD/);
  await expect(carte(vendeur.leadName)).toContainText('Aucune action prévue');
  await expect(carte(prospect.leadName)).toContainText('Prospect · Recherche à préciser');
  await expect(carte(prospect.leadName)).toContainText('Aucune action prévue');
  await expect(carte(prospect.leadName)).not.toContainText('MAD');
  await sansViolationAxe(page, 'main');

  // 2. Un type choisi : la carte ne répète ni le type, ni ce que mesure le montant.
  await page.getByRole('group', { name: 'Type de dossier' }).getByRole('button', { name: 'Achat Acquéreurs 1', exact: true }).click();
  await expect(tableau.getByRole('article')).toHaveCount(1);
  await expect(carte(acquereur.leadName)).toContainText('Appartement · 3 pièces min. · 90 m² min.');
  await expect(carte(acquereur.leadName)).not.toContainText('Achat');
  await expect(carte(acquereur.leadName)).toContainText(/Budget maximum : 2\s400\s000 MAD/);
  await expect(carte(acquereur.leadName).getByText('Budget', { exact: true })).toHaveCount(0);
  await expect(carte(acquereur.leadName)).toContainText('Rappeler le client · En retard · 4 mars 2020');
  await sansViolationAxe(page, 'main');

  // 3. La tâche faite, le tableau rechargé ne la montre plus : la prochaine action vient du serveur.
  await api.send('POST', `/api/v1/tasks/${tache.id}/complete`, {});
  expect((await api.get(`/api/v1/dossiers/summaries?ids=${acquereur.id}`))[0].next).toBeNull();
  await page.getByRole('group', { name: 'Type de dossier' }).getByRole('button', { name: /^Tous les types/ }).click();
  await expect(tableau.getByRole('article')).toHaveCount(4);
  await expect(carte(acquereur.leadName)).toContainText('Aucune action prévue');
  await expect(carte(acquereur.leadName)).not.toContainText('En retard');
});
