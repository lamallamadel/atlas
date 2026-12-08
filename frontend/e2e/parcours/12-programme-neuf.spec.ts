import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 12 — Programme neuf : un manager crée un programme et ses lots, réserve un lot pour un
 * acheteur trouvé par son nom, confirme la vente ; une seconde réservation est annulée et le lot
 * redevient disponible. Les compteurs du programme suivent.
 */
test('manager : programme, lots, réservation confirmée puis réservation annulée', async ({ page, apiPour }) => {
  const manager = agenceNeuve('PARC-NEUF', ['MANAGER']);
  const api = apiPour(manager);
  const acheteur = await api.nouveauLead('Acheteur neuf');
  const second = await api.nouveauLead('Second acheteur');
  const nom = `Résidence ${Date.now().toString(36).toUpperCase()}`;

  await connecter(page, manager);
  await page.goto('/pro/dashboard');
  await page.getByRole('navigation').getByRole('link', { name: 'Programmes neufs' }).click();
  await page.getByRole('button', { name: 'Nouveau programme' }).click();
  const form = page.getByRole('form', { name: 'Nouveau programme' });
  await form.getByLabel('Nom du programme').fill(nom);
  await form.getByLabel('Ville').fill('Tanger');
  await form.getByRole('button', { name: 'Créer le programme' }).click();
  await page.getByRole('link', { name: nom }).click();

  for (const [numero, prix] of [['A1', '900000'], ['A2', '750000']]) {
    await page.getByRole('button', { name: 'Ajouter un lot' }).click();
    const lot = page.getByRole('form', { name: 'Nouveau lot' });
    await lot.getByLabel('Numéro du lot').fill(numero);
    await lot.getByLabel('Prix (MAD)').fill(prix);
    await lot.getByLabel('Surface (m²)').fill('80');
    await lot.getByRole('button', { name: 'Enregistrer le lot' }).click();
    await expect(page.getByRole('row', { name: new RegExp(`^${numero} `) })).toContainText('Disponible');
  }
  await expect(page.getByText('2 lots disponibles sur 2')).toBeVisible();

  // A1 réservé pour l'acheteur trouvé par son nom, puis vendu.
  await page.getByRole('row', { name: /^A1 / }).getByRole('button', { name: 'Réserver' }).click();
  const resa = page.getByRole('form', { name: 'Réserver le lot A1' });
  await resa.getByLabel('Dossier de l’acheteur (nom ou téléphone)').fill(acheteur.leadName);
  await resa.getByRole('button', { name: 'Chercher' }).click();
  await resa.getByRole('button', { name: new RegExp(acheteur.leadName) }).click();
  await resa.getByLabel('Acompte (MAD, facultatif)').fill('20000');
  await resa.getByRole('button', { name: 'Réserver le lot A1' }).click();
  const a1 = page.getByRole('row', { name: /^A1 / });
  await expect(a1).toContainText('Réservé');
  await expect(a1).toContainText(acheteur.leadName);
  await expect(page.getByText('1 lot disponible sur 2')).toBeVisible();
  await sansViolationAxe(page, 'main');
  await a1.getByRole('button', { name: 'Confirmer la vente' }).click();
  await expect(a1).toContainText('Vendu');

  // A2 réservé puis annulé : de nouveau disponible.
  await page.getByRole('row', { name: /^A2 / }).getByRole('button', { name: 'Réserver' }).click();
  const resa2 = page.getByRole('form', { name: 'Réserver le lot A2' });
  await resa2.getByLabel('Dossier de l’acheteur (nom ou téléphone)').fill(second.leadName);
  await resa2.getByRole('button', { name: 'Chercher' }).click();
  await resa2.getByRole('button', { name: new RegExp(second.leadName) }).click();
  await resa2.getByRole('button', { name: 'Réserver le lot A2' }).click();
  const a2 = page.getByRole('row', { name: /^A2 / });
  await expect(a2).toContainText('Réservé');
  await a2.getByRole('button', { name: 'Annuler la réservation' }).click();
  await a2.getByRole('button', { name: 'Oui, libérer le lot' }).click();
  await expect(a2).toContainText('Disponible');
  await sansViolationAxe(page, 'main');

  // Relecture par l'API.
  const programme = (await api.get('/api/v1/programs')).find((p: any) => p.name === nom);
  expect(programme).toMatchObject({ totalLots: 2, availableLots: 1 });
  const lots = await api.get(`/api/v1/programs/${programme.id}/lots`);
  expect(Object.fromEntries(lots.map((l: any) => [l.lotNumber, l.status]))).toEqual({ A1: 'SOLD', A2: 'AVAILABLE' });
  const lotA1 = lots.find((l: any) => l.lotNumber === 'A1');
  const [vente] = await api.get(`/api/v1/lots/${lotA1.id}/reservations`);
  expect(vente).toMatchObject({ dossierId: acheteur.id, status: 'CONFIRMED', depositAmount: 20000 });
});
