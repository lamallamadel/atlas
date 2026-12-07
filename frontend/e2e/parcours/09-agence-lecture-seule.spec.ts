import { Page } from '@playwright/test';
import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { choisir, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 9 — Agence en lecture seule (essai terminé, délai de grâce passé ; graine e2e V903) :
 * l'agent lit ses dossiers ; chaque écriture tentée donne UN avis qui dit pourquoi et qui peut
 * débloquer, et rien n'est écrit ; l'admin, lui, est conduit à l'abonnement et peut le régler.
 */
const ORG = 'PARC-LECTURE';
const membre = (sub: string, roles: string[], name: string) =>
  ({ group: 'Parcours', label: name, sub, name, roles, orgId: ORG, email: `${sub}@parcours.test` }) as DemoAccount;
const plateforme = membre('parc-lecture-plateforme', ['SUPER_ADMIN', 'ADMIN'], 'Équipe Atlas');
const agent = membre('parc-lecture-agent', ['AGENT'], 'Agent Lecture');
const admin = membre('parc-lecture-admin', ['ADMIN'], 'Admin Lecture');

const AVIS_AGENT = 'Agence en lecture seule : vos données restent visibles, mais rien ne peut être créé ni modifié. L’administrateur de l’agence doit régler l’abonnement.';

/** Un seul avis à l'écran pour l'action refusée (pas de seconde erreur propre à l'écran). */
async function unSeulAvis(page: Page, texte: string) {
  const avis = page.getByText(texte, { exact: true }).filter({ visible: true });
  await expect(avis).toHaveCount(1);
  await expect(page.getByText(/impossible|réessayez/i).filter({ visible: true })).toHaveCount(0);
}

test('agence en lecture seule : on lit, chaque écriture est refusée avec sa raison', async ({ page, browser, apiPour }) => {
  // Préparation : la plateforme (non soumise à l'abonnement) crée un dossier dans l'agence.
  const atlas = apiPour(plateforme);
  const nom = `Lecture ${Date.now()}`;
  const dossier = await atlas.send('POST', '/api/v1/dossiers', { leadName: nom, leadPhone: '+212600001234', caseType: 'CRM_LEAD_BUY' });
  const api = apiPour(agent);
  expect((await api.get('/api/v1/billing/status')).state).toBe('READ_ONLY');

  await connecter(page, agent);
  await page.goto(`/pro/dossiers/${dossier.id}`);
  await expect(page.getByRole('heading', { level: 1, name: nom })).toBeVisible();
  await expect(page.getByRole('status').filter({ hasText: 'Agence en lecture seule' })).toBeVisible();

  // 1. Statut
  const statut = page.getByRole('region', { name: 'Statut' });
  await statut.getByRole('button', { name: 'En qualification' }).click();
  await unSeulAvis(page, AVIS_AGENT);
  await expect(page.getByRole('button', { name: 'Voir l’abonnement' })).toHaveCount(0);
  expect((await api.get(`/api/v1/dossiers/${dossier.id}`)).statusCode).toBe('CRM_NEW');

  // 2. Appel noté
  await page.getByRole('button', { name: 'Noter un appel' }).click();
  const appel = page.getByRole('form', { name: "Noter l'appel" });
  await choisir(appel, 'Issue', 'Joint');
  await appel.getByRole('button', { name: "Enregistrer l'appel" }).click();
  await unSeulAvis(page, AVIS_AGENT);
  expect(await api.get(`/api/v1/dossiers/${dossier.id}/calls`)).toHaveLength(0);
  await sansViolationAxe(page, 'main');

  // 3. Nouveau dossier
  await page.goto('/pro/dossiers');
  await expect(page.getByRole('main')).toContainText(nom);
  await page.getByRole('button', { name: 'Nouveau dossier' }).click();
  const creation = page.getByRole('dialog', { name: 'Créer un nouveau dossier' });
  await creation.getByRole('textbox', { name: 'Nom complet' }).fill(`${nom} bis`);
  await creation.getByRole('textbox', { name: 'Téléphone' }).fill('0661' + String(Date.now()).slice(-6));
  await creation.getByRole('button', { name: 'Créer le dossier' }).click();
  await unSeulAvis(page, AVIS_AGENT);
  expect((await api.get(`/api/v1/dossiers?q=${encodeURIComponent(nom + ' bis')}`)).content).toHaveLength(0);

  // L'admin : l'avis mène à l'abonnement, qui reste modifiable.
  const adminPage = await (await browser.newContext()).newPage();
  await connecter(adminPage, admin);
  await adminPage.goto(`/pro/dossiers/${dossier.id}`);
  await adminPage.getByRole('region', { name: 'Statut' }).getByRole('button', { name: 'En qualification' }).click();
  await adminPage.getByRole('button', { name: 'Voir l’abonnement' }).click();
  await expect(adminPage).toHaveURL(/\/pro\/parametres\/abonnement$/);
  const abonnement = adminPage.getByRole('region', { name: 'Abonnement' });
  await expect(abonnement.getByRole('button', { name: 'Recevoir la facture' })).toBeEnabled();
  await sansViolationAxe(adminPage, 'main');
});
