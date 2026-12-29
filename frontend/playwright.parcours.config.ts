import { defineConfig, devices } from '@playwright/test';

/**
 * Parcours métier (lot T3 de la stratégie de tests) : un parcours par rôle principal, de bout en
 * bout, avec les comptes de démo. Backend : profils `dev,e2e-h2-mock` (H2, jetons mock, données de
 * démo) ; frontend : `npm start`. Chaque parcours crée ses propres données, la suite se relance sans
 * réinitialiser la base.
 *
 *   npx playwright test -c playwright.parcours.config.ts
 */
export default defineConfig({
  testDir: './e2e/parcours',
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  // Pas de nouvel essai en local : un parcours instable doit se voir.
  retries: process.env.CI ? 1 : 0,
  timeout: 90_000,
  expect: { timeout: 10_000 },
  reporter: process.env.CI
    ? [['github'], ['html', { outputFolder: 'test-results/parcours-report', open: 'never' }], ['junit', { outputFile: 'test-results/parcours-junit.xml' }], ['list']]
    : [['list']],
  use: {
    baseURL: process.env.PLAYWRIGHT_BASE_URL || 'http://localhost:4200',
    locale: 'fr-FR',
    // Le Maroc est à UTC+0 depuis le 2026-09-20, mais les navigateurs de test le croient encore à
    // UTC+1 : entre 23 h et minuit, ils seraient déjà au lendemain du serveur. Abidjan est à UTC+0.
    timezoneId: 'Africa/Abidjan',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    actionTimeout: 10_000,
    navigationTimeout: 30_000,
  },
  outputDir: 'test-results/parcours',
  projects: [
    // PW_CHROMIUM_PATH : un Chrome déjà installé (poste sans téléchargement des navigateurs).
    { name: 'chromium', use: { ...devices['Desktop Chrome'], launchOptions: process.env.PW_CHROMIUM_PATH ? { executablePath: process.env.PW_CHROMIUM_PATH } : {} } },
    { name: 'firefox', testIgnore: /10-mobile-agent/ /* isMobile n'existe pas sous Firefox */, use: { ...devices['Desktop Firefox'] } },
    { name: 'webkit', use: { ...devices['Desktop Safari'] } },
  ],
});
