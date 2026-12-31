import { agenceNeuve, connecter, expect, test } from './support';

/**
 * Parcours 46 — Tableau des dossiers avec une colonne pleine : les cartes gardent leur taille et la
 * colonne défile. Elles se tassaient jusqu'à n'être plus qu'un trait.
 */
test('Kanban : une colonne pleine défile, ses cartes restent lisibles', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-KANBAN');
  const api = apiPour(admin);
  for (let i = 0; i < 14; i++) await api.nouveauLead(`Carte ${i}`, { leadPhone: `+2126000100${10 + i}` });

  await connecter(page, admin);
  await page.goto('/pro/dossiers');
  await page.getByRole('button', { name: 'Kanban' }).or(page.getByRole('radio', { name: 'Kanban' })).first().click();
  const colonne = page.getByLabel('Colonne Nouveau');
  const cartes = colonne.getByRole('article');
  await expect(cartes).toHaveCount(14);

  const hauteurs = await cartes.evaluateAll((l) => l.map((e) => [e.clientHeight, e.scrollHeight]));
  for (const [visible, contenu] of hauteurs) expect(visible, 'carte entière').toBeGreaterThanOrEqual(contenu);
  await cartes.last().scrollIntoViewIfNeeded();
  await expect(cartes.last()).toBeInViewport({ ratio: 0.9 });

  // Même chose avec un type choisi : les colonnes sont alors les étapes de ce type (SF-03 EX-CRM-052).
  await page.getByRole('group', { name: 'Type de dossier' }).getByRole('button', { name: /^Achat/ }).click();
  await expect(page).toHaveURL(/type=CRM_LEAD_BUY/);
  await expect(page.getByText('Étapes du type Achat, dans l’ordre de son workflow.')).toBeVisible();
  await expect(cartes).toHaveCount(14);
  const parType = await cartes.evaluateAll((l) => l.map((e) => [e.clientHeight, e.scrollHeight]));
  for (const [visible, contenu] of parType) expect(visible, 'carte entière, tableau par type').toBeGreaterThanOrEqual(contenu);
  await cartes.last().scrollIntoViewIfNeeded();
  await expect(cartes.last()).toBeInViewport({ ratio: 0.9 });
});
