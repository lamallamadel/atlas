import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { NUMERO, SID, TOKEN, fauxTwilio } from './faux-twilio';
import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 17 — Téléphonie : l'administrateur relie le compte Twilio de l'agence (faux Twilio
 * local) ; l'agent appelle un client depuis le dossier : son téléphone sonne, puis celui du client ;
 * l'appel est noté seul (joint, 3 min).
 */
test('admin relie Twilio, agent appelle depuis le dossier, appel noté', async ({ browser, page, apiPour }) => {
  const twilio = await fauxTwilio();
  try {
    const admin = agenceNeuve('PARC-VOIX');
    const agent = { ...admin, sub: `${admin.orgId.toLowerCase()}-agent`, name: `Agent ${admin.orgId}`, roles: ['AGENT'] } as DemoAccount;
    const lead = await apiPour(admin).nouveauLead('Client appel');
    await apiPour(agent).send('PUT', '/api/v1/me', { phone: '0600 11 22 33', bio: null });

    // Administrateur : Paramètres → Intégrations → Téléphonie.
    await connecter(page, admin);
    await page.goto('/pro/parametres/integrations');
    await page.getByRole('link', { name: 'Téléphonie (Twilio) : Non configuré' }).click();
    const carte = page.getByRole('region', { name: 'Téléphonie (Twilio)' });
    await expect(carte.getByText('Non configuré')).toBeVisible();
    const form = carte.getByRole('form', { name: 'Compte Twilio de l’agence' });
    await form.getByLabel('Account SID').fill(SID);
    await form.getByLabel('Auth Token').fill('mauvais-jeton');
    await form.getByLabel('Numéro de l’agence chez Twilio').fill('0522 00 11 22');
    await form.getByRole('button', { name: 'Vérifier et enregistrer' }).click();
    await expect(form.getByRole('alert')).toContainText('Twilio refuse ces identifiants');
    await form.getByLabel('Auth Token').fill(TOKEN);
    await form.getByRole('button', { name: 'Vérifier et enregistrer' }).click();
    await expect(carte.getByText(`Numéro ${NUMERO}`)).toBeVisible();
    await expect(carte.getByText('Connecté', { exact: true })).toBeVisible();
    await sansViolationAxe(page, 'main');

    // Agent : appel depuis le dossier.
    const ctx = await browser.newContext();
    const agentPage = await ctx.newPage();
    await connecter(agentPage, agent);
    await agentPage.goto(`/pro/dossiers/${lead.id}`);
    const appels = agentPage.getByRole('region', { name: 'Appels' });
    await appels.getByRole('button', { name: 'Appeler avec le numéro de l’agence' }).click();
    await expect(appels.getByRole('status')).toHaveText('Votre téléphone sonne : décrochez pour joindre le client.');
    await expect(appels.getByRole('status')).toHaveText('Appel terminé et noté dans le dossier.', { timeout: 20000 });
    const dernier = agentPage.getByRole('list', { name: 'Derniers appels' }).getByRole('listitem').first();
    await expect(dernier).toContainText('Joint');
    await expect(dernier).toContainText('3 min');
    await sansViolationAxe(agentPage, 'main');
    await ctx.close();

    expect(twilio.dialed[0]).toBe('+212600112233');
    expect(twilio.dialed[1]).toMatch(/^\+2126/);
    const [appel] = await apiPour(admin).get(`/api/v1/dossiers/${lead.id}/calls`);
    expect(appel).toMatchObject({ outcome: 'ANSWERED', durationMinutes: 3, note: 'Appel passé par Atlas (Twilio).' });
  } finally {
    await twilio.close();
  }
});
