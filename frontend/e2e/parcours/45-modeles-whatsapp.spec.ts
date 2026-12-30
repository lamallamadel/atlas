import { createHmac } from 'node:crypto';
import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { fauxMeta } from './faux-meta';
import { connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 45 — Agence PARC-WA (WhatsApp branché, seed db/e2e/V904) : un manager écrit un modèle,
 * l'envoie à Meta (faux), Meta l'approuve par un message signé, puis l'agent l'envoie depuis le
 * dossier d'un client qui n'a jamais écrit. Il ne tape rien : Atlas complète le texte.
 */
const ORG = 'PARC-WA';
const membre = (sub: string, role: string) => ({
  group: 'Parcours', label: ORG, sub, name: `Membre ${role}`, roles: [role], orgId: ORG, email: `${sub}@parc-wa.test`,
}) as unknown as DemoAccount;

test('modèle WhatsApp : écrit par le manager, approuvé par Meta, envoyé par l’agent', async ({ page, browser, apiPour, request }) => {
  const meta = await fauxMeta();
  try {
    const titre = `Papiers ${Date.now().toString(36)}`;
    await connecter(page, membre('parc-wa-manager', 'MANAGER'));
    await page.goto('/pro/parametres/modeles-whatsapp');
    await page.getByRole('button', { name: 'Nouveau modèle' }).click();
    await page.getByLabel('Titre').fill(titre);
    const texte = page.getByLabel('Message en français');
    await texte.fill('Bonjour ');
    await page.getByRole('button', { name: '+ Prénom du client' }).click();
    await expect(texte).toHaveValue('Bonjour [Prénom du client]');
    await expect(page.getByText(/commence ou finit par une partie variable/)).toBeVisible();
    await expect(texte).toBeFocused();
    await page.keyboard.type(', il nous manque un papier.');
    await expect(page.getByTestId('wa-template-text')).toHaveText(/^Bonjour (?!\[).+, il nous manque un papier\.$/);
    await sansViolationAxe(page, 'main');
    await page.getByRole('button', { name: 'Envoyer à Meta' }).click();

    const fiche = page.getByRole('region', { name: titre });
    await expect(fiche.getByText('En attente de Meta')).toBeVisible();
    expect(meta.modeles).toHaveLength(1);
    expect(meta.modeles[0].components[0].text).toBe('Bonjour {{1}}, il nous manque un papier.');
    expect(meta.modeles[0].components[0].example.body_text[0]).toHaveLength(1);

    // Meta approuve : message signé, sans numéro ni agence.
    const corps = JSON.stringify({ object: 'whatsapp_business_account', entry: [{ id: '320032', changes: [{
      field: 'message_template_status_update',
      value: { event: 'APPROVED', message_template_id: meta.modeles[0].id, message_template_name: meta.modeles[0].name, message_template_language: 'fr', reason: 'NONE' },
    }] }] });
    const signe = (cle: string) => request.post('/api/v1/webhooks/whatsapp/inbound', {
      headers: { 'Content-Type': 'application/json', 'X-Hub-Signature-256': 'sha256=' + createHmac('sha256', cle).update(corps).digest('hex') },
      data: corps,
    });
    expect((await signe('mauvaise-cle')).status()).toBe(401);
    expect((await signe('verification-factice')).ok()).toBe(true);
    await page.reload();
    await expect(fiche.getByText('Prêt', { exact: true })).toBeVisible();
    await sansViolationAxe(page, 'main');

    // L'agent, dans le dossier d'un client qui n'a jamais écrit sur WhatsApp.
    const agent = membre('parc-wa-agent', 'AGENT');
    const api = apiPour(agent);
    const dossier = await api.send('POST', '/api/v1/dossiers', {
      leadName: 'Imane Parcours', leadPhone: '+2126' + String(Date.now()).slice(-8), leadSource: 'WEBSITE', caseType: 'CRM_LEAD_BUY',
    });
    await api.send('POST', '/api/v1/consentements', { dossierId: dossier.id, channel: 'WHATSAPP', consentType: 'TRANSACTIONNEL', status: 'GRANTED' });
    expect((await api.raw('GET', '/api/whatsapp/templates')).status()).toBe(403);

    const contexte = await browser.newContext();
    try {
      const p = await contexte.newPage();
      await connecter(p, agent);
      await p.goto(`/pro/dossiers/${dossier.id}?echanges=whatsapp`);
      await expect(p.getByText(/dans les dernières 24 h : WhatsApp n’accepte qu’un modèle/)).toBeVisible();
      await expect(p.getByLabel('Message WhatsApp')).toHaveCount(0);
      await p.getByRole('button', { name: 'Choisir un modèle' }).click();
      const choix = p.getByRole('dialog');
      await choix.getByRole('radio', { name: titre }).check();
      await expect(choix.getByTestId('wa-template-text')).toHaveText('Bonjour Imane, il nous manque un papier.');
      await sansViolationAxe(p, '[role="dialog"]');
      await choix.getByRole('button', { name: 'Envoyer le modèle' }).click();
      await expect(choix).toHaveCount(0);
      await expect(p.getByText('Bonjour Imane, il nous manque un papier.').first()).toBeVisible();
      await sansViolationAxe(p, 'main');
    } finally {
      await contexte.close();
    }

    const options = await api.get(`/api/v1/dossiers/${dossier.id}/whatsapp/templates`);
    const envoye = options.find((o: any) => o.title === titre);
    expect(envoye.blockers.join(' ')).toMatch(/aujourd/);
  } finally {
    await meta.close();
  }
});
