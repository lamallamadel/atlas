import { expect, sansViolationAxe, test } from './support';

/**
 * Portail public et vitrine, sans connexion : aucune violation WCAG 2.1 A/AA, contraste compris,
 * en clair et en sombre. (Ancienne spec gardée lors du tri du lot T3 : les écrans connectés sont
 * couverts par les parcours 01–10.)
 */
const PAGES = [
  { name: 'accueil du portail', path: '/' },
  { name: 'recherche', path: '/recherche' },
  { name: 'vitrine pro', path: '/biz' },
  { name: 'contact', path: '/biz/contact' },
  { name: 'connexion', path: '/login' },
];

test.describe('Portail public — WCAG 2.1 AA @a11y', () => {
  for (const p of PAGES) {
    test(`${p.name} (${p.path}) sans violation`, async ({ page }) => {
      await page.goto(p.path);
      await page.waitForLoadState('networkidle');
      await sansViolationAxe(page);
    });
  }

  test('le lien « Passer au contenu » reste sur la page et donne le focus au contenu', async ({ page }) => {
    await page.goto('/recherche');
    await page.waitForLoadState('networkidle');
    await page.keyboard.press('Tab');
    const skip = page.getByRole('link', { name: 'Passer au contenu principal' });
    await expect(skip).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(page).toHaveURL(/\/recherche/);
    await expect(page.locator('#pub-main')).toBeFocused();
  });
});
