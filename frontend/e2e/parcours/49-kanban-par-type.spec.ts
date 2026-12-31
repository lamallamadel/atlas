import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { agenceNeuve, connecter, deposer, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 49 — Tableau des dossiers par type (SF-03 EX-CRM-052, CA-CRM-18) : avec « Mandat de
 * vente », les colonnes sont les étapes du mandat dans l'ordre du workflow. Déposer une carte suit
 * les règles de la fiche : un passage que le workflow ne permet pas est refusé et la carte revient,
 * un passage permis s'applique, une perte se conclut sur le dossier avec sa raison.
 */
test('tableau des mandats de vente : colonnes du workflow, passage refusé, passage permis, perte', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-TABLEAU');
  const api = apiPour(admin);
  const vendeur = await api.nouveauLead('Vendeur', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600040001' });
  await api.nouveauLead('Acquéreur', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600040002' });
  const etape = async () => (await api.get(`/api/v1/dossiers/${vendeur.id}`)).statusCode;

  await connecter(page, admin);
  await page.goto('/pro/dossiers?type=CRM_MANDATE_SALE');
  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  const tableau = page.getByRole('region', { name: 'Tableau des dossiers' });
  const colonne = (nom: string) => tableau.getByLabel(`Colonne ${nom}`, { exact: true });
  const carte = (nom: string) => colonne(nom).getByRole('article', { name: vendeur.leadName });

  // Les colonnes sont celles que le serveur donne pour ce type, dans son ordre.
  const { stages } = await api.get('/api/v1/dossiers/facets?caseType=CRM_MANDATE_SALE');
  expect(stages.map((s: any) => s.statusCode)).toEqual([
    'CRM_MANDATE_PENDING', 'CRM_MANDATE_SIGNED', 'CRM_LISTED', 'CRM_VISIT_PLANNED', 'CRM_VISIT_DONE',
    'CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION', 'CRM_COMPROMISE_SIGNED', 'CRM_CLOSED_WON', 'CRM_CLOSED_LOST',
  ]);
  await expect(tableau.getByRole('heading')).toHaveText(stages.map((s: any) => s.label));
  await expect(page.getByText('Étapes du type Mandat de vente, dans l’ordre de son workflow.')).toBeVisible();
  await expect(carte('Mandat à signer')).toBeVisible();
  // Seuls les mandats de vente : l'acquéreur n'est dans aucune colonne.
  await expect(tableau.getByRole('article')).toHaveCount(1);
  await sansViolationAxe(page, 'main');

  // Passage que le workflow ne permet pas : refusé, la carte revient, rien ne change sur le serveur.
  await deposer(page, carte('Mandat à signer'), colonne('En commercialisation'));
  await expect(page.getByRole('alert').filter({ hasText: 'Passage non permis : de « Mandat à signer » vers « En commercialisation ». Étapes possibles : Mandat signé, Perdu.' })).toBeVisible();
  await expect(carte('Mandat à signer')).toBeVisible();
  await expect(colonne('En commercialisation').getByRole('article')).toHaveCount(0);
  expect(await etape()).toBe('CRM_MANDATE_PENDING');

  // Passage permis : la carte change de colonne, le serveur aussi.
  await deposer(page, carte('Mandat à signer'), colonne('Mandat signé'));
  await expect(page.getByRole('alert').filter({ hasText: `Dossier #${vendeur.id} déplacé vers « Mandat signé »` })).toBeVisible();
  await expect(carte('Mandat signé')).toBeVisible();
  expect(await etape()).toBe('CRM_MANDATE_SIGNED');

  // « Perdu » est hors de vue : le tableau défile sous la carte ; la perte se conclut sur le dossier.
  await expect(colonne('Perdu')).not.toBeInViewport();
  await deposer(page, carte('Mandat signé'), colonne('Perdu'));
  await expect(page).toHaveURL(new RegExp(`/pro/dossiers/${vendeur.id}\\?conclure=perdu&vers=CRM_CLOSED_LOST`));
  const statut = page.getByRole('region', { name: 'Statut' });
  await expect(statut.getByRole('combobox')).toBeVisible();
  expect(await etape()).toBe('CRM_MANDATE_SIGNED');
});

/**
 * Parcours 49 bis — Passage soumis à l'accord d'un manager (CA-CRM-18) : l'admin règle « Nouveau →
 * Qualifié » pour qu'un manager le valide ; l'agent dépose la carte sur « Qualifié » dans le tableau
 * des achats : la carte reste à sa place, la demande part chez le manager.
 */
test('tableau des achats : un passage soumis à accord reste en attente, la carte ne bouge pas', async ({ browser, page, apiPour }) => {
  const admin = agenceNeuve('PARC-TABLEAU-ACCORD');
  const agent = { ...admin, sub: `${admin.orgId.toLowerCase()}-agent`, name: `Agent ${admin.orgId}`, roles: ['AGENT'] } as DemoAccount;
  const api = apiPour(admin);
  const lead = await api.nouveauLead('Acheteur accord');

  await connecter(page, admin);
  await page.goto('/pro/workflow-admin');
  await page.getByRole('button', { name: 'Personnaliser les règles' }).click();
  await page.getByRole('button', { name: /^Nouveau Départ/ }).click();
  const reglages = page.getByRole('complementary', { name: 'Réglages' });
  await reglages.getByRole('button', { name: /^→ Qualifié$/ }).click();
  await reglages.getByRole('checkbox', { name: /Validation d’un manager avant le passage/ }).check();
  await page.getByRole('button', { name: 'Enregistrer le brouillon' }).click();
  await page.getByRole('button', { name: 'Publier' }).click();
  await page.getByRole('button', { name: 'Activer pour l’agence' }).click();
  await expect(page.getByText(/Les règles de l’agence s’appliquent \(version \d+\)/)).toBeVisible();

  const agentCtx = await browser.newContext();
  const agentPage = await agentCtx.newPage();
  await connecter(agentPage, agent);
  await agentPage.goto('/pro/dossiers?type=CRM_LEAD_BUY');
  await agentPage.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  const tableau = agentPage.getByRole('region', { name: 'Tableau des dossiers' });
  const colonne = (nom: string) => tableau.getByLabel(`Colonne ${nom}`, { exact: true });
  const carte = (nom: string) => colonne(nom).getByRole('article', { name: lead.leadName });
  await expect(carte('Nouveau')).toBeVisible();

  await deposer(agentPage, carte('Nouveau'), colonne('Qualifié'));
  await expect(agentPage.getByRole('alert').filter({ hasText: 'Demande envoyée : un manager doit valider le passage vers « Qualifié »' })).toBeVisible();
  await expect(carte('Nouveau')).toBeVisible();
  await expect(colonne('Qualifié').getByRole('article')).toHaveCount(0);
  await agentCtx.close();

  expect((await api.get(`/api/v1/dossiers/${lead.id}`)).statusCode).toBe('CRM_NEW');
  const [demande] = await api.get(`/api/v1/status-change-requests?dossierId=${lead.id}`);
  expect(demande).toMatchObject({ status: 'PENDING', toCode: 'CRM_QUALIFIED' });
});
