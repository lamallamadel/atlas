import * as path from 'path';
import { connecter, expect, sansViolationAxe, test } from './support';

const PHOTOS = ['salon.jpg', 'cuisine.jpg', 'chambre.jpg'].map(f => path.join(__dirname, 'fixtures', f));

/**
 * Parcours 4 — Agent : annonce créée → photos → publiée → acheteurs compatibles.
 * Un acheteur dont la recherche correspond au bien est créé d'abord ; il doit apparaître parmi
 * les acheteurs potentiels une fois l'annonce publiée.
 */
test('agent : de la nouvelle annonce aux acheteurs compatibles', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const titre = `Parcours Annonce ${Date.now().toString(36).toUpperCase()}`;
  const acheteur = await api.nouveauLead('Parcours Acheteur');
  await api.send('PUT', `/api/v1/dossiers/${acheteur.id}/search-criteria`, {
    transactionTypes: ['SALE'], categories: ['APARTMENT'], cities: ['Tanger'], budgetMax: 1_300_000, surfaceMin: 70,
  });

  await page.goto('/pro/annonces');
  await page.getByRole('button', { name: 'Nouvelle annonce' }).click();

  // 1. Les photos d'abord : l'annonce existe alors en brouillon.
  await expect(page.getByRole('heading', { level: 1, name: 'Nouvelle annonce' })).toBeVisible();
  const [selecteur] = await Promise.all([
    page.waitForEvent('filechooser'),
    page.getByRole('button', { name: 'Importer des photos', exact: true }).click(),
  ]);
  await selecteur.setFiles(PHOTOS);
  await expect(page.getByRole('button', { name: 'Supprimer la photo' })).toHaveCount(3);

  // 2. Le bien.
  const bien = page.getByRole('region', { name: '2. Le bien' });
  await bien.getByRole('combobox', { name: 'Type d’annonce' }).selectOption({ label: 'Vente' });
  await bien.getByRole('combobox', { name: 'Catégorie' }).selectOption({ label: 'Appartement' });
  await bien.getByRole('textbox', { name: 'Titre de l’annonce' }).fill(titre);
  await bien.getByRole('spinbutton', { name: 'Prix (MAD)' }).fill('1150000');
  await bien.getByRole('spinbutton', { name: 'Surface (m²)' }).fill('82');
  await bien.getByRole('textbox', { name: 'Ville' }).fill('Tanger');
  await bien.getByRole('textbox', { name: 'Quartier' }).fill('Malabata');
  await bien.getByRole('textbox', { name: 'Adresse' }).fill('Route de Malabata, Tanger');
  await bien.getByRole('spinbutton', { name: 'Pièces' }).fill('3');
  await bien.getByRole('spinbutton', { name: 'Chambres' }).fill('2');
  await bien.getByRole('checkbox', { name: 'Ascenseur' }).check();
  await bien.getByRole('checkbox', { name: 'Parking' }).check();

  // 3. Le texte proposé ne cite que la fiche ; l'agent le reprend et le complète.
  const texte = page.getByRole('region', { name: '3. Description' });
  await texte.getByRole('button', { name: 'Proposer un texte' }).click();
  await expect(texte).toContainText('Malabata');
  await texte.getByRole('button', { name: 'Utiliser ce texte' }).click();
  const description = texte.getByRole('textbox', { name: 'Description' });
  await expect(description).toHaveValue(/82 m².*Malabata.*3 pièces, 2 chambres.*ascenseur/s);
  await description.fill(`${await description.inputValue()} Vue mer depuis le séjour.`);

  // Vérifications en direct, puis enregistrement et publication.
  const verifications = page.getByRole('region', { name: 'Vérifications' });
  await expect(verifications).toContainText('0 sur 100');
  await sansViolationAxe(page, 'main');
  await verifications.getByRole('button', { name: 'Enregistrer et publier' }).click();

  // La fiche s'ouvre sur les acheteurs du bien.
  await expect(page.getByRole('heading', { level: 1, name: titre })).toBeVisible();
  await expect(page.getByRole('tab', { name: 'Acheteurs' })).toHaveAttribute('aria-selected', 'true');
  const id = Number(page.url().match(/annonces\/(\d+)/)?.[1]);
  const annonce = await api.get(`/api/v1/annonces/${id}`);
  expect(annonce.status).toBe('PUBLISHED');
  expect(annonce.rooms).toBe(3);
  expect(annonce.features).toEqual(expect.arrayContaining(['ascenseur', 'parking']));

  // Acheteurs compatibles : le lead créé plus haut.
  await page.getByRole('button', { name: 'Actualiser' }).click();
  await expect(page.getByRole('main')).toContainText(acheteur.leadName);
  await sansViolationAxe(page, 'main');

  // Les autres onglets de la fiche.
  for (const [onglet, contenu] of [['Le bien', 'Caractéristiques'], ['Photos et description', 'Description en cours'], ['Publication', 'Risque de fraude']] as const) {
    await page.getByRole('tab', { name: onglet }).click();
    await expect(page.getByRole('main')).toContainText(contenu);
    await sansViolationAxe(page, 'main');
  }

  // Dans la liste, l'annonce montre son aperçu ; les cartes sont au choix, et ce choix est retenu.
  await page.goto('/pro/annonces');
  await page.getByRole('searchbox').fill(titre);
  await expect(page.getByRole('status').filter({ hasText: '1 annonce' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Liste', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByRole('region', { name: 'Aperçu de l’annonce' })).toContainText(/acheteurs? à prévenir/);
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Cartes', exact: true }).click();
  await page.reload();
  await expect(page.getByRole('list', { name: 'Cartes des annonces' })).toBeVisible();
  await sansViolationAxe(page, 'main');
});
