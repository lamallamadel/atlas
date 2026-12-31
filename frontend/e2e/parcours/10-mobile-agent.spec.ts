import { Page } from '@playwright/test';
import { choisir, connecter, expect, sansViolationAxe, test, etapeEnCours } from './support';

/**
 * Parcours 10 — Agent sur téléphone (390 px) : barre du bas → dossier → appel (lien tel: puis appel
 * noté) → statut → menu « Plus » (menu complet) → Agenda. Pas de défilement horizontal, axe à chaque écran.
 */
test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });

async function sansDefilementHorizontal(page: Page) {
  const largeur = await page.evaluate(() => document.documentElement.scrollWidth);
  expect(largeur, 'largeur de la page').toBeLessThanOrEqual(390);
}

test('agent mobile : dossier, appel, statut, menu Plus', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const lead = await api.nouveauLead('Parcours Mobile');

  await page.goto('/pro/dashboard');
  const barre = page.getByRole('navigation', { name: 'Navigation principale mobile' });
  await expect(barre).toBeVisible();
  // Menu complet fermé : ses liens ne sont ni visibles ni atteignables au clavier.
  const menu = page.getByRole('navigation', { name: 'Navigation principale', exact: true });
  await expect(menu).toBeHidden();

  await barre.getByRole('button', { name: 'Dossiers' }).tap();
  await expect(page).toHaveURL(/\/pro\/dossiers/);
  await page.getByRole('searchbox', { name: 'Nom ou téléphone' }).fill(lead.leadName);
  const cartes = page.getByRole('list', { name: 'Dossiers mobile' });
  await expect(cartes.getByRole('listitem')).toHaveCount(1);
  await sansViolationAxe(page, 'main');
  await cartes.getByRole('button', { name: lead.leadName, exact: true }).tap();
  await expect(page.getByRole('heading', { level: 1, name: lead.leadName })).toBeVisible();
  await sansDefilementHorizontal(page);

  const appels = page.getByRole('region', { name: 'Appels' });
  await expect(appels.getByRole('link', { name: `Appeler ${lead.leadPhone}` })).toHaveAttribute('href', `tel:${lead.leadPhone}`);
  await appels.getByRole('button', { name: 'Noter un appel' }).tap();
  const appel = page.getByRole('form', { name: "Noter l'appel" });
  await choisir(appel, 'Issue', 'Pas de réponse');
  await appel.getByRole('button', { name: "Enregistrer l'appel" }).tap();
  // Sur téléphone, « Suivi » montre une partie à la fois ; celle du client porte son rôle (SF-03 EX-CRM-053).
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Acquéreur' }).tap();
  await expect(page.getByRole('list', { name: 'Derniers appels' })).toContainText('Pas de réponse');

  const statut = page.getByRole('region', { name: 'Statut' });
  await statut.getByRole('button', { name: 'En qualification', exact: true }).tap();
  await expect(etapeEnCours(page)).toContainText('En qualification');
  await sansDefilementHorizontal(page);
  await sansViolationAxe(page, 'main');

  const enBase = await api.get(`/api/v1/dossiers/${lead.id}`);
  expect(enBase.statusCode).toBe('CRM_QUALIFYING');
  const calls = await api.get(`/api/v1/dossiers/${lead.id}/calls`);
  expect(calls[0]).toMatchObject({ outcome: 'NO_ANSWER' });

  // Menu « Plus » : le menu complet s'ouvre, mène à l'Agenda et se referme.
  await barre.getByRole('button', { name: 'Plus : ouvrir le menu complet' }).tap();
  await expect(menu).toBeVisible();
  await menu.getByRole('link', { name: 'Agenda' }).tap();
  await expect(page).toHaveURL(/\/pro\/calendar/);
  await expect(menu).toBeHidden();
  await sansDefilementHorizontal(page);
  await sansViolationAxe(page, 'main');
});
