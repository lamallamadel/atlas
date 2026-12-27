import { choisir, connecter, expect, sansViolationAxe, test, etapeEnCours } from './support';

/**
 * Parcours 1 — Agent : nouveau lead → appel noté → qualification → visite planifiée → gagné.
 * Chaque étape passe par l'écran ; l'état est confirmé par l'API.
 */
test('agent : du nouveau lead au dossier gagné', async ({ page, apiPour }) => {
  const agent = await connecter(page, 'demo-detroit-agent1');
  const api = apiPour(agent.sub);
  const nom = `Parcours Gagné ${Date.now().toString(36).toUpperCase()}`;

  // 1. Nouveau dossier depuis la liste.
  await page.goto('/pro/dossiers');
  await page.getByRole('button', { name: 'Nouveau dossier' }).click();
  const creation = page.getByRole('dialog', { name: 'Créer un nouveau dossier' });
  await creation.getByRole('textbox', { name: 'Nom complet' }).fill(nom);
  await creation.getByRole('textbox', { name: 'Téléphone' }).fill('0661' + String(Date.now()).slice(-6));
  await creation.getByRole('textbox', { name: 'Source' }).fill('Site web');
  await creation.getByRole('button', { name: 'Créer le dossier' }).click();

  await expect(page.getByRole('heading', { level: 1, name: nom })).toBeVisible();
  const id = Number(page.url().match(/dossiers\/(\d+)/)?.[1]);
  expect(id).toBeGreaterThan(0);
  const statut = page.getByRole('region', { name: 'Statut' });

  // 2. Appel noté : il compte comme premier contact.
  await page.getByRole('button', { name: 'Noter un appel' }).click();
  const appel = page.getByRole('form', { name: "Noter l'appel" });
  await choisir(appel, 'Issue', 'Joint');
  await appel.getByRole('textbox', { name: 'Note' }).fill('Cherche un 3 pièces à Malabata, budget 1,2 M.');
  await appel.getByRole('button', { name: "Enregistrer l'appel" }).click();
  await expect(page.getByRole('list', { name: 'Derniers appels' })).toContainText('Joint');

  // 3. Client joint : le dossier est « En qualification » sans autre geste.
  await expect(etapeEnCours(page)).toContainText('En qualification');
  await statut.getByRole('button', { name: 'Qualifié', exact: true }).click();
  await expect(etapeEnCours(page)).toContainText('Qualifié');

  // 4. Visite planifiée : le rendez-vous fait avancer le statut.
  const visite = new Date(Date.now() + 3 * 86_400_000);
  const jour = `${visite.getFullYear()}-${String(visite.getMonth() + 1).padStart(2, '0')}-${String(visite.getDate()).padStart(2, '0')}`;
  await page.getByRole('tab', { name: 'Rendez-vous' }).click();
  await page.getByRole('button', { name: 'Nouveau rendez-vous' }).click();
  const rdv = page.getByRole('dialog', { name: 'Planifier un rendez-vous' });
  await rdv.getByRole('textbox', { name: 'Début', exact: true }).fill(jour);
  await rdv.getByRole('textbox', { name: 'Heure', exact: true }).first().fill('10:00');
  await rdv.getByRole('textbox', { name: 'Fin', exact: true }).fill(jour);
  await rdv.getByRole('textbox', { name: 'Heure', exact: true }).nth(1).fill('11:00');
  await rdv.getByRole('textbox', { name: 'Lieu' }).fill('Résidence Malabata, Tanger');
  await rdv.getByRole('button', { name: 'Planifier' }).click();
  await expect(rdv).toBeHidden();
  // Le lieu figure dans la liste des rendez-vous (et dans le bandeau du prochain rendez-vous).
  await expect(page.getByTestId('dd-appointments').getByText('Résidence Malabata, Tanger')).toBeVisible();
  await expect(etapeEnCours(page)).toContainText('Visite planifiée');

  // 5. Gagné : le bien, le prix, et la visite encore prévue annulée dans le même geste.
  await statut.getByRole('button', { name: 'Gagné', exact: true }).click();
  const vente = statut.getByRole('region', { name: 'Conclure la vente' });
  const conclure = vente.getByRole('button', { name: 'Conclure la vente' });
  await expect(conclure).toBeDisabled();
  await vente.getByRole('radio', { name: 'Le bien n’est pas dans Atlas' }).check();
  await vente.getByRole('spinbutton', { name: 'Prix final (MAD)' }).fill('1180000');
  await sansViolationAxe(page, 'main');
  await conclure.click();
  // Le bouton « Gagné » contient déjà le mot : on attend la fin du dossier, pas le libellé.
  await expect(statut.getByText('Dossier clôturé.')).toBeVisible();

  const dossier = await api.get(`/api/v1/dossiers/${id}`);
  expect(dossier.statusCode).toBe('CRM_CLOSED_WON');
  const historique = (await api.get(`/api/v1/dossiers/${id}/status-history`)).content as { toStatus: string; userId: string }[];
  expect(historique.map(h => h.toStatus).reverse()).toEqual(['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON']);
  // Chaque changement porte l'agent connecté.
  expect(new Set(historique.map(h => h.userId))).toEqual(new Set([agent.sub]));
  expect((await api.get(`/api/v1/dossiers/${id}/deal`)).sale.finalPrice).toBe(1180000);
  const rendezVous = await api.get(`/api/v1/appointments?dossierId=${id}`);
  expect(JSON.stringify(rendezVous)).toContain('Résidence Malabata, Tanger');
  expect(rendezVous.content[0].status).toBe('CANCELLED');
  const appels = await api.get(`/api/v1/dossiers/${id}/calls`);
  expect(JSON.stringify(appels)).toContain('ANSWERED');
  await sansViolationAxe(page, 'main');
});
