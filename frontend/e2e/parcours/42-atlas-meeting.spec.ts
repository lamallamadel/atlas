import { Page } from '@playwright/test';
import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { fauxLiveKit } from './faux-livekit';
import { agenceNeuve, connecter, creneauLibre, expect, sansViolationAxe, test } from './support';

/** Nombre de clics sur « Suivant » pour passer de la semaine en cours à celle du jour donné. */
function semainesAvant(jour: string): number {
  const lundi = (d: Date) => { d.setHours(12, 0, 0, 0); d.setDate(d.getDate() - ((d.getDay() + 6) % 7)); return d.getTime(); };
  return Math.round((lundi(new Date(`${jour}T12:00:00`)) - lundi(new Date())) / (7 * 86_400_000));
}

async function agendaDuJour(page: Page, jour: string, toute = false): Promise<void> {
  await page.goto('/pro/calendar');
  if (toute) await page.getByRole('button', { name: 'Toute l’agence' }).click();
  for (let i = semainesAvant(jour); i > 0; i--) await page.getByRole('button', { name: 'Suivant' }).click();
}

/**
 * Parcours 42 — Atlas Meeting : la manager déclare le congé d'un agent et planifie une réunion sur
 * deux semaines, où il est signalé absent. Une collègue accepte et la retrouve dans son agenda ; un
 * autre agent n'y lit que « Occupé ». Puis la manager lance une réunion instantanée, entre sans
 * caméra (faux serveur de visio), quitte, et envoie deux actions vers les tâches.
 */
test('équipe : congé, réunion hebdomadaire, agenda, visio, compte rendu et tâches', async ({ page, browser, apiPour, baseURL }) => {
  test.setTimeout(180_000);
  const chef = agenceNeuve('PARC-MEETING', ['MANAGER']);
  const membre = (nom: string) =>
    ({ ...chef, sub: `${chef.orgId.toLowerCase()}-${nom}`, name: `${nom} ${chef.orgId}`, roles: ['AGENT'] }) as DemoAccount;
  const [leila, karim, omar] = [membre('leila'), membre('karim'), membre('omar')];
  // Sans annuaire, l'équipe est celle qui a des dossiers.
  for (const qui of [chef, leila, karim, omar]) await apiPour(qui).nouveauLead('Cliente Meeting');
  const api = apiPour(chef);
  const { jour, heure } = await creneauLibre(api);
  const titre = 'Revue des mandats';

  const visio: string[] = [];
  page.on('request', (r) => { if (/livekit[-_]client/.test(r.url())) visio.push(r.url()); });
  const livekit = await fauxLiveKit(baseURL!);
  try {
    await connecter(page, chef);

    // 1. Le congé de Karim : la manager lit le motif.
    await page.goto('/pro/reunions?onglet=absences');
    await page.getByRole('button', { name: 'Déclarer une absence' }).click();
    const conge = page.getByRole('dialog', { name: 'Déclarer une absence' });
    await conge.getByLabel('Personne').selectOption({ label: karim.name });
    await conge.getByLabel('Premier jour').fill(jour);
    await conge.getByRole('button', { name: 'Déclarer', exact: true }).click();
    await expect(conge).toBeHidden();
    await expect(page.getByRole('main').getByRole('listitem').filter({ hasText: karim.name })).toContainText('Congé');

    // 2. La réunion, deux semaines de suite, avec Karim signalé absent.
    await page.goto('/pro/reunions');
    await page.getByRole('button', { name: 'Planifier', exact: true }).click();
    const form = page.getByRole('dialog', { name: 'Planifier une réunion' });
    await form.getByLabel('Titre').fill(titre);
    await form.getByLabel('Date', { exact: true }).fill(jour);
    await form.getByLabel('Heure', { exact: true }).fill(heure);
    await form.getByLabel('Répétition').selectOption({ label: 'Chaque semaine, pendant 2 semaines' });
    for (const qui of [karim, leila]) await form.locator('label').filter({ hasText: qui.name }).click({ position: { x: 10, y: 12 } });
    await expect(form.getByRole('checkbox', { name: karim.name })).toBeChecked();
    await expect(form.getByText('Absent ce jour-là')).toBeVisible();
    await form.getByLabel('Ordre du jour, un point par ligne').fill('Mandats à renouveler');
    await sansViolationAxe(page, '[role="dialog"]');
    await form.getByRole('button', { name: 'Planifier', exact: true }).click();
    await expect(form).toBeHidden();
    await expect(page.getByRole('main').getByRole('link', { name: titre, exact: true })).toHaveCount(2);
    await sansViolationAxe(page, 'main');
    const prevues = (await api.get('/api/v1/meetings')).content;
    expect(prevues.map((m: { startTime: string; weekly: boolean }) => [m.startTime.slice(11, 16), m.weekly])).toEqual([[heure, true], [heure, true]]);
    expect(prevues[0].startTime.slice(0, 10)).toBe(jour);

    // 3. Leïla accepte et la retrouve dans son agenda ; Omar, pas invité, ne lit que « Occupé ».
    const chezLeila = await (await browser.newContext()).newPage();
    await connecter(chezLeila, leila);
    await chezLeila.goto('/pro/reunions');
    await chezLeila.getByRole('main').getByRole('link', { name: titre, exact: true }).first().click();
    await chezLeila.getByRole('button', { name: 'Accepter' }).click();
    await expect(chezLeila.getByRole('button', { name: 'Accepter' })).toHaveCount(0);
    expect((await apiPour(leila).get(`/api/v1/meetings/${prevues[0].id}`)).meeting.myReply).toBe('ACCEPTED');
    await agendaDuJour(chezLeila, jour);
    await expect(chezLeila.locator('full-calendar').getByText(titre)).toHaveCount(1);
    await chezLeila.context().close();

    const chezOmar = await (await browser.newContext()).newPage();
    await connecter(chezOmar, omar);
    await agendaDuJour(chezOmar, jour, true);
    await expect(chezOmar.locator('full-calendar').getByText(/^Occupé/).first()).toBeVisible();
    await expect(chezOmar.locator('full-calendar').getByText(/Absent/).first()).toBeVisible();
    await expect(chezOmar.locator('main')).not.toContainText(titre);
    await expect(chezOmar.locator('main')).not.toContainText('Congé');
    expect((await apiPour(omar).raw('GET', `/api/v1/meetings/${prevues[0].id}`)).status()).toBe(404);
    await chezOmar.context().close();

    // 4. Réunion instantanée : toute l'équipe est prévenue, l'écran d'entrée s'ouvre.
    await page.goto('/pro/reunions');
    await page.getByRole('button', { name: 'Réunion instantanée' }).click();
    await expect(page).toHaveURL(/\/pro\/reunions\/\d+$/);
    const id = Number(page.url().split('/').pop());
    await expect(page.getByRole('heading', { name: 'Réunion instantanée' })).toBeVisible();
    await expect(page.getByText('Caméra coupée')).toBeVisible();
    await sansViolationAxe(page, 'main');
    await apiPour(karim).send('PUT', `/api/v1/meetings/${id}/reply`, { reply: 'DECLINED' });
    // Rien de la visio n'est téléchargé avant d'entrer.
    expect(visio).toEqual([]);

    await page.getByRole('button', { name: 'Entrer dans la réunion' }).click();
    await expect(page).toHaveURL(/\/salle$/);
    await expect.poll(() => visio.length).toBeGreaterThan(0);
    const { participants } = await api.get(`/api/v1/meetings/${id}`);
    const moi = participants.find((p: { userId: string }) => p.userId === chef.sub).id;
    expect(await livekit.imposteur(moi)).toBe(401);
    expect((await api.get(`/api/v1/meetings/${id}`)).meeting.status).toBe('PLANNED');
    expect(await livekit.entre(moi)).toBe(200);
    expect((await api.get(`/api/v1/meetings/${id}`)).meeting.status).toBe('LIVE');
    await expect(page.getByText('Connexion à la salle…')).toBeVisible();
    await sansViolationAxe(page, 'main');

    // 5. Elle quitte : la réunion reste en cours. Le bouton « Terminer pour tous » demande une vraie
    // liaison (essayée à part avec LiveKit) ; ici la fin passe par la route qu'il appelle.
    await page.getByRole('button', { name: 'Quitter' }).click();
    await page.getByRole('dialog', { name: 'Quitter la réunion ?' }).getByRole('button', { name: 'Quitter', exact: true }).click();
    await expect(page).toHaveURL(/\/pro\/reunions$/);
    await expect(page.getByRole('main').getByRole('listitem').filter({ hasText: 'Réunion instantanée' })).toContainText('En cours');
    await api.send('POST', `/api/v1/meetings/${id}/end`);
    await page.getByRole('link', { name: 'Compte rendu : Réunion instantanée' }).click();
    await expect(page).toHaveURL(/\/compte-rendu$/);
    for (const groupe of ['Présents (1)', 'Excusés (1)', 'Absents (2)']) {
      await expect(page.getByRole('heading', { name: groupe })).toBeVisible();
    }
    // Finie pour tous : la salle est fermée chez LiveKit aussi.
    await expect.poll(() => livekit.ouverte(livekit.creees.at(-1)!)).toBe(false);

    await page.getByLabel('Nouvelle décision').fill('Rappeler chaque propriétaire');
    await page.getByRole('button', { name: 'Noter', exact: true }).click();
    await expect(page.getByRole('button', { name: 'Retirer la décision : Rappeler chaque propriétaire' })).toBeVisible();
    const actions = [`Appeler Mme Idrissi ${id}`, `Refaire les photos ${id}`];
    for (const action of actions) {
      await page.getByLabel('Nouvelle action').fill(action);
      await page.getByLabel('Responsable').selectOption({ label: leila.name });
      await page.getByLabel('Échéance').fill(jour);
      await page.getByRole('button', { name: 'Ajouter l’action' }).click();
      await expect(page.getByRole('button', { name: `Retirer l’action : ${action}` })).toBeVisible();
    }
    await sansViolationAxe(page, 'main');
    await page.getByRole('button', { name: 'Ajouter 2 actions aux tâches' }).click();
    await expect(page.getByText('Dans les tâches', { exact: true })).toHaveCount(2);

    const compteRendu = await api.get(`/api/v1/meetings/${id}`);
    expect(compteRendu.actions.map((a: { sent: boolean }) => a.sent)).toEqual([true, true]);
    for (const a of compteRendu.actions) {
      const tache = await apiPour(leila).get(`/api/v1/tasks/${a.taskId}`);
      expect(tache).toMatchObject({ title: a.title, assignedTo: leila.sub });
      expect(tache.dueDate).toContain(jour);
    }
  } finally {
    await livekit.close();
  }
});
