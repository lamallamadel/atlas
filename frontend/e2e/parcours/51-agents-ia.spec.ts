import { Api, agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Une agence de parcours n'a pas encore de fiche : on renseigne ses coordonnées, comme à la mise en
 * route. Sans fiche, elle n'a pas de page publique, et l'assistant n'aurait rien à essayer.
 */
const ficheAgence = (api: Api, nom: string) =>
  api.send('PUT', '/api/v1/agency/identity', { name: nom, city: 'Tanger', phone: '0539000000' });

/**
 * Parcours 51 — Agents IA de l'agence (SF-33, UC-AGT1 et UC-AGT2 ; CA-AGT-001, 002, 008, 061, 063 ; EX-AGT-040).
 * L'administrateur d'une agence sans réglage voit ses agents IA éteints, allume l'assistant du
 * portail, puis l'essaie comme un visiteur : en arabe sur le domaine de l'agence, puis jusqu'au
 * passage de main, qui ne crée aucun dossier, règle le plafond du jour de son domaine, puis en retire
 * l'arabe.
 * Chaque état est relu auprès du serveur.
 */
test('agents IA : allumer l’assistant du portail, l’essayer en arabe, passer la main sans créer de dossier', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-AGENTS');
  const api = apiPour(admin);
  const agence = `Agence Essai ${admin.orgId}`;
  await ficheAgence(api, agence);
  const annonce = await api.annoncePubliee(`Appartement Essai ${Date.now().toString(36).toUpperCase()}`);
  const portail = async () => (await api.get('/api/v1/agents')).agents.find((a: any) => a.key === 'PORTAL');

  await connecter(page, admin);
  await page.goto('/pro/agents-ia');

  // 1. Une agence sans réglage : quatre agents IA, tous éteints (CA-AGT-001).
  await expect(page.getByRole('heading', { level: 1, name: 'Agents IA' })).toBeVisible();
  const cartes = page.getByRole('article');
  await expect(cartes.filter({ hasText: 'Éteint' })).toHaveCount(4);
  expect((await portail()).enabled).toBe(false);
  await sansViolationAxe(page, 'main');

  // 2. L'administrateur allume l'assistant du portail, sans confirmation (CA-AGT-002).
  // L'interrupteur du design system se bascule au clavier, comme le fait un lecteur d'écran.
  await page.getByLabel('Allumer Assistant du portail').press('Space');
  const carte = page.getByRole('article', { name: 'Assistant du portail' });
  await expect(carte.getByText('Allumé sans IA')).toBeVisible();
  const allume = await portail();
  expect([allume.enabled, allume.state, allume.preview]).toEqual([true, 'ON_NO_AI', true]);

  // 3. L'essai s'ouvre depuis la carte, et dit d'abord que rien n'est envoyé (UC-AGT2).
  await carte.getByRole('link', { name: 'Essayer Assistant du portail' }).click();
  await expect(page).toHaveURL(/\/pro\/agents-ia\/portal\?onglet=essai$/);
  await expect(page.getByRole('heading', { level: 1, name: 'Assistant du portail' })).toBeVisible();
  await expect(page.getByText('Essai : rien n’est envoyé, aucun dossier n’est créé.')).toBeVisible();
  await expect(page.getByRole('tab', { name: 'Essayer' })).toHaveAttribute('aria-selected', 'true');
  const fenetre = page.getByRole('region', { name: /Assistant|مساعد/ });
  await expect(fenetre.getByText('assistant automatique d’Atlas, pas une personne')).toBeVisible();

  // 4. Sur le domaine de l'agence et en arabe : l'assistant parle au nom de l'agence, de droite à
  //    gauche, et le reste de l'espace Pro reste en français (CA-AGT-063).
  await page.getByLabel('Mode', { exact: true }).selectOption({ label: 'Domaine de l’agence' });
  await expect(page.getByText(`Sur votre domaine, l’assistant ne cherche que parmi les annonces de ${agence}.`)).toBeVisible();
  await page.getByLabel('Langue', { exact: true }).selectOption({ label: 'العربية' });
  await expect(fenetre).toHaveCSS('direction', 'rtl');
  await expect(fenetre.getByRole('listitem').first()).toContainText(/[\u0600-\u06FF]/);
  await expect(fenetre.getByRole('listitem').first()).not.toContainText('Bonjour');
  await expect(page.getByRole('heading', { name: 'Conversez comme un visiteur' })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', 'fr');
  await sansViolationAxe(page, 'main');

  // 5. En français : une recherche ne trouve que l'annonce de l'agence, qui s'ouvre dans la fenêtre.
  await page.getByLabel('Langue', { exact: true }).selectOption({ label: 'Français' });
  await expect(fenetre.getByText(`assistant automatique de ${agence}, pas une personne`)).toBeVisible();
  await fenetre.getByRole('button', { name: 'Chercher un bien' }).click();
  await fenetre.getByRole('button', { name: 'Acheter' }).click();
  await fenetre.getByRole('button', { name: 'Tanger', exact: true }).click();
  await fenetre.getByRole('button', { name: 'Sans limite' }).click();
  await fenetre.getByRole('button', { name: 'Peu importe' }).click();
  await fenetre.getByRole('button', { name: new RegExp(annonce.title) }).click();
  await expect(page).toHaveURL(/\/pro\/agents-ia\/portal\?onglet=essai$/);
  await expect(fenetre.getByText(`Essai sur l’annonce : ${annonce.title}`)).toBeVisible();

  // 6. Le passage de main s'essaie jusqu'au bout : le texte du dossier s'affiche, rien n'est créé (CA-AGT-008).
  await fenetre.getByRole('button', { name: 'Le prix', exact: true }).click();
  await fenetre.getByRole('button', { name: 'Être recontacté(e)' }).click();
  await expect(fenetre.getByText('Essai : vos coordonnées ne quittent pas cette page, rien n’est envoyé.')).toBeVisible();
  await fenetre.getByLabel(/^Votre nom/).fill('Visiteur Essai');
  await fenetre.getByLabel(/^Téléphone/).fill('+212600051001');
  await fenetre.getByRole('checkbox').check();
  await fenetre.getByRole('button', { name: 'Transmettre ma demande' }).click();
  await expect(fenetre.getByText(/^Essai : aucun dossier n’a été créé\./)).toBeVisible();
  await expect(fenetre.getByText(/Le prix/).last()).toBeVisible();
  await sansViolationAxe(page, 'main');
  const dossiers = await api.get('/api/v1/dossiers?page=0&size=5');
  expect(dossiers.totalElements).toBe(0);
  const compteurs = await portail();
  expect(compteurs.figures.every((f: any) => f.value === null || f.value === 0)).toBe(true);

  // 7. L'historique garde l'allumage et son auteur.
  await page.getByRole('tab', { name: 'Historique' }).click();
  const historique = page.getByRole('region', { name: 'Allumages, extinctions et réglages' });
  await expect(historique.getByRole('listitem')).toHaveCount(1);
  await expect(historique.getByRole('listitem')).toContainText('Agent IA allumé');
  await expect(historique.getByRole('listitem')).toContainText(`Par ${admin.name}`);
  await sansViolationAxe(page, 'main');

  // 8. L'administrateur règle le plafond du jour de son domaine ; l'historique le garde (EX-AGT-040).
  await page.getByRole('tab', { name: 'Réglages' }).click();
  expect((await portail()).settings.dailyCap).toBe(200);
  const plafond = page.getByLabel('Conversations par jour, au plus');
  await expect(plafond).toHaveValue('200');
  await plafond.fill('5');
  await expect(page.getByText('Saisissez un nombre entier entre 10 et 2 000.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Enregistrer' })).toBeDisabled();
  await plafond.fill('50');
  await page.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(page.getByText('Plafond du jour enregistré : 50 conversations par jour.', { exact: true })).toBeVisible();
  expect((await portail()).settings.dailyCap).toBe(50);
  await sansViolationAxe(page, 'main');
  await page.getByRole('tab', { name: 'Historique' }).click();
  await expect(historique.getByRole('listitem')).toHaveCount(2);
  await expect(historique.getByRole('listitem').first()).toContainText('Plafond du jour réglé à 50 conversations');

  // 9. Il retire l'arabe de son domaine : le français reste, le serveur et l'historique le gardent (EX-AGT-047).
  await page.getByRole('tab', { name: 'Réglages' }).click();
  expect((await portail()).settings.arabic).toBe(true);
  const langues = page.getByRole('group', { name: 'Langues' });
  await expect(langues.getByLabel('Français')).toBeChecked();
  await expect(langues.getByLabel('Français')).toBeDisabled();
  await langues.getByLabel('Arabe, de droite à gauche').press('Space');
  await page.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(page.getByText('Langues enregistrées : français seulement.', { exact: true })).toBeVisible();
  expect((await portail()).settings).toMatchObject({ dailyCap: 50, arabic: false });
  await sansViolationAxe(page, 'main');

  // 10. L'essai le montre : sur le domaine de l'agence, l'assistant répond en français à qui demande l'arabe ;
  //     sur le portail commun, l'arabe reste.
  await page.getByRole('tab', { name: 'Essayer' }).click();
  await page.getByLabel('Mode', { exact: true }).selectOption({ label: 'Domaine de l’agence' });
  await page.getByLabel('Langue', { exact: true }).selectOption({ label: 'العربية' });
  await expect(page.getByText('L’arabe est décoché dans les réglages : sur votre domaine, l’assistant répond en français.')).toBeVisible();
  await expect(fenetre).toHaveCSS('direction', 'ltr');
  await expect(fenetre.getByText(`assistant automatique de ${agence}, pas une personne`)).toBeVisible();
  await page.getByLabel('Mode', { exact: true }).selectOption({ label: 'Portail commun' });
  await expect(fenetre).toHaveCSS('direction', 'rtl');
  await expect(page.getByText('L’arabe est décoché dans les réglages')).toHaveCount(0);
  await page.getByRole('tab', { name: 'Historique' }).click();
  await expect(historique.getByRole('listitem')).toHaveCount(3);
  await expect(historique.getByRole('listitem').first()).toContainText('Arabe retiré de votre domaine');
});

/**
 * Le manager lit l'écran et lance l'essai, sans pouvoir allumer (CA-AGT-003) : le refus est aussi
 * celui du serveur.
 */
test('agents IA : le manager lit et essaie, sans allumer', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-AGENTS-M');
  await ficheAgence(apiPour(admin), `Agence Essai ${admin.orgId}`);
  await apiPour(admin).send('PUT', '/api/v1/agents/portal', { enabled: true });
  const manager = { ...admin, sub: `${admin.orgId.toLowerCase()}-manager`, name: `Manager ${admin.orgId}`, roles: ['MANAGER'] };

  await connecter(page, manager);
  await page.goto('/pro/agents-ia');
  await expect(page.getByText('Seul l’administrateur allume, éteint et règle un agent IA.')).toBeVisible();
  await expect(page.getByLabel('Allumer Assistant du portail')).toHaveCount(0);
  const refus = await apiPour(manager).raw('PUT', '/api/v1/agents/portal', { enabled: false });
  expect(refus.status()).toBe(403);

  await page.getByRole('link', { name: 'Voir les réglages de Assistant du portail' }).click();
  await expect(page.getByText('Seul l’administrateur règle un agent IA. Vous lisez ses réglages et vous pouvez lancer l’essai.')).toBeVisible();
  await page.getByRole('tab', { name: 'Essayer' }).click();
  await expect(page.getByRole('region', { name: 'Assistant du portail' }).getByText('assistant automatique d’Atlas, pas une personne')).toBeVisible();
  expect((await apiPour(admin).get('/api/v1/agents')).agents.find((a: any) => a.key === 'PORTAL').enabled).toBe(true);
});
