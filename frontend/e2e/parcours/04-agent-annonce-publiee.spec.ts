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

  // 1. Informations de base.
  const infos = page.getByRole('form', { name: '1. Informations de base' });
  await infos.getByRole('combobox', { name: 'Catégorie' }).selectOption({ label: 'Appartement' });
  await infos.getByRole('combobox', { name: "Type d'annonce" }).selectOption({ label: 'Vente' });
  await infos.getByRole('textbox', { name: "Titre de l'annonce" }).fill(titre);
  await infos.getByRole('textbox', { name: 'Description' }).fill(
    'Trois pièces lumineux à Malabata, vue mer, cuisine équipée, deux chambres, parking en sous-sol et ascenseur.');
  await infos.getByRole('button', { name: 'Suivant' }).click();

  // 2. Localisation et détails.
  const lieu = page.getByRole('form', { name: '2. Localisation et détails' });
  await lieu.getByRole('spinbutton', { name: 'Prix (MAD)' }).fill('1150000');
  await lieu.getByRole('spinbutton', { name: 'Surface (m²)' }).fill('82');
  await lieu.getByRole('textbox', { name: 'Ville' }).fill('Tanger');
  await lieu.getByRole('textbox', { name: 'Adresse' }).fill('Route de Malabata, Tanger');
  await lieu.getByRole('button', { name: 'Suivant' }).click();

  // 3. Caractéristiques déclarées : pièces et équipements.
  const carac = page.getByRole('form', { name: '3. Caractéristiques' });
  await carac.getByRole('spinbutton', { name: 'Pièces' }).fill('3');
  await carac.getByRole('checkbox', { name: 'Ascenseur' }).check();
  await carac.getByRole('checkbox', { name: 'Parking' }).check();
  await carac.getByRole('button', { name: 'Suivant' }).click();

  // 4. Photos et médias : les fichiers s'importent sur la fiche (ou depuis le brouillon enregistré) ;
  // l'annonce se crée depuis cette étape.
  await page.getByRole('form', { name: '4. Photos et médias' }).getByRole('button', { name: "Créer l'annonce" }).click();

  // La fiche s'ouvre, en brouillon : publication impossible sans les 3 photos.
  await expect(page.getByRole('heading', { level: 1, name: titre })).toBeVisible();
  const id = Number(page.url().match(/annonces\/(\d+)/)?.[1]);
  const publier = page.getByRole('button', { name: 'Publier', exact: true });
  await expect(publier).toBeDisabled();
  await expect(page.getByRole('main')).toContainText('Au moins 3 photos');

  const [selecteur] = await Promise.all([
    page.waitForEvent('filechooser'),
    page.getByRole('button', { name: 'Importer des photos', exact: true }).click(),
  ]);
  await selecteur.setFiles(PHOTOS);
  await expect(page.getByRole('main')).toContainText('3 photo(s) sur 3 demandées');

  await expect(publier).toBeEnabled();
  await publier.click();
  await expect(page.getByRole('main')).toContainText('En ligne');
  const annonce = await api.get(`/api/v1/annonces/${id}`);
  expect(annonce.status).toBe('PUBLISHED');
  expect(annonce.rooms).toBe(3);
  expect(annonce.features).toEqual(expect.arrayContaining(['ascenseur', 'parking']));

  // Acheteurs compatibles : le lead créé plus haut.
  await page.getByRole('button', { name: 'Actualiser' }).click();
  await expect(page.getByRole('main')).toContainText(acheteur.leadName);
  await sansViolationAxe(page, 'main');
});
