import { expect, agenceNeuve, connecter, sansViolationAxe, test } from './support';

/**
 * Parcours 55 — Contrôle de nuit de la diffusion et liste des alertes de l'agence (SF-33, lot 3 ;
 * EX-AGT-101 à 105 ; CA-AGT-049, 065). L'agent de diffusion allumé, un acheteur entré par une annonce
 * en achète une autre, que l'agent laisse en ligne. Le contrôle de nuit relève le bien vendu encore
 * publié : une notification « Alerte de diffusion grave » mène à la fiche, la liste de « Mes annonces »
 * montre l'alerte et la dernière lecture de chaque flux. Le portail lit le flux : la date s'affiche.
 * L'administrateur dépublie depuis la liste : l'annonce sort du flux, l'alerte se clôt, l'autre annonce
 * n'a pas bougé. Chaque état est relu auprès du serveur.
 *
 * Le contrôle de nuit n'a pas d'entrée HTTP : le profil des parcours le fait passer toutes les cinq
 * secondes (`atlas.listing-alerts.night-cron`).
 */
test('contrôle de nuit : bien vendu encore publié, notification, liste des alertes, dépublication', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const admin = agenceNeuve('PARC-NUIT');
  const api = apiPour(admin);
  const suffixe = Date.now().toString(36).toUpperCase();
  const vue = () => api.get('/api/v1/listing-alerts?status=OPEN');
  const statut = async (id: number) => (await api.get(`/api/v1/annonces/${id}`)).status;

  await api.send('PUT', '/api/v1/agents/syndication', { enabled: true });
  const flux = (await api.send('POST', '/api/v1/integrations/MUBAWAB/feed', {})).mubawab.url as string;
  const lireLeFlux = async () => {
    const r = await page.request.get(new URL(flux, 'http://localhost').pathname);
    expect(r.status()).toBe(200);
    return r.text();
  };
  const entree = await api.annoncePubliee(`Studio Nuit ${suffixe}`, { address: 'Iberia, Tanger', price: 640_000, surface: 48 });
  const vendue = await api.annoncePubliee(`Appartement Nuit ${suffixe}`);

  // L'acheteur entre par le studio, visite, puis achète l'appartement ; l'agent ne retire pas l'annonce.
  const acheteur = await api.nouveauLead('Parcours Nuit', { annonceId: entree.id });
  for (const statusCode of ['CRM_QUALIFIED', 'CRM_VISIT_PLANNED']) {
    await api.send('PATCH', `/api/v1/dossiers/${acheteur.id}/status`, { statusCode });
  }
  await api.send('POST', `/api/v1/dossiers/${acheteur.id}/sale`, {
    annonceId: vendue.id, finalPrice: 1_120_000, closedOn: new Date().toISOString().slice(0, 10),
  });
  expect(await statut(vendue.id)).toBe('PUBLISHED');

  // Le contrôle de nuit passe : l'alerte porte sur l'annonce vendue, pas sur celle d'entrée.
  await expect.poll(async () => (await vue()).alerts.map((a: any) => [a.kind, a.annonceId, a.severity]), { timeout: 40_000 })
    .toEqual([['SOLD_STILL_PUBLISHED', vendue.id, 'HIGH']]);
  expect(await statut(vendue.id)).toBe('PUBLISHED');

  // 1. La notification « Alerte de diffusion grave » mène à l'onglet « Alertes » de la fiche.
  await connecter(page, admin);
  await page.goto('/pro/annonces');
  await page.getByRole('button', { name: /^Notifications, 1 non lue$/ }).click();
  const notification = page.getByRole('listitem', { name: /^Notification: Alerte de diffusion grave/ });
  await expect(notification).toContainText(`« Appartement Nuit ${suffixe} » : ce bien est vendu ou loué et son annonce est encore publiée.`);
  await notification.click();
  await expect(page).toHaveURL(new RegExp(`/pro/annonces/${vendue.id}\\?onglet=alertes`));
  await expect(page.getByText('Ce bien est vendu ou loué et son annonce est encore publiée.', { exact: true })).toBeVisible();
  await expect(page.getByText('Un dossier gagné a été conclu sur cette annonce.')).toBeVisible();

  // 2. « Mes annonces » : l'onglet porte le nombre d'alertes ; la liste dit la gravité, l'annonce et le flux.
  await page.goto('/pro/annonces');
  const onglet = page.getByRole('tab', { name: /^Alertes de diffusion/ });
  await expect(onglet).toHaveText(/Alertes de diffusion\s*1/);
  await onglet.click();
  await expect(page).toHaveURL(/onglet=alertes/);
  const fluxLus = page.getByRole('region', { name: 'Dernière lecture des flux' });
  await expect(fluxLus).toContainText('Pas encore lu');
  await expect(fluxLus).toContainText('Atlas sait quand un portail a lu votre flux, rien de plus');
  const graves = page.getByRole('list', { name: 'Alertes : Grave' });
  await expect(graves.getByRole('listitem')).toHaveCount(1);
  await expect(graves.getByRole('link', { name: `Appartement Nuit ${suffixe}` })).toHaveAttribute('href', `/pro/annonces/${vendue.id}?onglet=alertes`);
  await expect(graves).toContainText('Bien conclu encore publié');
  await expect(page.getByText('Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même : chaque action demande votre clic.')).toBeVisible();
  // Atlas ne sait pas si un portail a repris l'annonce : l'écran ne le dit pas (CA-AGT-065).
  await expect(page.getByRole('main')).not.toContainText(/publiée? sur|en ligne sur/i);
  await sansViolationAxe(page, 'main');

  // 3. Le portail lit le flux : l'annonce vendue y est encore, et la date de lecture s'affiche.
  expect(await lireLeFlux()).toContain(`Appartement Nuit ${suffixe}`);
  await expect.poll(async () => (await vue()).feeds.find((f: any) => f.portal === 'MUBAWAB')?.lastFetchedAt).toBeTruthy();
  await page.reload();
  await expect(fluxLus).toContainText(/\d{4} à \d{2}:\d{2}/);
  await expect(fluxLus).not.toContainText('Plus de 48 heures');

  // 4. À 390 px, l'alerte et ses boutons tiennent dans l'écran.
  const bureau = page.viewportSize()!;
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByRole('button', { name: /^Ignorer l’alerte : Appartement Nuit/ })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(page, 'main');
  await page.setViewportSize(bureau);

  // 5. « Dépublier » demande confirmation ; renoncer ne change rien.
  const depublier = page.getByRole('button', { name: `Dépublier : Appartement Nuit ${suffixe} (n° ${vendue.id})` });
  await depublier.click();
  const fenetre = page.getByRole('dialog');
  await expect(fenetre.getByRole('heading', { name: 'Dépublier cette annonce ?' })).toBeVisible();
  await expect(fenetre).toContainText('sera retirée du prochain flux vers Mubawab et Avito. Vous pourrez la republier.');
  await sansViolationAxe(page, '[role="dialog"]');
  await fenetre.getByRole('button', { name: 'Laisser publiée' }).click();
  await expect(fenetre).toHaveCount(0);
  expect(await statut(vendue.id)).toBe('PUBLISHED');

  // 6. Confirmer : l'annonce est suspendue, sort du flux, et son alerte se clôt. L'autre n'a pas bougé.
  await depublier.click();
  await fenetre.getByRole('button', { name: 'Dépublier', exact: true }).click();
  await expect(page.getByText('Annonce dépubliée. Elle sort du prochain flux.', { exact: true })).toBeVisible();
  await expect(page.getByText('Aucune alerte de diffusion', { exact: true })).toBeVisible();
  await expect(onglet).toHaveText(/^\s*Alertes de diffusion\s*$/);
  expect(await statut(vendue.id)).toBe('SUSPENDED');
  expect(await statut(entree.id)).toBe('PUBLISHED');
  expect((await vue()).alerts).toEqual([]);
  const closes = (await api.get(`/api/v1/listing-alerts?annonceId=${vendue.id}&status=ALL`)).alerts as any[];
  expect(closes.map(a => [a.kind, a.status])).toEqual([['SOLD_STILL_PUBLISHED', 'FIXED']]);
  const apres = await lireLeFlux();
  expect(apres).not.toContain(`Appartement Nuit ${suffixe}`);
  expect(apres).toContain(`Studio Nuit ${suffixe}`);
  // Le contrôle de nuit est repassé plusieurs fois depuis l'alerte : une seule notification est partie.
  const recues = (await api.get('/api/v1/notifications?size=50')).content as any[];
  expect(recues.filter(n => n.subject === 'Alerte de diffusion grave').map(n => n.actionUrl))
    .toEqual([`/pro/annonces/${vendue.id}?onglet=alertes`]);

  // 7. À 390 px, la liste vide et la carte des flux tiennent dans l'écran.
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(fluxLus).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await sansViolationAxe(page, 'main');
});
