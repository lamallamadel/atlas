import { Page } from '@playwright/test';
import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { Api, compte, connecter, expect, test } from './support';

/**
 * Parcours 43 — Revue par rôle de SF-04 « Demandes de démo ». Les demandes de démo envoyées par la
 * vitrine sont les prospects de l'équipe Atlas. Règles vérifiées, compte par compte :
 *
 *  1. une agence cliente ne peut pas se créer de « demande de démo » ;
 *  2. aucun compte d'agence (directeur, manager, agent, comptable) ne voit le menu
 *     « Demandes de démo », ni de demande de démo sur la page /pro/b2b-demo, ni par l'API ;
 *  3. l'équipe Atlas (super-admin des comptes démo) reçoit la demande envoyée par la vitrine :
 *     elle la lit par l'API, voit le menu et la retrouve sur la page.
 *
 * Même configuration que le mode démo local (profils `dev,e2e-h2-mock`, réglages par défaut).
 * Les vérifications sont « souples » : le parcours va jusqu'au bout et liste chaque règle non
 * tenue. Une capture du menu est jointe pour chaque compte.
 */

const B2B = 'CRM_LEAD_B2B_DEMO';
const MENU = /^Demandes de démo/;
/** Fenêtre haute : le menu latéral tient en entier sur les captures. */
const VUE_MENU_ENTIER = { width: 1280, height: 2400 };

/** Comptable de l'Agence du Détroit : pas de compte démo, même agence, rôle seul. */
const comptableDetroit = {
  ...compte('demo-detroit-directeur'), label: 'Comptable', sub: 'demo-detroit-comptable', name: 'Comptable Détroit',
  roles: ['ACCOUNTANT'], email: undefined,
} as DemoAccount;

const AGENCE: { nom: string; compte: DemoAccount }[] = [
  { nom: 'directeur-agence', compte: compte('demo-detroit-directeur') },
  { nom: 'manager-agence', compte: compte('demo-detroit-manager') },
  { nom: 'agent-agence', compte: compte('demo-detroit-agent1') },
  { nom: 'comptable-agence', compte: comptableDetroit },
];
const EQUIPE_ATLAS = { nom: 'super-admin-atlas', compte: compte('demo-superadmin') };

/**
 * Ouvre l'espace pro du compte et attend que son menu ait fini de se construire. « / » est le
 * portail public, qui a aussi une « Navigation principale » : y chercher le menu ferait passer le
 * test à tort. On attend donc l'espace pro : adresse /pro et barre latérale (« complementary »).
 */
/** Menu latéral de l'espace pro (pas celui du portail public). */
function menuPro(page: Page) {
  return page.getByRole('complementary').getByRole('navigation', { name: 'Navigation principale' });
}

async function ouvrirEspacePro(page: Page, qui: DemoAccount, chemin = '/pro/dashboard'): Promise<void> {
  await connecter(page, qui);
  await page.goto(chemin);
  await expect(page).toHaveURL(/\/pro\//);
  await expect(menuPro(page)).toBeVisible();
  // Le menu « Demandes de démo » dépend d'un appel lancé au chargement : on attend la fin des appels.
  await page.waitForLoadState('networkidle');
}

/** Demandes de démo que le compte lit par l'API : noms des prospects (vide si refus 403). */
async function demandesLues(api: Api): Promise<{ statut: number; noms: string[] }> {
  const r = await api.raw('GET', `/api/v1/dossiers?caseType=${B2B}&size=200`);
  const statut = r.status();
  const noms = statut === 200 ? ((await r.json()).content as { leadName: string }[]).map(d => d.leadName) : [];
  return { statut, noms };
}

test('les demandes de démo ne sont visibles que de l’équipe Atlas', async ({ browser, request, apiPour }, testInfo) => {
  // Cinq comptes, deux écrans chacun, vérifications souples : plus long qu'un parcours simple.
  test.setTimeout(240_000);
  const suffixe = Date.now().toString(36).toUpperCase();
  const demandeVitrine = `Agence Vitrine ${suffixe}`;
  const fausseDemande = `Fausse démo agence ${suffixe}`;

  // Préparation : un visiteur demande une démo depuis la vitrine.
  const envoi = await request.post('/api/v1/portal/leads', {
    headers: { 'X-Org-Id': 'ORG-001' },
    data: {
      requestType: 'DEMO', name: demandeVitrine, phone: '+2126' + String(Date.now()).slice(-8),
      email: `vitrine-${suffixe.toLowerCase()}@exemple.ma`, message: 'Ville : Rabat', consent: true,
      demo: { city: 'Rabat' },
    },
  });
  expect(envoi.status(), `envoi de la demande de démo : ${await envoi.text()}`).toBe(201);

  // Règle 1 : un agent d'agence ne peut pas se créer de demande de démo.
  const creation = await apiPour('demo-detroit-agent1').raw('POST', '/api/v1/dossiers', {
    leadName: fausseDemande, leadPhone: '+2126' + String(Date.now() + 7).slice(-8), caseType: B2B,
  });
  expect.soft(creation.status(), 'règle 1 : une agence crée une « demande de démo »').toBe(403);

  // Règle 2 : chaque compte d'agence, à l'écran et par l'API.
  for (const { nom, compte: qui } of AGENCE) {
    const lues = await demandesLues(apiPour(qui));
    expect.soft([200, 403], `${nom} : code de la liste des demandes de démo`).toContain(lues.statut);
    expect.soft(lues.noms, `règle 2 (API) : ${nom} lit des demandes de démo`).toEqual([]);

    const page = await (await browser.newContext({ viewport: VUE_MENU_ENTIER })).newPage();
    await ouvrirEspacePro(page, qui);
    await menuPro(page).screenshot({ path: testInfo.outputPath(`menu-${nom}.png`) });
    await testInfo.attach(`menu-${nom}`, { path: testInfo.outputPath(`menu-${nom}.png`), contentType: 'image/png' });
    await expect.soft(menuPro(page).getByRole('link', { name: MENU }), `règle 2 (menu) : ${nom} voit « Demandes de démo »`).toHaveCount(0);

    await ouvrirEspacePro(page, qui, '/pro/b2b-demo');
    await page.screenshot({ path: testInfo.outputPath(`page-b2b-demo-${nom}.png`) });
    for (const prospect of [demandeVitrine, fausseDemande]) {
      await expect.soft(page.getByText(prospect), `règle 2 (page) : ${nom} voit « ${prospect} » sur /pro/b2b-demo`).toHaveCount(0);
    }
    await page.context().close();
  }

  // Règle 3 : l'équipe Atlas reçoit la demande de la vitrine.
  const atlas = EQUIPE_ATLAS.compte;
  const luesAtlas = await demandesLues(apiPour(atlas));
  expect.soft(luesAtlas.noms, 'règle 3 (API) : l’équipe Atlas ne lit pas la demande de la vitrine').toContain(demandeVitrine);
  const page = await (await browser.newContext({ viewport: VUE_MENU_ENTIER })).newPage();
  await ouvrirEspacePro(page, atlas);
  await menuPro(page).screenshot({ path: testInfo.outputPath(`menu-${EQUIPE_ATLAS.nom}.png`) });
  await testInfo.attach(`menu-${EQUIPE_ATLAS.nom}`, { path: testInfo.outputPath(`menu-${EQUIPE_ATLAS.nom}.png`), contentType: 'image/png' });
  await expect.soft(menuPro(page).getByRole('link', { name: MENU }), 'règle 3 (menu) : l’équipe Atlas ne voit pas « Demandes de démo »').toBeVisible();
  await page.goto('/pro/b2b-demo');
  await expect.soft(page.getByText(demandeVitrine), 'règle 3 (page) : la demande de la vitrine manque sur /pro/b2b-demo').toBeVisible();
  await page.screenshot({ path: testInfo.outputPath(`page-b2b-demo-${EQUIPE_ATLAS.nom}.png`) });
  await page.context().close();
});
