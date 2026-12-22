import { agenceNeuve, choisir, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 30 — Administrateur d'une agence neuve : suggestion au Tab d'Atlas IA, sans IA (aucun
 * modèle). Sur l'accueil, « Résume le d » est complété en « Résume le dossier de » par Tab ; dans
 * le panneau, le début du nom d'un client de l'agence est complété. Sur la page Compétences,
 * l'administrateur coupe la suggestion : plus rien n'est proposé.
 */
test('administrateur : suggestion au Tab sans IA, puis coupée', async ({ page, apiPour }) => {
  const admin = await connecter(page, agenceNeuve('PARC-TAB'));
  const api = apiPour(admin);
  const client = await api.nouveauLead('Zineb Tazi');

  await page.goto('/pro/assistant');
  const question = page.getByRole('textbox', { name: 'Votre question à Atlas IA' });
  await question.pressSequentially('Résume le d', { delay: 20 });
  await expect(question).toHaveAccessibleDescription(/Suggestion : Résume le dossier de\b.*Tab pour l’ajouter/);
  await sansViolationAxe(page, 'main');
  await question.press('Tab');
  await expect(question).toHaveValue('Résume le dossier de ');
  await expect(question).toBeFocused();

  // Dans le panneau : le nom du client de l'agence.
  await page.goto('/pro/dashboard');
  await page.getByRole('button', { name: /Demander à Atlas/ }).click();
  const panneau = page.getByRole('dialog', { name: 'Atlas IA' });
  await expect(panneau).toBeVisible();
  const saisie = panneau.getByRole('combobox', { name: 'Votre question' });
  await saisie.pressSequentially('Prépare une relance WhatsApp pour Zin', { delay: 20 });
  await expect(saisie).toHaveAccessibleDescription(new RegExp(`Suggestion : Prépare une relance WhatsApp pour ${client.leadName}\\.`));
  await saisie.press('Tab');
  await expect(saisie).toHaveValue(`Prépare une relance WhatsApp pour ${client.leadName}`);
  await sansViolationAxe(page, '[role="dialog"]');
  await panneau.getByRole('button', { name: 'Fermer l’assistant' }).click();

  // L'administrateur coupe la suggestion.
  await page.goto('/pro/assistant/competences');
  await choisir(page, 'Suggestion au Tab', 'Coupée', false);
  await expect.poll(async () => (await api.get('/api/v1/assistant/settings')).suggestions).toBe('COUPEE');
  await sansViolationAxe(page, 'main');

  await page.goto('/pro/assistant');
  await question.pressSequentially('Résume le d', { delay: 20 });
  await page.waitForTimeout(800);
  await expect(question).not.toHaveAttribute('aria-describedby');
  await question.press('Tab');
  await expect(question).toHaveValue('Résume le d');
});
