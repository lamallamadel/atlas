import { Api, agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/** « 2/3 » pièces reçues et le détail, lus auprès du serveur. */
const etatDe = (api: Api) => async (id: number) => {
  const p = await api.get(`/api/v1/dossiers/${id}/pieces`);
  return { recu: `${p.received}/${p.total}`, pieces: p.pieces as any[] };
};

/**
 * Parcours 50 — Pièces attendues par type de dossier (SF-03 EX-CRM-058 à 062, CA-CRM-22 à 25).
 * L'agent voit ce que l'agence attend pour un acquéreur, déclare une pièce vue sur place, dépose un
 * document en choisissant sa pièce, puis l'en détache. Chaque état est relu auprès du serveur.
 */
test('pièces attendues : vue sur place, dépôt d’un document, aperçu de la liste', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-PIECES');
  const api = apiPour(admin);
  const acquereur = await api.nouveauLead('Acquéreur Pièces', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600050001' });
  const prospect = await api.nouveauLead('Prospect Pièces', { caseType: 'CRM_LEAD', leadPhone: '+212600050003' });
  const etat = etatDe(api);

  await connecter(page, admin);
  await page.goto(`/pro/dossiers/${acquereur.id}`);

  // 1. La fiche d'un acquéreur dit ce que l'agence attend, et que rien n'est encore reçu.
  const carte = page.getByRole('region', { name: 'Pièces de l’acquéreur' });
  await expect(carte.getByRole('progressbar', { name: 'Pièces reçues : 0 sur 3' })).toBeVisible();
  await expect(carte.getByRole('listitem')).toHaveText([/Pièce d'identité \(CIN\)\s*Attendue/, /Accord de principe de la banque\s*Attendue/, /Justificatif d'apport\s*Attendue/]);
  await sansViolationAxe(page, 'main');

  // 2. Vue sur place : la pièce est reçue sans qu'aucune copie soit gardée, et le dossier s'en souvient.
  await carte.getByRole('button', { name: "Vue sur place : Pièce d'identité (CIN)" }).click();
  await expect(carte.getByRole('progressbar', { name: 'Pièces reçues : 1 sur 3' })).toBeVisible();
  await expect(carte.getByRole('listitem').first()).toContainText(/Reçue\s*Vue sur place par Admin PARC-PIECES/);
  expect((await etat(acquereur.id)).recu).toBe('1/3');
  expect((await etat(acquereur.id)).pieces[0]).toMatchObject({ code: 'ID_CARD', received: true, source: 'SEEN_ON_SITE', seenOnSite: true });

  // 3. Un document déposé en choisissant sa pièce la fait passer à « Reçue », sans le partager au client.
  await page.getByRole('tab', { name: 'Compromis et documents' }).click();
  await page.getByRole('combobox', { name: 'Pièce attendue', exact: true }).selectOption({ label: 'Accord de principe de la banque' });
  await page.getByLabel('Fichiers à ajouter').setInputFiles({ name: 'accord-banque.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4 accord de principe') });
  await page.getByRole('button', { name: 'Envoyer le fichier' }).click();
  const choix = page.getByRole('combobox', { name: 'Pièce attendue : accord-banque.pdf' });
  await expect(choix).toHaveValue('BANK_AGREEMENT');
  await sansViolationAxe(page, 'main');
  const apresDepot = await etat(acquereur.id);
  expect(apresDepot.recu).toBe('2/3');
  expect(apresDepot.pieces[1]).toMatchObject({ code: 'BANK_AGREEMENT', received: true, source: 'DOCUMENT' });
  expect(apresDepot.pieces[1].documents.map((d: any) => d.fileName)).toEqual(['accord-banque.pdf']);
  const documents = await api.get(`/api/v1/documents/dossier/${acquereur.id}`);
  expect(documents.content.map((d: any) => [d.fileName, d.pieceCode, !!d.sharedWithClient])).toEqual([['accord-banque.pdf', 'BANK_AGREEMENT', false]]);

  await page.getByRole('tab', { name: 'Suivi' }).click();
  await expect(carte.getByRole('progressbar', { name: 'Pièces reçues : 2 sur 3' })).toBeVisible();
  await expect(carte.getByRole('listitem').nth(1)).toContainText(/Reçue\s*accord-banque\.pdf/);

  // 4. La liste des dossiers le dit dans l'aperçu ; un prospect n'a pas de pièce attendue.
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.goto('/pro/dossiers');
  const liste = page.getByRole('list', { name: 'Liste des dossiers' });
  const apercu = page.getByRole('region', { name: 'Aperçu du dossier' });
  await liste.getByRole('listitem').filter({ hasText: acquereur.leadName }).getByRole('button').click();
  await expect(apercu).toContainText(/Pièces reçues\s*2 sur 3/);
  await liste.getByRole('listitem').filter({ hasText: prospect.leadName }).getByRole('button').click();
  await expect(apercu).toContainText(prospect.leadName);
  await expect(apercu).not.toContainText('Pièces reçues');
  expect((await etat(prospect.id)).recu).toBe('0/0');

  // 5. Détacher le document et retirer la mention : la pièce redevient attendue, le fichier reste.
  await page.goto(`/pro/dossiers/${acquereur.id}`);
  await page.getByRole('tab', { name: 'Compromis et documents' }).click();
  await choix.selectOption({ label: 'Aucune pièce' });
  await expect(page.getByText('Document détaché de la pièce.', { exact: true })).toBeVisible();
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await expect(carte.getByRole('progressbar', { name: 'Pièces reçues : 1 sur 3' })).toBeVisible();
  await carte.getByRole('button', { name: "Retirer la mention « vue sur place » : Pièce d'identité (CIN)" }).click();
  await expect(carte.getByRole('progressbar', { name: 'Pièces reçues : 0 sur 3' })).toBeVisible();
  expect((await etat(acquereur.id)).recu).toBe('0/3');
  expect((await api.get(`/api/v1/documents/dossier/${acquereur.id}`)).content).toHaveLength(1);

  // L'historique garde les deux gestes, en clair.
  await page.getByRole('tab', { name: 'Activité' }).click();
  const fil = page.getByRole('region', { name: 'Chronologie' });
  await expect(fil).toContainText('Pièce vue sur place');
  await expect(fil).toContainText('Mention « vue sur place » retirée');
  await expect(fil).not.toContainText('PIECE_');

  // Sur téléphone, la carte est sous la pastille du client, une partie affichée à la fois.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('tab', { name: 'Suivi' }).click();
  await page.getByRole('group', { name: 'Partie affichée' }).getByRole('button', { name: 'Acquéreur' }).click();
  await expect(carte.getByRole('progressbar', { name: 'Pièces reçues : 0 sur 3' })).toBeVisible();
  await expect(carte.getByRole('button', { name: "Vue sur place : Pièce d'identité (CIN)" })).toBeVisible();
});

/**
 * La liste des pièces se règle par agence (SF-03 EX-CRM-063, CA-CRM-26) : l'administrateur renomme
 * et ajoute une pièce pour les locataires, les dossiers ouverts suivent, puis il revient au modèle.
 */
test('règles des dossiers : l’administrateur règle les pièces attendues d’un type', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-PIECES-REGLES');
  const api = apiPour(admin);
  const acquereur = await api.nouveauLead('Acquéreur Règles', { caseType: 'CRM_LEAD_BUY', leadPhone: '+212600050011' });
  const locataire = await api.nouveauLead('Locataire Règles', { caseType: 'CRM_LEAD_RENT', leadPhone: '+212600050012' });
  const etat = etatDe(api);
  await connecter(page, admin);

  // 1. Une pièce renommée, une pièce de l'agence en plus.
  await page.goto('/pro/workflow-admin');
  await page.getByRole('combobox', { name: 'Type de dossier' }).selectOption({ label: 'Location' });
  const regles = page.locator('app-piece-rules');
  await expect(regles.getByText('Modèle d’Atlas')).toBeVisible();
  await expect(regles.getByRole('listitem')).toHaveCount(4);
  await regles.getByRole('button', { name: 'Modifier la liste' }).click();
  await regles.getByRole('textbox', { name: 'Nom de la pièce 1' }).fill('CIN ou passeport');
  await regles.getByRole('button', { name: 'Ajouter une pièce' }).click();
  await regles.getByRole('textbox', { name: 'Nom de la pièce 5' }).fill('Garant');
  await regles.getByRole('button', { name: 'Monter : Garant' }).click();
  await sansViolationAxe(page, 'main');
  await regles.getByRole('button', { name: 'Enregistrer la liste' }).click();
  await expect(regles.getByText('Liste de l’agence')).toBeVisible();
  await expect(regles.getByRole('listitem')).toHaveCount(5);
  await sansViolationAxe(page, 'main');

  const location = (await api.get('/api/v1/dossier-piece-rules')).find((r: any) => r.caseType === 'CRM_LEAD_RENT');
  expect(location.custom).toBe(true);
  expect(location.pieces.map((p: any) => p.label)).toEqual(['CIN ou passeport', 'Contrat de travail', 'Trois derniers bulletins de paie', 'Garant', 'Attestation de salaire']);
  // Les dossiers déjà ouverts suivent la liste ; ceux d'un autre type ne changent pas.
  expect((await etat(locataire.id)).recu).toBe('0/5');
  expect((await etat(acquereur.id)).recu).toBe('0/3');
  await page.goto(`/pro/dossiers/${locataire.id}`);
  const pieceLocataire = page.getByRole('region', { name: 'Pièces du locataire' });
  await expect(pieceLocataire.getByRole('progressbar', { name: 'Pièces reçues : 0 sur 5' })).toBeVisible();
  await expect(pieceLocataire.getByRole('listitem').nth(3)).toContainText('Garant');

  // 2. Retour au modèle d'Atlas, après confirmation.
  await page.goto('/pro/workflow-admin');
  await page.getByRole('combobox', { name: 'Type de dossier' }).selectOption({ label: 'Location' });
  await regles.getByRole('button', { name: 'Revenir au modèle d’Atlas' }).click();
  await regles.getByRole('button', { name: 'Oui, revenir au modèle' }).click();
  await expect(regles.getByText('Modèle d’Atlas')).toBeVisible();
  expect((await etat(locataire.id)).recu).toBe('0/4');
});
