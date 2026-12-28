import { createHmac } from 'node:crypto';
import { fauxBrainAssistant } from './faux-brain-assistant';
import { allumerIa, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 32 — Agent de l'agence PARC-WA (WhatsApp branché, seed db/e2e/V904) : Atlas IA sur
 * WhatsApp. Il relie son numéro en envoyant depuis son téléphone le code affiché (le message reçu
 * est simulé comme un webhook signé de Meta), pose une question par WhatsApp, retrouve la réponse dans
 * ses conversations, coche « par WhatsApp » pour le brief, puis délie le numéro.
 */
const ORG = 'PARC-WA';
const TELEPHONE = '212600000032';

test('agent : relier son WhatsApp par code, puis questionner Atlas IA par WhatsApp', async ({ page, apiPour, request }) => {
  const brain = await fauxBrainAssistant();
  try {
    const agent = await connecter(page, {
      group: 'Parcours', label: ORG, sub: 'parc-wa-agent', name: 'Nadia Parcours', roles: ['AGENT'], orgId: ORG, email: 'nadia@parc-wa.test',
    } as never);
    const api = apiPour(agent);
    await allumerIa(apiPour, agent);
    // Comme Meta : pas d'X-Org-Id, l'agence vient du numéro qui reçoit, et le corps est signé avec
    // la clé secrète de l'application (seed V904).
    const recu = (texte: string) => {
      const corps = JSON.stringify({
        object: 'whatsapp_business_account',
        entry: [{ id: '1', changes: [{ field: 'messages', value: {
          messaging_product: 'whatsapp',
          metadata: { display_phone_number: '212522000032', phone_number_id: 'pn-parcours-wa' },
          contacts: [{ profile: { name: 'Nadia' }, wa_id: TELEPHONE }],
          messages: [{ from: TELEPHONE, id: `wamid.parcours-${Date.now()}-${Math.random()}`, timestamp: String(Math.floor(Date.now() / 1000)), type: 'text', text: { body: texte } }],
        } }] }],
      });
      const signature = 'sha256=' + createHmac('sha256', 'verification-factice').update(corps).digest('hex');
      return request.post('/api/v1/webhooks/whatsapp/inbound', {
        headers: { 'Content-Type': 'application/json', 'X-Hub-Signature-256': signature },
        data: corps,
      });
    };

    // État de départ, même après un passage interrompu : numéro délié, brief coupé.
    await api.raw('DELETE', '/api/v1/assistant/whatsapp');
    await api.send('PUT', '/api/v1/assistant/schedules/BRIEF', { enabled: false, email: true, whatsapp: false });

    await page.goto('/pro/assistant/programmees');
    const carte = page.getByRole('region', { name: 'Atlas IA sur WhatsApp' });
    await carte.getByRole('button', { name: 'Relier mon WhatsApp' }).click();
    const message = carte.getByLabel('Message à envoyer');
    await expect(message).toHaveText(/ATLAS \d{6}/);
    await sansViolationAxe(page, 'main');

    // Un message non signé est refusé, même avec l'identifiant de l'agence : il ne relie rien.
    const faux = await request.post('/api/v1/webhooks/whatsapp/inbound', {
      headers: { 'X-Org-Id': ORG, 'Content-Type': 'application/json' },
      data: { object: 'whatsapp_business_account', entry: [] },
    });
    expect(faux.status()).toBe(401);

    // Le code part du téléphone de l'agent.
    expect((await recu((await message.textContent())!.trim())).ok()).toBe(true);
    await expect(carte.getByText(/Relié : \+212 ••• •• 00 32/)).toBeVisible();

    // Une question par WhatsApp : la réponse est rangée dans ses conversations.
    const nom = `Parcours WhatsApp ${Date.now()}`;
    await api.nouveauLead(nom);
    expect((await recu(`Où en est « ${nom} » ?`)).ok()).toBe(true);
    // Les questions WhatsApp d'une même journée suivent la même conversation : on lit son dernier message.
    await expect.poll(async () => {
      const [conversation] = await api.get('/api/v1/assistant/conversations');
      if (!conversation) return '';
      const detail = await api.get(`/api/v1/assistant/conversations/${conversation.id}`);
      return detail.messages.at(-1).content as string;
    }).toContain(nom);
    expect(brain.turns.length).toBeGreaterThan(0);

    // Le brief aussi par WhatsApp.
    await page.getByRole('checkbox', { name: 'Brief du matin' }).locator('xpath=ancestor::label[1]').click();
    const parWhatsApp = page.getByRole('listitem').filter({ hasText: 'Brief du matin' }).getByRole('checkbox', { name: /Recevoir aussi par WhatsApp/ });
    await parWhatsApp.check();
    await expect.poll(async () =>
      (await api.get('/api/v1/assistant/schedules')).find((s: { kind: string }) => s.kind === 'BRIEF').whatsapp).toBe(true);
    await sansViolationAxe(page, 'main');

    // Délier : la carte repropose de relier.
    await carte.getByRole('button', { name: 'Délier ce numéro' }).click();
    await expect(carte.getByRole('button', { name: 'Relier mon WhatsApp' })).toBeVisible();
    expect((await api.get('/api/v1/assistant/whatsapp')).linked).toBe(false);
  } finally {
    await brain.close();
  }
});
