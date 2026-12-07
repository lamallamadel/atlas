import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 5 — Visiteur du portail : réservation d'une visite sur une annonce d'agence ; l'agence
 * reçoit le lead, attribué, avec son rendez-vous ; le visiteur peut annuler par son lien.
 */
test('visiteur : réservation de visite, lead et rendez-vous côté agence', async ({ page, browser, apiPour }) => {
  const agent = apiPour('demo-detroit-agent1');
  const annonce = await agent.annoncePubliee(`Parcours Visite ${Date.now().toString(36).toUpperCase()}`);
  const visiteur = `Visiteur ${Date.now().toString(36).toUpperCase()}`;
  const telephone = '+2126' + String(Date.now()).slice(-8);

  // Le visiteur, sans compte, choisit un créneau.
  await page.goto(`/annonces/${annonce.id}`);
  await page.getByRole('button', { name: 'Réserver une visite' }).click();
  const resa = page.getByRole('dialog', { name: 'Réserver une visite' });
  const jour = resa.getByRole('radiogroup', { name: 'Jour' }).getByRole('radio').nth(1);
  await jour.click();
  await expect(jour).toBeChecked();
  const heure = resa.getByRole('radiogroup', { name: 'Heure' }).getByRole('radio').first();
  const creneau = (await heure.textContent())!.trim();
  await heure.click();
  await expect(heure).toBeChecked();

  const reserver = resa.getByRole('button', { name: 'Réserver cette visite' });
  await resa.getByRole('textbox', { name: 'Votre nom' }).fill(visiteur);
  await resa.getByRole('textbox', { name: 'Téléphone (WhatsApp)' }).fill(telephone);
  await expect(reserver).toBeDisabled(); // pas sans l'accord d'être recontacté
  await resa.getByRole('checkbox', { name: /J'accepte d'être recontacté/ }).check();
  await reserver.click();
  await expect(resa).toContainText('Visite réservée');
  await sansViolationAxe(page, '[role="dialog"]');

  // Côté agence : un lead attribué, son rendez-vous à l'heure choisie.
  const dossiers = await agent.get(`/api/v1/dossiers?q=${encodeURIComponent(visiteur)}`);
  expect(dossiers.content).toHaveLength(1);
  const dossier = dossiers.content[0];
  expect(dossier.leadPhone.replace(/\s/g, '')).toBe(telephone);
  expect(dossier.annonceId).toBe(annonce.id);
  expect(dossier.assignedTo).toBeTruthy();
  const rendezVous = await agent.get(`/api/v1/appointments?dossierId=${dossier.id}`);
  const rdv = (rendezVous.content ?? rendezVous)[0];
  expect(rdv.startTime).toContain(`T${creneau}`);

  const agentPage = await (await browser.newContext()).newPage();
  await connecter(agentPage, 'demo-detroit-agent1');
  await agentPage.goto(`/pro/dossiers/${dossier.id}`);
  await expect(agentPage.getByRole('heading', { level: 1, name: visiteur })).toBeVisible();
  await agentPage.getByRole('tab', { name: 'Rendez-vous' }).click();
  await expect(agentPage.getByRole('main')).toContainText(creneau);
});
