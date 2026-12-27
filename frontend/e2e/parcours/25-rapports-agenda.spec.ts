import { expect, test } from '@playwright/test';
import * as fs from 'fs';
import { connecter, sansViolationAxe } from './support';

/**
 * Parcours 25 : le directeur lit ses rapports (en français, sans chiffre inventé), les exporte, ouvre les
 * dossiers d'une étape, puis filtre son agenda et le passe en liste.
 */
test('rapports puis agenda avec les données de démonstration', async ({ page }) => {
  await connecter(page, 'demo-detroit-directeur');
  await page.goto('/pro/reports');
  await page.getByRole('button', { name: '12 mois' }).click();
  const etapes = page.getByRole('table', { name: 'Dossiers par étape' });
  await expect(etapes.getByRole('row', { name: /En qualification/ })).toBeVisible();
  await expect(page.getByRole('main')).not.toContainText(/Revenue|Funnel|Performance|€/);
  await sansViolationAxe(page, 'main');

  const [csv] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Exporter en CSV' }).click()]);
  expect(fs.readFileSync(await csv.path(), 'utf8')).toContain('Dossiers gagnés;');
  const [pdf] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Exporter en PDF' }).click()]);
  expect(pdf.suggestedFilename()).toMatch(/^rapport-.*\.pdf$/);

  await etapes.getByRole('row', { name: /Gagné/ }).click();
  await expect(page).toHaveURL(/\/pro\/dossiers\?status=WON/);

  await page.goto('/pro/calendar');
  await expect(page.getByRole('button', { name: 'Semaine' })).toBeVisible();
  // Précédent/Suivant et Mois/Semaine/Jour/Planning se touchent sans se recouvrir.
  const ecarts = await page.locator('.fc-button-group').evaluateAll(groupes => groupes.flatMap(g => {
    const r = [...g.querySelectorAll('button')].map(b => b.getBoundingClientRect());
    return r.slice(1).map((b, i) => Math.abs(Math.round(b.left - r[i].right)));
  }));
  expect(ecarts).toEqual([0, 0, 0, 0]);
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Toute l’agence' }).click();
  await page.getByRole('button', { name: 'Liste', exact: true }).click();
  await page.getByRole('button', { name: 'Planifiés' }).click();
  const liste = page.locator('app-calendar-list-view');
  await expect(liste.getByText('Planifié', { exact: true }).first()).toBeVisible();
  await expect(liste.getByText('Terminé', { exact: true })).toHaveCount(0);
  await sansViolationAxe(page, 'main');
});
