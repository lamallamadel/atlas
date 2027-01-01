import * as fs from 'fs';
import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 57 — Déplacer une carte du tableau sans la souris (SF-03 EX-CRM-084, CA-CRM-46).
 * Chaque carte porte un bouton « Déplacer » : il ouvre la liste des autres colonnes, parcourue aux
 * flèches. Le passage suit les règles du glisser-déposer : refusé s'il n'est pas permis, appliqué
 * sinon, et le focus revient sur la carte.
 */
test('tableau au clavier : le menu « Déplacer » refuse un passage non permis et applique un passage permis', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-CLAVIER');
  const api = apiPour(admin);
  const vendeur = await api.nouveauLead('Vendeur Clavier', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600057001' });
  const acheteur = await api.nouveauLead('Acheteur Clavier', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600057002' });
  const etape = async (id: number) => (await api.get(`/api/v1/dossiers/${id}`)).statusCode;

  await connecter(page, admin);
  await page.goto('/pro/dossiers?type=CRM_MANDATE_SALE');
  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  const tableau = page.getByRole('region', { name: 'Tableau des dossiers' });
  const colonne = (nom: string) => tableau.getByLabel(`Colonne ${nom}`, { exact: true });
  const carte = (nom: string, titre: string) => colonne(nom).getByRole('article', { name: titre });
  const deplacer = (titre: string) => tableau.getByRole('button', { name: `Déplacer ${titre}`, exact: true });
  const menu = (titre: string) => tableau.getByRole('menu', { name: `Déplacer ${titre} vers` });
  await expect(carte('Mandat à signer', vendeur.leadName)).toBeVisible();

  // 1. Entrée ouvre le menu : les autres colonnes, dans l'ordre du tableau ; Échap le referme.
  const { stages } = await api.get('/api/v1/dossiers/facets?caseType=CRM_MANDATE_SALE');
  await deplacer(vendeur.leadName).focus();
  await page.keyboard.press('Enter');
  await expect(menu(vendeur.leadName)).toBeVisible();
  await expect(deplacer(vendeur.leadName)).toHaveAttribute('aria-expanded', 'true');
  await expect(menu(vendeur.leadName).getByRole('menuitem')).toHaveText(
    stages.map((s: any) => s.label).filter((l: string) => l !== 'Mandat à signer'));
  await expect(menu(vendeur.leadName).getByRole('menuitem', { name: 'Mandat signé', exact: true })).toBeFocused();
  await sansViolationAxe(page, 'main');
  await page.keyboard.press('Escape');
  await expect(menu(vendeur.leadName)).toHaveCount(0);
  await expect(deplacer(vendeur.leadName)).toBeFocused();
  // Le menu n'a pas ouvert la fiche.
  await expect(page).toHaveURL(/\/pro\/dossiers\?/);

  // 2. Passage que le workflow ne permet pas : refusé comme au glisser-déposer, rien ne change.
  await page.keyboard.press('Enter');
  await page.keyboard.press('ArrowDown');
  await expect(menu(vendeur.leadName).getByRole('menuitem', { name: 'En commercialisation', exact: true })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('alert').filter({ hasText: 'Passage non permis : de « Mandat à signer » vers « En commercialisation ».' })).toBeVisible();
  await expect(carte('Mandat à signer', vendeur.leadName)).toBeVisible();
  expect(await etape(vendeur.id)).toBe('CRM_MANDATE_PENDING');

  // 3. Passage permis : la carte change de colonne, le serveur aussi, le focus la suit.
  await deplacer(vendeur.leadName).focus();
  await page.keyboard.press('Enter');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('alert').filter({ hasText: `Dossier #${vendeur.id} déplacé vers « Mandat signé »` })).toBeVisible();
  await expect(carte('Mandat signé', vendeur.leadName)).toBeFocused();
  expect(await etape(vendeur.id)).toBe('CRM_MANDATE_SIGNED');

  // 4. Sans type, sur téléphone : les colonnes sont les états communs lus sur le serveur (R-CRM-11).
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/pro/dossiers');
  await page.getByRole('group', { name: 'Affichage' }).getByRole('button', { name: 'Kanban' }).click();
  const { statuses } = await api.get('/api/v1/dossiers/facets');
  expect(statuses.map((s: any) => s.status)).toEqual(['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST']);
  await expect(tableau.getByRole('heading')).toHaveText(statuses.map((s: any) => s.label));
  await expect(carte('Nouveau', acheteur.leadName)).toBeVisible();
  await deplacer(acheteur.leadName).focus();
  await page.keyboard.press('Enter');
  await expect(menu(acheteur.leadName).getByRole('menuitem')).toHaveText(
    statuses.map((s: any) => s.label).filter((l: string) => l !== 'Nouveau'));
  await sansViolationAxe(page, 'main');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('alert').filter({ hasText: `Dossier #${acheteur.id} déplacé vers « En qualification »` })).toBeVisible();
  await expect(carte('En qualification', acheteur.leadName)).toBeVisible();
  expect((await api.get(`/api/v1/dossiers/${acheteur.id}`)).status).toBe('QUALIFYING');
});

/**
 * Parcours 57 bis — La fenêtre « Exporter » reprend le type et l'étape de la liste (SF-03
 * EX-CRM-083, CA-CRM-45) : le fichier ne porte que les dossiers que la liste montre.
 */
test('export : la fenêtre part du type et de l’étape choisis dans la liste', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-EXPORT-TYPE');
  const api = apiPour(admin);
  const signe = await api.nouveauLead('Vendeur Signé', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600057011' });
  await api.send('PATCH', `/api/v1/dossiers/${signe.id}/status`, { statusCode: 'CRM_MANDATE_SIGNED' });
  const attente = await api.nouveauLead('Vendeur Attente', { caseType: 'CRM_MANDATE_SALE', leadPhone: '+212600057012' });
  const acheteur = await api.nouveauLead('Acheteur Export', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600057013' });

  await connecter(page, admin);
  await page.goto('/pro/dossiers?type=CRM_MANDATE_SALE');
  await page.getByRole('group', { name: 'Filtres des dossiers' }).getByRole('button', { name: 'Mandat signé 1', exact: true }).click();
  await expect(page.getByRole('list', { name: 'Liste des dossiers' }).getByRole('listitem')).toHaveCount(1);

  // 1. La fenêtre s'ouvre sur ce que la liste montre ; ses étapes sont celles du type.
  await page.getByRole('button', { name: 'Exporter', exact: true }).click();
  const fenetre = page.getByRole('dialog');
  const type = fenetre.getByRole('combobox', { name: 'Type de dossier' });
  const etape = fenetre.getByRole('combobox', { name: 'Étape', exact: true });
  await expect(type).toHaveValue('CRM_MANDATE_SALE');
  await expect(etape).toHaveValue('CRM_MANDATE_SIGNED');
  const { stages } = await api.get('/api/v1/dossiers/facets?caseType=CRM_MANDATE_SALE');
  await expect(etape.getByRole('option')).toHaveText(['Toutes les étapes', ...stages.map((s: any) => s.label)]);
  await sansViolationAxe(page, '[role="dialog"]');
  const [filtre] = await Promise.all([page.waitForEvent('download'), fenetre.getByRole('button', { name: 'Télécharger le CSV' }).click()]);
  const lignes = fs.readFileSync(await filtre.path(), 'utf8');
  expect(lignes).toContain(signe.leadName);
  expect(lignes).not.toContain(attente.leadName);
  expect(lignes).not.toContain(acheteur.leadName);

  // 2. Changer de type remet l'étape à « Toutes les étapes » : tous les dossiers du nouveau type.
  await page.getByRole('button', { name: 'Exporter', exact: true }).click();
  await type.selectOption({ label: 'Tous les types' });
  await expect(etape).toHaveValue('');
  const { statuses } = await api.get('/api/v1/dossiers/facets');
  await expect(etape.getByRole('option')).toHaveText(['Toutes les étapes', ...statuses.map((s: any) => s.label)]);
  const [tout] = await Promise.all([page.waitForEvent('download'), fenetre.getByRole('button', { name: 'Télécharger le CSV' }).click()]);
  const toutes = fs.readFileSync(await tout.path(), 'utf8');
  for (const nom of [signe.leadName, attente.leadName, acheteur.leadName]) expect(toutes).toContain(nom);
});
