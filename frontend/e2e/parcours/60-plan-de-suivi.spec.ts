import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 60 — Plan de suivi proposé, lu, écarté (SF-33, lot 5.1 ; EX-AGT-060, 061, 072 ;
 * CA-AGT-028, 029). Agence PARC-SUIVI (seed db/e2e/V905) : WhatsApp branché, un modèle approuvé, deux
 * acheteurs sans nouvelles depuis le 1er décembre qui acceptent le suivi de leur demande. L'administrateur
 * allume « Suivi des leads » ; le passage des clients silencieux propose un plan par dossier, sans
 * brouillon de relance. « Relances et visites » liste les plans à valider, la fiche du dossier montre
 * les trois étapes autorisées et leurs textes, puis le manager écarte le plan : rien n'est parti, et le plan
 * reste lisible sur la fiche. Chaque état est relu auprès du serveur.
 *
 * Le passage des clients silencieux n'a pas d'entrée HTTP : le profil des parcours le fait passer
 * toutes les cinq secondes (`atlas.ai.queue.silent-cron`). Le parcours prend le premier plan
 * proposé : repris après une interruption, il trouve celui du second dossier.
 */
const ORG = 'PARC-SUIVI';
const membre = (sub: string, role: string) => ({
  group: 'Parcours', label: ORG, sub, name: `Membre ${role}`, roles: [role], orgId: ORG, email: `${sub}@parc-suivi.test`,
}) as unknown as DemoAccount;

interface Etape { position: number; delayDays: number; channel: string; templateName: string; text: string; status: string }
interface Plan { id: number; dossierId: number; clientName: string; status: string; stoppedByName: string | null; steps: Etape[] }

test('plan de suivi : proposé au client silencieux, lu sur le dossier, écarté sans rien envoyer', async ({ page, apiPour }) => {
  test.setTimeout(180_000);
  const manager = membre('parc-suivi-manager', 'MANAGER');
  const api = apiPour(manager);
  const plans = async (status: string) => (await api.get<{ enabled: boolean; plans: Plan[] }>(`/api/v1/follow-up-plans?status=${status}`)).plans;

  await apiPour(membre('parc-suivi-admin', 'ADMIN')).send('PUT', '/api/v1/agents/follow_up', { enabled: true });
  await expect.poll(async () => (await plans('proposed')).length, { timeout: 60_000, intervals: [2_000] }).toBeGreaterThan(0);
  const plan = (await plans('proposed'))[0];
  expect(plan.steps.map(s => [s.delayDays, s.channel, s.templateName, s.status])).toEqual([
    [1, 'WHATSAPP', 'lead_follow_up_1', 'PLANNED'],
    [3, 'WHATSAPP', 'lead_follow_up_2', 'PLANNED'],
    [14, 'WHATSAPP', 'lead_follow_up_last', 'PLANNED'],
  ]);
  // Un plan, pas de brouillon de relance dans la file de l'IA pour ce dossier.
  const file = await api.get<{ proposals: { kind: string }[] }>(`/api/v1/dossiers/${plan.dossierId}/ai-proposals`);
  expect(file.proposals.filter(p => p.kind === 'FOLLOW_UP')).toEqual([]);

  // « Relances et visites » : le dossier n'est suivi par personne, il est dans « Toute l'agence ».
  await connecter(page, manager);
  await page.goto('/pro/relances');
  await expect(page.getByText('Rien ne vous attend')).toBeVisible();
  await page.getByRole('button', { name: 'Toute l\'agence' }).click();
  await expect(page.getByTestId('section-PLANS').getByRole('heading', { name: /Plans de suivi à valider/ })).toBeVisible();
  const ligne = page.getByTestId(`plan-${plan.id}`);
  await expect(ligne.getByText('3 messages : J+1, J+3 et J+14 par WhatsApp')).toBeVisible();
  await sansViolationAxe(page, 'main');

  // La fiche du dossier : les étapes, leur texte, et la règle affichée.
  await ligne.getByRole('link', { name: `Voir le plan de suivi de ${plan.clientName}` }).click();
  await expect(page).toHaveURL(new RegExp(`/pro/dossiers/${plan.dossierId}\\?onglet=ia`));
  const carte = page.getByRole('region', { name: 'Plan de suivi' });
  await expect(carte.getByText('Proposé', { exact: true })).toBeVisible();
  await expect(carte.getByText('Rien ne part avant la validation du plan entier.')).toBeVisible();
  await expect(carte.getByText(plan.steps[0].text)).toBeVisible();
  await expect(carte.getByText('lead_follow_up_last')).toBeVisible();
  await sansViolationAxe(page, 'main');

  // Garder, puis écarter : la confirmation dit ce qui se passe ensuite.
  await carte.getByRole('button', { name: 'Écarter' }).click();
  const dialogue = page.getByRole('dialog');
  await expect(dialogue.getByText('Écarter ce plan de suivi ?')).toBeVisible();
  await sansViolationAxe(page, '[role="dialog"]');
  await dialogue.getByRole('button', { name: 'Garder le plan' }).click();
  await expect(dialogue).toBeHidden();
  expect((await plans('proposed')).map(p => p.id)).toContain(plan.id);

  await carte.getByRole('button', { name: 'Écarter' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Écarter le plan' }).click();
  await expect(page.getByRole('alert').filter({ hasText: 'Plan écarté. Rien n’est parti.' })).toBeVisible();
  await expect(carte.getByText(/Plan écarté par Membre MANAGER/)).toBeVisible();
  await expect(carte.getByRole('button', { name: 'Écarter' })).toHaveCount(0);
  await sansViolationAxe(page, 'main');

  const ecarte = (await plans('dismissed')).find(p => p.id === plan.id);
  expect(ecarte?.stoppedByName).toBe('Membre MANAGER');
  // Aucune étape n'est partie : elles gardent l'état « prévue » d'un plan jamais validé.
  expect(ecarte?.steps.map(s => s.status)).toEqual(['PLANNED', 'PLANNED', 'PLANNED']);
  expect((await plans('proposed')).map(p => p.id)).not.toContain(plan.id);
  // Rejoué : le serveur refuse, rien ne change.
  expect((await api.raw('POST', `/api/v1/follow-up-plans/${plan.id}/dismiss`)).status()).toBe(409);

  // Sur l’autre dossier, vérifier la validation unique et l’arrêt avant la première échéance.
  await expect.poll(async () => (await plans('proposed')).length).toBeGreaterThan(0);
  const second = (await plans('proposed'))[0];
  await page.goto(`/pro/dossiers/${second.dossierId}?onglet=ia`);
  await carte.getByRole('button', { name: 'Modifier le message J+1', exact: true }).click();
  await carte.getByLabel('Texte à envoyer').fill('Votre recherche est-elle toujours en cours ?');
  await carte.getByRole('button', { name: 'Enregistrer' }).click();
  await expect(carte.getByText('Votre recherche est-elle toujours en cours ?')).toBeVisible();
  await carte.getByRole('button', { name: 'Valider le plan' }).click();
  await expect(carte.getByRole('button', { name: 'Arrêter le plan' })).toBeVisible();
  expect((await api.raw('POST', `/api/v1/follow-up-plans/${second.id}/validate`)).status()).toBe(409);
  await page.setViewportSize({width: 390, height: 844});
  await sansViolationAxe(page, 'main');
  await carte.getByRole('button', { name: 'Arrêter le plan' }).click();
  await expect(carte.getByText('Arrêt demandé par un membre.')).toBeVisible();
  expect((await plans('stopped')).some(p => p.id === second.id)).toBe(true);

  // Le dossier libre est partagé ; dès qu'un collègue le prend, son plan ne l'est plus.
  const admin = apiPour(membre('parc-suivi-admin', 'ADMIN'));
  const agent = apiPour(membre('parc-suivi-agent', 'AGENT'));
  const collegue = apiPour(membre('parc-suivi-collegue', 'AGENT'));
  const dossier = `/api/v1/dossiers/${plan.dossierId}`;
  await admin.send('PUT', '/api/v1/team/settings', { restrictAgentsToOwnDossiers: true });
  try {
    expect((await agent.get(`${dossier}/follow-up-plan`)).plan.id).toBe(plan.id);
    await collegue.send('POST', `${dossier}/claim`);
    expect((await collegue.get(`${dossier}/follow-up-plan`)).plan.id).toBe(plan.id);
    expect((await agent.raw('GET', `${dossier}/follow-up-plan`)).status()).toBe(404);
  } finally {
    await admin.send('PUT', '/api/v1/team/settings', { restrictAgentsToOwnDossiers: false });
  }
});
