import { Locator } from '@playwright/test';
import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { choisir, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 9 — Agence en lecture seule (essai terminé, délai de grâce passé ; graine e2e V903) :
 * l'agent lit ses dossiers ; les boutons d'écriture sont annoncés indisponibles d'avance, avec la
 * raison et qui peut débloquer (pas de formulaire rempli pour rien) ; le serveur refuse quand même
 * une écriture qui passerait (402) ; l'admin est conduit à l'abonnement et peut le régler.
 */
const ORG = 'PARC-LECTURE';
const membre = (sub: string, roles: string[], name: string) =>
  ({ group: 'Parcours', label: name, sub, name, roles, orgId: ORG, email: `${sub}@parcours.test` }) as DemoAccount;
const plateforme = membre('parc-lecture-plateforme', ['SUPER_ADMIN', 'ADMIN'], 'Équipe Atlas');
const agent = membre('parc-lecture-agent', ['AGENT'], 'Agent Lecture');
const admin = membre('parc-lecture-admin', ['ADMIN'], 'Admin Lecture');

const RAISON_AGENT = 'Agence en lecture seule : rien ne peut être créé ni modifié. Prévenez l’administrateur de l’agence.';
const RAISON_ADMIN = 'Agence en lecture seule : réglez l’abonnement (Paramètres → Abonnement) pour créer ou modifier.';

/** Bouton d'écriture annoncé indisponible, raison en infobulle ; le clic n'ouvre rien. */
async function indisponible(bouton: Locator, raison: string) {
  await expect(bouton).toHaveAttribute('aria-disabled', 'true');
  await expect(bouton).toHaveAttribute('title', raison);
  // force : Playwright n'agit pas sur un élément aria-disabled ; on vérifie que le clic n'ouvre rien.
  await bouton.click({ force: true });
}

test('agence en lecture seule : on lit, chaque écriture est annoncée indisponible avec sa raison', async ({ page, browser, apiPour }) => {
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

  // 1. Statut : bouton indisponible, aucun dialogue, rien d'écrit.
  const statut = page.getByRole('region', { name: 'Statut' });
  await indisponible(statut.getByRole('button', { name: 'En qualification', exact: true }), RAISON_AGENT);
  await expect(page.getByRole('dialog')).toHaveCount(0);
  expect((await api.get(`/api/v1/dossiers/${dossier.id}`)).statusCode).toBe('CRM_NEW');

  // 2. Appel noté : le formulaire ne s'ouvre pas.
  await indisponible(page.getByRole('button', { name: 'Noter un appel' }), RAISON_AGENT);
  await expect(page.getByRole('form', { name: "Noter l'appel" })).toHaveCount(0);
  expect(await api.get(`/api/v1/dossiers/${dossier.id}/calls`)).toHaveLength(0);
  await sansViolationAxe(page, 'main');

  // 3. Nouveau dossier : pas de dialogue de création.
  await page.goto('/pro/dossiers');
  await expect(page.getByRole('main')).toContainText(nom);
  await indisponible(page.getByRole('button', { name: 'Nouveau dossier' }).first(), RAISON_AGENT);
  await expect(page.getByRole('dialog', { name: 'Créer un nouveau dossier' })).toHaveCount(0);

  // 4. Le serveur reste juge : une écriture envoyée quand même est refusée.
  const refus = await api.raw('POST', '/api/v1/dossiers', { leadName: `${nom} bis`, leadPhone: '+212600009999', caseType: 'CRM_LEAD_BUY' });
  expect(refus.status()).toBe(402);
  expect((await refus.json()).detail).toMatch(/^SUBSCRIPTION_READ_ONLY/);
  expect((await api.get(`/api/v1/dossiers?q=${encodeURIComponent(nom + ' bis')}`)).content).toHaveLength(0);

  // L'admin : la raison dit quoi faire, le bandeau mène à l'abonnement, qui reste modifiable.
  const adminPage = await (await browser.newContext()).newPage();
  await connecter(adminPage, admin);
  await adminPage.goto(`/pro/dossiers/${dossier.id}`);
  await indisponible(adminPage.getByRole('region', { name: 'Statut' }).getByRole('button', { name: 'En qualification', exact: true }), RAISON_ADMIN);
  await adminPage.getByRole('status').filter({ hasText: 'Agence en lecture seule' }).getByRole('link', { name: 'Choisir une offre' }).click();
  await expect(adminPage).toHaveURL(/\/pro\/parametres\/abonnement$/);
  const abonnement = adminPage.getByRole('region', { name: 'Abonnement' });
  await expect(abonnement.getByRole('button', { name: 'Recevoir la facture' })).toBeEnabled();
  await sansViolationAxe(adminPage, 'main');
});
