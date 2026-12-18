import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 24 — Annonces à vérifier : un prix de vente trop bas est signalé pendant la saisie et
 * bloque la publication ; l'annonce se corrige depuis « À vérifier », ou un manager la valide avec
 * une raison. Un loyer normal n'est jamais signalé.
 */
test('prix incohérent signalé, corrigé ou validé ; loyer normal accepté', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-VERIF');
  const api = apiPour(admin);
  const riad = { category: 'RIAD', type: 'SALE', city: 'Tanger', currency: 'MAD', price: 300_000, surface: 180 };

  // Une location au prix du marché : aucune alerte.
  const studio = await api.send<{ id: number }>('POST', '/api/v1/annonces', {
    title: `Studio meublé ${admin.orgId}`, category: 'STUDIO', type: 'RENT', city: 'Tanger', currency: 'MAD', price: 4500, surface: 38,
  });
  // Une vente gardée telle quelle : le manager la validera.
  const famille = await api.send<{ id: number }>('POST', '/api/v1/annonces', { ...riad, title: `Riad en famille ${admin.orgId}` });

  await connecter(page, admin);
  await page.goto('/pro/annonces/new');
  const bien = page.getByRole('region', { name: /^\d\. / });
  await bien.getByRole('combobox', { name: 'Type d’annonce' }).selectOption({ label: 'Vente' });
  await bien.getByRole('combobox', { name: 'Catégorie' }).selectOption({ label: 'Riad' });
  await bien.getByRole('textbox', { name: 'Titre de l’annonce' }).fill(`Riad à rénover ${admin.orgId}`);
  const suivant = () => page.getByRole('region', { name: /^\d\. / }).getByRole('button', { name: 'Suivant', exact: true }).click();
  await suivant();
  await bien.getByRole('spinbutton', { name: 'Prix (MAD)' }).fill('300000');
  await bien.getByRole('spinbutton', { name: 'Surface (m²)' }).fill('180');
  await bien.getByRole('textbox', { name: 'Ville' }).fill('Tanger');

  const verifications = page.getByRole('region', { name: 'Vérifications' });
  await expect(verifications).toContainText('60 sur 100');
  await expect(verifications).toContainText('Publication bloquée');
  for (let i = 0; i < 3; i++) await suivant();
  await expect(page.getByRole('button', { name: 'Enregistrer le brouillon' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Enregistrer et publier' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Enregistrer le brouillon' }).click();
  await expect(page.getByRole('heading', { level: 1, name: /Riad à rénover/ })).toBeVisible();
  const id = Number(page.url().match(/annonces\/(\d+)/)?.[1]);
  for (const n of [id, famille.id]) await expect.poll(async () => (await api.get(`/api/v1/annonces/${n}`)).toCheck).toBe(true);
  await expect.poll(async () => (await api.get(`/api/v1/annonces/${studio.id}`)).fraudStatut).toBe('SAIN');

  // La liste ne montre que les deux riads ; l'aperçu mène à la vérification.
  await page.goto('/pro/annonces');
  await page.getByRole('button', { name: /^À vérifier/ }).click();
  await expect(page.getByRole('list', { name: 'Liste des annonces' }).getByRole('listitem')).toHaveCount(2);
  await page.getByRole('button', { name: /Riad à rénover/ }).click();
  await page.getByRole('link', { name: 'Vérifier l’annonce' }).click();

  // Le prix corrigé fait baisser le score tout de suite.
  const fraude = page.getByRole('region', { name: 'Risque de fraude' });
  await expect(fraude).toContainText('60 sur 100');
  await sansViolationAxe(page, 'main');
  await fraude.getByRole('spinbutton', { name: 'Prix (MAD)' }).fill('2100000');
  await expect(fraude).toContainText('0 sur 100');
  await expect(fraude).toContainText('Aucune anomalie');
  await fraude.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(page.getByRole('heading', { name: '1 annonce à vérifier' })).toBeVisible();
  await expect.poll(async () => (await api.get(`/api/v1/annonces/${id}`)).fraudStatut).toBe('SAIN');

  // L'autre est juste : le manager donne sa raison.
  const valider = page.getByRole('region', { name: 'Ce n’est pas une erreur ?' });
  await expect(valider.getByRole('button', { name: 'Valider malgré tout' })).toBeDisabled();
  await valider.getByRole('textbox', { name: 'Raison (obligatoire)' }).fill('Vente entre proches, acte vu');
  await valider.getByRole('button', { name: 'Valider malgré tout' }).click();
  await expect(page.getByText('Rien à vérifier')).toBeVisible();
  expect((await api.get(`/api/v1/annonces/${famille.id}`)).toCheck).toBe(false);
  await sansViolationAxe(page, 'main');
});
