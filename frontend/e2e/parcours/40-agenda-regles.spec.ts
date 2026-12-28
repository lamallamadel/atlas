import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { agenceNeuve, choisir, connecter, creneauLibre, expect, sansViolationAxe, test } from './support';

/** Nombre de clics sur « Suivant » pour passer de la semaine en cours à celle du jour donné. */
function semainesAvant(jour: string): number {
  const lundi = (d: Date) => { d.setHours(12, 0, 0, 0); d.setDate(d.getDate() - ((d.getDay() + 6) % 7)); return d.getTime(); };
  return Math.round((lundi(new Date(`${jour}T12:00:00`)) - lundi(new Date())) / (7 * 86_400_000));
}

/**
 * Parcours 40 — Agenda : une agente planifie depuis l'agenda pour un client qu'elle cherche, le
 * doublon est refusé sans perdre sa saisie, elle bloque un créneau personnel. Son collègue ne voit
 * que « Occupé », à l'écran comme dans la réponse du serveur, et ne peut rien y changer.
 */
test('agents : rendez-vous depuis l’agenda, doublon refusé, collègue « Occupé »', async ({ page, browser, apiPour }) => {
  const admin = agenceNeuve('PARC-REGLES');
  const membre = (nom: string) =>
    ({ ...admin, sub: `${admin.orgId.toLowerCase()}-${nom}`, name: `${nom} ${admin.orgId}`, roles: ['AGENT'] }) as DemoAccount;
  const [ines, amine] = [membre('ines'), membre('amine')];
  const api = apiPour(ines);
  const lead = await api.nouveauLead('Cliente Agenda');
  const { jour, heure } = await creneauLibre(api);

  await connecter(page, ines);
  await page.goto('/pro/calendar');
  const planifier = async () => {
    await page.getByRole('button', { name: 'Nouveau rendez-vous' }).click();
    const form = page.getByRole('dialog', { name: 'Planifier un rendez-vous' });
    await form.getByRole('textbox', { name: 'Client' }).fill(lead.leadName);
    await form.getByRole('list', { name: 'Clients trouvés' }).getByRole('button', { name: new RegExp(lead.leadName) }).click();
    await form.getByLabel('Date', { exact: true }).fill(jour);
    await form.getByLabel('Heure', { exact: true }).fill(heure);
    await form.getByRole('textbox', { name: 'Lieu' }).fill('Résidence Discrète');
    return form;
  };

  // 1. Le rendez-vous est pris, puis le même est refusé : la saisie reste.
  const premier = await planifier();
  await expect(premier.getByLabel('Assigné à')).toHaveCount(0);
  await sansViolationAxe(page, '[role="dialog"]');
  await premier.getByRole('button', { name: 'Planifier', exact: true }).click();
  await expect(premier).toBeHidden();
  const second = await planifier();
  await second.getByRole('button', { name: 'Planifier', exact: true }).click();
  await expect(second.getByRole('alert')).toBeVisible();
  await expect(second.getByRole('textbox', { name: 'Lieu' })).toHaveValue('Résidence Discrète');
  await second.getByRole('button', { name: 'Fermer', exact: true }).last().click();
  const pris = (await api.get(`/api/v1/appointments?dossierId=${lead.id}`)).content;
  expect(pris).toHaveLength(1);

  // 2. Un créneau personnel, le soir : aucun client demandé.
  await page.getByRole('button', { name: 'Nouveau rendez-vous' }).click();
  const perso = page.getByRole('dialog');
  await choisir(perso, 'Pour', 'Personnel');
  await perso.getByRole('textbox', { name: 'Titre' }).fill('Médecin');
  await perso.getByLabel('Début', { exact: true }).fill(jour);
  await perso.getByLabel('Heure de début', { exact: true }).fill('19:30');
  await perso.getByLabel('Fin', { exact: true }).fill(jour);
  await perso.getByLabel('Heure de fin', { exact: true }).fill('20:30');
  await perso.getByRole('button', { name: 'Bloquer ce créneau' }).click();
  await expect(perso).toBeHidden();

  // 3. Son collègue : deux heures occupées, rien d'autre.
  const chezAmine = await (await browser.newContext()).newPage();
  await connecter(chezAmine, amine);
  await chezAmine.goto('/pro/calendar');
  await chezAmine.getByRole('button', { name: 'Toute l’agence' }).click();
  for (let i = semainesAvant(jour); i > 0; i--) await chezAmine.getByRole('button', { name: 'Suivant' }).click();
  await expect(chezAmine.locator('full-calendar').getByText(/^Occupé/)).toHaveCount(2);
  await expect(chezAmine.locator('main')).not.toContainText(/Cliente Agenda|Résidence Discrète|Médecin/);
  await sansViolationAxe(chezAmine, 'main');

  const vu = await apiPour(amine).raw('GET', `/api/v1/agenda?from=${jour}T00:00:00&to=${jour}T23:59:00`);
  expect(vu.status()).toBe(200);
  expect(await vu.text()).not.toMatch(/Cliente|Discrète|Médecin|appointment|blockId/);
  expect((await apiPour(amine).raw('PUT', `/api/v1/appointments/${pris[0].id}`, { status: 'CANCELLED' })).status()).toBe(403);
  await chezAmine.context().close();
});
