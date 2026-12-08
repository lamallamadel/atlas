import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

const VISITE = 'https://my.matterport.com/show/?m=parcours14';

/**
 * Parcours 14 — Programme neuf en ligne : le manager ajoute la visite 3D et publie le programme ;
 * un acheteur, sans compte, voit la visite, simule son crédit et réserve un lot disponible ; le
 * manager retrouve la réservation « en ligne » et les statistiques du programme.
 */
test('programme publié : visite 3D, simulateur, réservation en ligne, statistiques', async ({ page, browser, apiPour }) => {
  const manager = agenceNeuve('PARC-ENLIGNE', ['MANAGER']);
  const api = apiPour(manager);
  const nom = `Résidence ${Date.now().toString(36).toUpperCase()}`;
  const programme = await api.send('POST', '/api/v1/programs', { name: nom, city: 'Tanger', location: 'Malabata' });
  for (const [lotNumber, price] of [['A1', 900000], ['A2', 750000]] as const) {
    await api.send('POST', `/api/v1/programs/${programme.id}/lots`, { lotNumber, type: 'APARTMENT', price, surface: 80 });
  }

  // Manager : présentation, visite 3D, publication.
  await connecter(page, manager);
  await page.goto(`/pro/programmes/${programme.id}`);
  await expect(page.getByText('Non publié')).toBeVisible();
  const presentation = page.getByRole('form', { name: 'Présentation publique' });
  await presentation.getByLabel('Description').fill('Appartements vue mer, livraison 2028.');
  await presentation.getByLabel('Lien de la visite 3D du programme').fill('http://exemple.ma/visite');
  await presentation.getByRole('button', { name: 'Enregistrer la présentation' }).click();
  await expect(presentation.getByRole('alert')).toContainText('hébergeur de visites 3D');
  await presentation.getByLabel('Lien de la visite 3D du programme').fill(VISITE);
  await presentation.getByRole('button', { name: 'Enregistrer la présentation' }).click();
  await expect(presentation.getByRole('alert')).toHaveCount(0);
  await page.getByRole('button', { name: 'Publier sur le portail' }).click();
  await expect(page.getByText('En ligne sur le portail')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Voir la page publique' })).toHaveAttribute('href', `/programmes/${programme.id}`);

  // Acheteur sans compte (autre contexte de navigation).
  const visiteur = await browser.newContext();
  const pub = await visiteur.newPage();
  await pub.route('https://my.matterport.com/**', (r) =>
    r.fulfill({ contentType: 'text/html', body: '<!doctype html><html lang="fr"><title>Visite</title><main><p>Visite 3D</p></main></html>' }));
  await pub.goto('/programmes');
  await pub.getByRole('link', { name: new RegExp(nom) }).click();
  await expect(pub.getByRole('heading', { level: 1 })).toHaveText(nom);
  await expect(pub.locator('iframe[title="Visite 3D du programme"]')).toHaveAttribute('src', VISITE);
  await expect(pub.getByRole('row', { name: /^A2 / })).toContainText('Disponible');

  await pub.getByRole('row', { name: /^A2 / }).getByRole('button', { name: 'Réserver le lot A2' }).click();
  await expect(pub.getByLabel('Prix du bien (MAD)')).toHaveValue('750000');
  await pub.getByLabel('Apport personnel (MAD)').fill('150000');
  await pub.getByLabel('Taux annuel (%)').fill('4,5');
  await pub.getByLabel('Durée (années)').fill('20');
  await expect(pub.getByText('Mensualité')).toBeVisible();
  await expect(pub.locator('dl')).toContainText(/3\s796 MAD/);
  await sansViolationAxe(pub, 'main');

  const form = pub.getByRole('form', { name: 'Réserver le lot A2' });
  const acheteur = `Acheteur en ligne ${Date.now().toString(36).toUpperCase()}`;
  await form.getByLabel('Votre nom', { exact: false }).fill(acheteur);
  await form.getByLabel('Téléphone', { exact: true }).fill('+2126' + String(Date.now()).slice(-8));
  await form.getByRole('checkbox').check();
  await form.getByRole('button', { name: 'Confirmer la réservation' }).click();
  await expect(pub.getByRole('status')).toContainText('Lot A2 réservé');
  await expect(pub.getByRole('row', { name: /^A2 / })).toContainText('Réservé');
  await sansViolationAxe(pub, 'main');
  await visiteur.close();

  // Manager : la réservation en ligne et les statistiques.
  await page.reload();
  const a2 = page.getByRole('row', { name: /^A2 / });
  await expect(a2).toContainText('Réservé en ligne');
  await expect(a2).toContainText(acheteur);
  const stats = page.locator('.prg-stats');
  await expect(stats.locator('div', { hasText: 'Réservations en ligne' }).locator('dd')).toHaveText('1');
  await expect(stats.locator('div', { hasText: 'Consultations de la page publique' }).locator('dd')).toHaveText('1');
  await sansViolationAxe(page, 'main');

  // Relecture par l'API.
  expect(await api.get(`/api/v1/programs/${programme.id}/stats`)).toMatchObject({ views: 1, onlineReservations: 1, pendingReservations: 1, lotsAvailable: 1 });
  const lots = await api.get(`/api/v1/programs/${programme.id}/lots`);
  const lotA2 = lots.find((l: any) => l.lotNumber === 'A2');
  const [resa] = await api.get(`/api/v1/lots/${lotA2.id}/reservations`);
  expect(resa).toMatchObject({ channel: 'ONLINE', status: 'PENDING' });
  const dossier = await api.get(`/api/v1/dossiers/${resa.dossierId}`);
  expect(dossier).toMatchObject({ leadName: acheteur, caseType: 'CRM_LEAD_BUY' });
});
