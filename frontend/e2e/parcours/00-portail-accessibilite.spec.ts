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

  // L'en-tête débordait de 1024 à 1440 px (« Demander une démo » et la langue hors de l'écran).
  for (const width of [1024, 1240, 1280, 1440]) {
    test(`l’en-tête tient dans l’écran à ${width} px`, async ({ page }) => {
      await page.setViewportSize({ width, height: 800 });
      for (const path of ['/', '/biz', '/biz/mentions-legales']) {
        await page.goto(path);
        await page.waitForLoadState('networkidle');
        const debordent = await page.getByRole('banner').evaluate(header => {
          const largeur = document.documentElement.clientWidth;
          return Array.from(header.querySelectorAll<HTMLElement>('a, button'))
            .filter(e => e.offsetParent !== null && e.getBoundingClientRect().right > largeur)
            .map(e => e.getAttribute('aria-label') || e.textContent?.trim());
        });
        expect(debordent, path).toEqual([]);
      }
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
