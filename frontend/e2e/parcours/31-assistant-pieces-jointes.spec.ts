import { fauxBrainAssistant } from './faux-brain-assistant';
import { allumerIa, agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 31 — Administrateur d'une agence neuve : pièce jointe à Atlas IA. Il joint un PDF par le
 * trombone ; la question part avec le fichier, la réponse le nomme, et seul le nom reste dans la
 * conversation (le contenu n'est gardé nulle part). Un tableur est refusé avant tout envoi.
 */
test('administrateur : un PDF joint à une question, lu puis oublié', async ({ page, apiPour }) => {
  const brain = await fauxBrainAssistant();
  try {
    const admin = await connecter(page, agenceNeuve('PARC-PJ'));
    const api = apiPour(admin);
    await allumerIa(apiPour, admin, true);

    await page.goto('/pro/dashboard');
    await page.getByRole('button', { name: /Demander à Atlas/ }).click();
    const panneau = page.getByRole('dialog', { name: 'Atlas IA' });
    const joindre = panneau.getByRole('button', { name: 'Joindre un PDF ou une photo' });

    // Un tableur est refusé à l'écran.
    let choix = page.waitForEvent('filechooser');
    await joindre.click();
    await (await choix).setFiles({ name: 'budget.xlsx', mimeType: 'application/vnd.ms-excel', buffer: Buffer.from('PK') });
    await expect(panneau.getByRole('alert')).toContainText('Atlas IA lit les PDF et les photos');
    expect(brain.turns).toHaveLength(0);

    choix = page.waitForEvent('filechooser');
    await joindre.click();
    await (await choix).setFiles({ name: 'mandat.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.7 mandat exclusif') });
    const joints = panneau.getByRole('list', { name: 'Fichiers joints à la question' });
    await expect(joints).toContainText('mandat.pdf');
    await sansViolationAxe(page, '[role="dialog"]');

    await panneau.getByLabel('Votre question').fill('Quelle est la durée de ce mandat ?');
    await panneau.getByRole('button', { name: 'Envoyer' }).click();
    await expect(panneau.getByText('J’ai lu « mandat.pdf » (application/pdf) : mandat exclusif de trois mois.')).toBeVisible();
    await expect(panneau.getByRole('list', { name: 'Pièces jointes' })).toContainText('mandat.pdf');
    await expect(joints).toHaveCount(0);
    expect(brain.turns[0].messages.at(-1)?.attachments?.[0].data).toBe(Buffer.from('%PDF-1.7 mandat exclusif').toString('base64'));
    await sansViolationAxe(page, '[role="dialog"]');

    // Seul le nom reste avec la question.
    const [conversation] = await api.get('/api/v1/assistant/conversations');
    const detail = await api.get(`/api/v1/assistant/conversations/${conversation.id}`);
    expect(detail.messages[0].attachments).toEqual([{ name: 'mandat.pdf', kind: 'PDF', size: 24 }]);
    expect(JSON.stringify(detail)).not.toContain(Buffer.from('%PDF-1.7 mandat exclusif').toString('base64'));
  } finally {
    await brain.close();
  }
});
