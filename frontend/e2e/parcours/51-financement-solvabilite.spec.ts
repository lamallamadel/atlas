import { Api, agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';
import { DemoAccount } from '../../src/app/pages/login/demo-accounts';

const membre = (admin: DemoAccount, nom: string, roles: string[]) =>
  ({ ...admin, sub: `${admin.orgId.toLowerCase()}-${nom.toLowerCase()}`, name: `${nom} ${admin.orgId}`, roles }) as DemoAccount;

/** Ce que le journal de l'agence garde des lectures et des écritures d'un dossier. */
const journalDe = (api: Api) => async (id: number) =>
  ((await api.get(`/api/v1/audit-events?dossierId=${id}&size=50`)).content as any[]).filter(e => e.diff?.section);

/**
 * Parcours 51 — Financement de l'acquéreur (SF-03 EX-CRM-064, 065, 067 à 069, CA-CRM-27 à 31).
 * L'agent du dossier renseigne l'apport et le crédit, la carte reste masquée tant qu'on ne demande
 * pas les montants, un collègue ne les lit pas, et l'historique ne porte aucun montant.
 */
test('financement : saisie par l’agent du dossier, montants masqués, collègue sans accès', async ({ page, browser, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-FINANCE');
  const amine = membre(admin, 'Amine', ['AGENT']);
  const salma = membre(admin, 'Salma', ['AGENT']);
  const api = apiPour(admin);
  const agent = apiPour(amine);
  const dossier = await agent.nouveauLead('Acquéreur Finance', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600051001' });
  if (!(await api.get(`/api/v1/dossiers/${dossier.id}`)).assignedTo) await agent.send('POST', `/api/v1/dossiers/${dossier.id}/claim`);
  expect((await api.get(`/api/v1/dossiers/${dossier.id}`)).assignedTo).toBe(amine.sub);
  await agent.send('PUT', `/api/v1/dossiers/${dossier.id}/search-criteria`, { categories: ['APARTMENT'], cities: ['Tanger'], budgetMax: 1_800_000 });
  const journal = journalDe(api);

  await connecter(page, amine);
  await page.goto(`/pro/dossiers/${dossier.id}`);

  // 1. Rien de renseigné : la carte invite à le faire.
  const carte = page.getByRole('region', { name: 'Financement' });
  await expect(carte).toContainText('Apport, crédit envisagé et accord de la banque');
  await sansViolationAxe(page, 'main');

  // 2. Saisie : apport, crédit, accord de principe.
  await carte.getByRole('button', { name: 'Renseigner le financement' }).click();
  const fenetre = page.getByRole('dialog');
  await fenetre.getByLabel('Apport (MAD)').fill('400000');
  await fenetre.getByLabel('Crédit envisagé (MAD)').fill('1200000');
  await fenetre.getByLabel('Accord de principe').selectOption({ label: 'En cours' });
  await sansViolationAxe(page, '[role="dialog"]');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();

  // La carte montre ce qui vient d'être saisi, avec les ratios calculés par le serveur.
  await expect(carte.getByRole('progressbar', { name: 'Part de l’apport dans le budget : 22,2 %' })).toBeVisible();
  await expect(carte).toContainText(/Apport\s*400\s000 MAD \(22,2 % du budget\)/);
  await expect(carte).toContainText(/Crédit envisagé\s*1\s200\s000 MAD/);
  await expect(carte).toContainText(/Accord de principe\s*En cours/);
  await expect(carte).toContainText(/Il manque 200\s000 MAD pour atteindre le budget de 1\s800\s000 MAD\./);
  await sansViolationAxe(page, 'main');

  const lu = await agent.get(`/api/v1/dossiers/${dossier.id}/finance`);
  expect(lu.financing).toMatchObject({ downPayment: 400000, loanAmount: 1200000, bankAgreement: 'IN_PROGRESS', capacity: 1600000,
    budget: 1800000, downPaymentShare: 22.2, coversBudget: false, shortfall: 200000 });

  // 3. À la réouverture du dossier, les montants sont masqués ; « Afficher » laisse une trace.
  await page.reload();
  await expect(carte).toContainText(`Renseigné par ${amine.name}`);
  await expect(carte).toContainText('Les montants sont masqués.');
  await expect(carte).not.toContainText('MAD');
  const avant = (await journal(dossier.id)).filter(e => e.action === 'VIEWED').length;
  await carte.getByRole('button', { name: 'Afficher le financement' }).click();
  await expect(carte).toContainText(/Apport\s*400\s000 MAD/);
  await expect.poll(async () => (await journal(dossier.id)).filter(e => e.action === 'VIEWED').length).toBe(avant + 1);
  await carte.getByRole('button', { name: 'Masquer le financement' }).click();
  await expect(carte).not.toContainText('MAD');

  // 4. Le journal et l'historique disent qui a fait quoi, jamais un montant.
  const traces = await journal(dossier.id);
  expect(traces.map(e => e.action)).toEqual(expect.arrayContaining(['CREATED', 'VIEWED']));
  expect(JSON.stringify(traces)).not.toMatch(/400000|1200000|1600000/);
  expect(traces.find(e => e.action === 'CREATED').diff).toMatchObject({ section: 'FINANCING', fields: ['downPayment', 'loanAmount', 'bankAgreement'] });
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await expect(fil).toContainText(`${amine.name} a mis à jour le financement`);
  await expect(fil).not.toContainText('FINANCE_');
  await expect(fil).not.toContainText(/400\s?000/);

  // 5. Une collègue voit que la carte existe, rien de plus ; le serveur lui refuse les montants.
  const autre = await (await browser.newContext()).newPage();
  await connecter(autre, salma);
  await autre.goto(`/pro/dossiers/${dossier.id}`);
  const carteCollegue = autre.getByRole('region', { name: 'Financement' });
  await expect(carteCollegue).toContainText('Réservé à l’agent du dossier et aux managers.');
  await expect(carteCollegue.getByRole('button')).toHaveCount(0);
  await sansViolationAxe(autre, 'main');
  const collegue = apiPour(salma);
  expect((await collegue.raw('GET', `/api/v1/dossiers/${dossier.id}/finance`)).status()).toBe(403);
  expect((await collegue.raw('PUT', `/api/v1/dossiers/${dossier.id}/finance`, { downPayment: 1 })).status()).toBe(403);
  expect(await collegue.get(`/api/v1/dossiers/${dossier.id}/finance/state`)).toMatchObject({ kind: 'FINANCING', canView: false, filled: false });
  await autre.context().close();

  // 6. Ni la fiche du dossier ni la liste ne portent ces données.
  expect(JSON.stringify(await api.get(`/api/v1/dossiers/${dossier.id}`))).not.toMatch(/downPayment|loanAmount|400000/);
  expect(JSON.stringify(await api.get('/api/v1/dossiers?size=50'))).not.toMatch(/downPayment|loanAmount|400000/);

  // 7. Sur téléphone : afficher, puis effacer après confirmation.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Acquéreur' }).click();
  await carte.getByRole('button', { name: 'Afficher le financement' }).click();
  await expect(carte.getByRole('progressbar', { name: 'Part de l’apport dans le budget : 22,2 %' })).toBeVisible();
  await sansViolationAxe(page, 'main');
  await carte.getByRole('button', { name: 'Effacer le financement' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Effacer' }).click();
  await expect(carte.getByRole('button', { name: 'Renseigner le financement' })).toBeVisible();
  expect(await agent.get(`/api/v1/dossiers/${dossier.id}/finance/state`)).toMatchObject({ canView: true, filled: false });
  expect((await journal(dossier.id)).map(e => e.action)).toContain('DELETED');
});

/**
 * Solvabilité du locataire et seuil de l'agence (SF-03 EX-CRM-066, CA-CRM-32) : le taux d'effort
 * se calcule sur le loyer du projet ; l'administrateur règle le seuil au-dessus duquel la fiche
 * conseille un garant.
 */
test('solvabilité : taux d’effort et seuil réglé par l’administrateur', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-SOLVA');
  const api = apiPour(admin);
  const locataire = await api.nouveauLead('Locataire Solva', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600051011' });
  const prospect = await api.nouveauLead('Prospect Solva', { caseType: 'CRM_LEAD', leadPhone: '+212600051012' });
  await api.send('PUT', `/api/v1/dossiers/${locataire.id}/search-criteria`, { categories: ['APARTMENT'], cities: ['Tanger'], budgetMax: 7_000 });

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${locataire.id}`);

  // 1. Situation, profession, revenu : le taux d'effort dépasse le seuil de 33 %.
  const carte = page.getByRole('region', { name: 'Solvabilité' });
  await carte.getByRole('button', { name: 'Renseigner la solvabilité' }).click();
  const fenetre = page.getByRole('dialog');
  await fenetre.getByLabel('Situation professionnelle').selectOption({ label: 'Salarié en CDI' });
  await fenetre.getByLabel('Profession', { exact: true }).fill('Ingénieure portuaire');
  await fenetre.getByLabel('Revenu mensuel net (MAD)').fill('18000');
  await fenetre.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(fenetre).toBeHidden();
  await expect(carte.getByRole('progressbar', { name: 'Taux d’effort : loyer sur revenu net : 38,9 %' })).toBeVisible();
  await expect(carte).toContainText('Au-dessus du seuil de confort de 33 % : prévoir un garant.');
  await expect(carte).toContainText(/Situation\s*Salarié en CDI/);
  await expect(carte).toContainText(/Revenu mensuel net\s*18\s000 MAD/);
  await sansViolationAxe(page, 'main');
  expect((await api.get(`/api/v1/dossiers/${locataire.id}/finance`)).solvency).toMatchObject({
    employmentStatus: 'PERMANENT', occupation: 'Ingénieure portuaire', monthlyNetIncome: 18000, rent: 7000, effortRate: 38.9,
    thresholdPercent: 33, aboveThreshold: true });

  // Un prospect sans projet arrêté n'a ni financement ni solvabilité.
  expect(await api.get(`/api/v1/dossiers/${prospect.id}/finance/state`)).toMatchObject({ kind: null, filled: false });
  expect((await api.raw('PUT', `/api/v1/dossiers/${prospect.id}/finance`, { monthlyNetIncome: 1 })).status()).toBe(400);

  // 2. L'administrateur porte le seuil à 40 % dans les règles des dossiers.
  await page.goto('/pro/workflow-admin');
  await page.getByRole('combobox', { name: 'Type de dossier' }).selectOption({ label: 'Location' });
  const seuil = page.getByLabel('Seuil du taux d’effort (%)');
  await expect(seuil).toHaveValue('33');
  await seuil.fill('61');
  await page.getByRole('button', { name: 'Enregistrer le seuil' }).click();
  await expect(page.getByText('Le seuil est un nombre entier entre 10 et 60 %.', { exact: true })).toBeVisible();
  await seuil.fill('40');
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Enregistrer le seuil' }).click();
  await expect(page.getByText('Seuil du taux d’effort enregistré', { exact: true })).toBeVisible();
  expect(await api.get('/api/v1/dossier-finance/settings')).toMatchObject({ effortThresholdPercent: 40 });
  // Le réglage ne concerne que la location.
  await page.getByRole('combobox', { name: 'Type de dossier' }).selectOption({ label: 'Achat' });
  await expect(seuil).toBeHidden();

  // 3. La fiche suit : le même taux d'effort passe sous le seuil.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(`/pro/dossiers/${locataire.id}`);
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Locataire' }).click();
  await carte.getByRole('button', { name: 'Afficher la solvabilité' }).click();
  await expect(carte).toContainText('Sous le seuil de confort de 40 %.');
  await sansViolationAxe(page, 'main');
  expect((await api.get(`/api/v1/dossiers/${locataire.id}/finance`)).solvency).toMatchObject({ thresholdPercent: 40, aboveThreshold: false });
});
