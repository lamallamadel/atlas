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

  await expect(page.getByRole('heading', { level: 1, name: 'Nouvelle annonce' })).toBeVisible();
  const etape = (nom: string) => page.getByRole('region', { name: nom });
  const suivant = () => page.getByRole('region', { name: /^\d\. / }).getByRole('button', { name: 'Suivant', exact: true }).click();

  // 1. Infos de base : sans titre, on n'avance pas.
  const infos = etape('1. Infos de base');
  await infos.getByRole('combobox', { name: 'Type d’annonce' }).selectOption({ label: 'Vente' });
  await infos.getByRole('combobox', { name: 'Catégorie' }).selectOption({ label: 'Appartement' });
  await suivant();
  await expect(infos).toContainText('Titre est requis');
  await infos.getByRole('textbox', { name: 'Titre de l’annonce' }).fill(titre);
  await sansViolationAxe(page, 'main');
  await suivant();

  // 2. Localisation.
  const lieu = etape('2. Localisation');
  await lieu.getByRole('spinbutton', { name: 'Prix (MAD)' }).fill('1150000');
  await lieu.getByRole('spinbutton', { name: 'Surface (m²)' }).fill('82');
  await lieu.getByRole('textbox', { name: 'Ville' }).fill('Tanger');
  await lieu.getByRole('textbox', { name: 'Quartier' }).fill('Malabata');
  await lieu.getByRole('textbox', { name: 'Adresse' }).fill('Route de Malabata, Tanger');
  await suivant();

  // 3. Caractéristiques.
  const details = etape('3. Caractéristiques');
  await details.getByRole('spinbutton', { name: 'Pièces' }).fill('3');
  await details.getByRole('spinbutton', { name: 'Chambres' }).fill('2');
  await details.getByRole('checkbox', { name: 'Ascenseur' }).check();
  await details.getByRole('checkbox', { name: 'Parking' }).check();
  await sansViolationAxe(page, 'main');
  await suivant();

  // 4. Photos : l'annonce existe alors en brouillon. Revenir en arrière garde la saisie.
  const [selecteur] = await Promise.all([
    page.waitForEvent('filechooser'),
    page.getByRole('button', { name: 'Importer des photos', exact: true }).click(),
  ]);
  await selecteur.setFiles(PHOTOS);
  await expect(page.getByRole('button', { name: 'Supprimer la photo' })).toHaveCount(3);
  await page.getByRole('button', { name: 'Localisation', exact: true }).click();
  await expect(lieu.getByRole('textbox', { name: 'Ville' })).toHaveValue('Tanger');
  await page.getByRole('button', { name: 'Photos', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Supprimer la photo' })).toHaveCount(3);
  await suivant();

  // 5. Le texte proposé ne cite que la fiche ; l'agent le reprend et le complète.
  const texte = page.getByRole('region', { name: '5. Description et publication' });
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
  await texte.getByRole('button', { name: 'Enregistrer et publier' }).click();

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
