import type { Page } from '@playwright/test';
import type { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { Api, agenceNeuve, expect, sansViolationAxe, test } from './support';

/**
 * Agence prête à recevoir par l'assistant du portail : une fiche publique, l'assistant allumé par
 * son administrateur, une annonce en ligne. `verifiee` : Atlas a vérifié l'agence, ses annonces
 * portent le badge « Vérifié Atlas ».
 */
async function agenceAvecAssistant(apiPour: (qui: string | DemoAccount) => Api, prefixe: string, verifiee: boolean) {
  const admin = agenceNeuve(prefixe);
  const api = apiPour(admin);
  const agence = `Agence ${admin.orgId}`;
  await api.send('PUT', '/api/v1/agency/identity', { name: agence, city: 'Tanger', phone: '0539000000' });
  await api.send('PUT', '/api/v1/agents/portal', { enabled: true });
  if (verifiee) await apiPour('demo-moderateur').send('PUT', `/api/v1/admin/agencies/${admin.orgId}/verification`, { verified: true });
  const annonce = await api.annoncePubliee(`Appartement Assistant ${admin.orgId}`);
  return { admin, api, agence, annonce };
}

/** La fenêtre de l'assistant : la fiche d'une annonce a d'autres dialogues (contact, signalement). */
const fenetreDe = (page: Page) => page.getByRole('dialog', { name: /Assistant|مساعد/ });

/** Rien ne dépasse de l'écran : ni la page, ni la fenêtre. */
async function sansDebordement(page: Page): Promise<void> {
  const largeurs = await page.evaluate(() => ({ page: document.documentElement.scrollWidth, ecran: document.documentElement.clientWidth }));
  expect(largeurs.page, 'la page ne défile pas de côté').toBeLessThanOrEqual(largeurs.ecran);
  const bords = await fenetreDe(page).evaluate(e => {
    const r = e.getBoundingClientRect();
    return { gauche: r.left, droite: r.right, ecran: document.documentElement.clientWidth };
  });
  expect(bords.gauche, 'bord gauche de la fenêtre').toBeGreaterThanOrEqual(0);
  expect(bords.droite, 'bord droit de la fenêtre').toBeLessThanOrEqual(bords.ecran);
}

/**
 * Parcours 52 — Assistant du portail, côté visiteur (SF-33, UC-AGT3 ; CA-AGT-020, 021, 023, 061 ;
 * EX-AGT-041 à 046, 114). Depuis l'accueil, un visiteur cherche un bien avec l'assistant, ouvre
 * l'annonce trouvée, pose ses questions, signale l'annonce, puis demande à être recontacté : la
 * case nomme l'agence, le dossier arrive chez elle avec ce qu'il a demandé. Le signalement et le
 * dossier sont relus auprès du serveur.
 */
test('assistant du portail : chercher, questionner, signaler, être recontacté par l’agence nommée', async ({ browser, apiPour }) => {
  test.setTimeout(180_000);
  const { api, agence, annonce } = await agenceAvecAssistant(apiPour, 'PARC-ASSIST', true);
  const page = await (await browser.newContext()).newPage();

  // 1. Sur l'accueil, la fenêtre dit qui parle : l'assistant automatique d'Atlas, pas une personne (EX-AGT-041, 045).
  await page.goto('/');
  await page.getByRole('button', { name: 'Une question ? L’assistant répond' }).click();
  let fenetre = fenetreDe(page);
  await expect(fenetre.getByRole('heading', { name: 'Assistant du portail' })).toBeVisible();
  await expect(fenetre.getByText('automatique, sans IA', { exact: true })).toBeVisible();
  await expect(fenetre.getByText('assistant automatique d’Atlas, pas une personne')).toBeVisible();

  // 2. La recherche guidée trouve l'annonce de l'agence, avec son badge (EX-AGT-046).
  await fenetre.getByRole('button', { name: 'Chercher un bien' }).click();
  await fenetre.getByRole('button', { name: 'Acheter' }).click();
  await fenetre.getByRole('button', { name: 'Tanger', exact: true }).click();
  await fenetre.getByRole('button', { name: 'Sans limite' }).click();
  await fenetre.getByRole('button', { name: 'Peu importe' }).click();
  const trouvee = fenetre.getByRole('link', { name: new RegExp(annonce.title) });
  await expect(trouvee).toContainText('Vérifié Atlas');
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');

  // 3. L'annonce ouverte, la fenêtre repart sur la fiche et nomme l'annonceur.
  await trouvee.click();
  await expect(page).toHaveURL(new RegExp(`/annonces/${annonce.id}`));
  await expect(page.getByRole('heading', { level: 1, name: annonce.title })).toBeVisible();
  await page.getByRole('button', { name: 'Une question ? L’assistant répond' }).click();
  fenetre = fenetreDe(page);
  await expect(fenetre.getByText(`Je réponds d’après la fiche de cette annonce, publiée par ${agence}.`)).toBeVisible();
  await expect(fenetre.getByText('Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur.')).toBeVisible();

  // 4. Il répond avec la fiche, et ne négocie pas.
  await fenetre.getByRole('button', { name: 'Le prix', exact: true }).click();
  await expect(fenetre.getByText(/^Prix affiché sur la fiche : /)).toBeVisible();
  await fenetre.getByRole('button', { name: 'Le prix est-il négociable ?' }).click();
  await expect(fenetre.getByText('Je ne parle ni de remise ni de négociation : seul l’annonceur peut vous répondre sur le prix.')).toBeVisible();

  // 5. « Être recontacté(e) » reste à portée pendant une nouvelle recherche (EX-AGT-044).
  await fenetre.getByRole('button', { name: 'Chercher un autre bien' }).click();
  await expect(fenetre.getByRole('button', { name: 'Être recontacté(e)' })).toBeVisible();
  await fenetre.getByRole('button', { name: 'Louer' }).click();
  await expect(fenetre.getByRole('button', { name: 'Être recontacté(e)' })).toBeVisible();
  await fenetre.getByRole('button', { name: 'Annuler' }).click();

  // 6. Il signale l'annonce : un motif, rien de la conversation ; le modérateur le reçoit avec son origine (CA-AGT-023).
  await fenetre.getByRole('button', { name: 'Signaler cette annonce' }).click();
  await expect(fenetre.getByText('Rien de cette conversation n’est joint au signalement.')).toBeVisible();
  await expect(fenetre.getByRole('button', { name: 'Envoyer le signalement' })).toBeDisabled();
  await fenetre.getByLabel(/^Motif/).selectOption({ value: 'REPORT_INCORRECT_INFO' });
  await fenetre.getByRole('button', { name: 'Envoyer le signalement' }).click();
  await expect(fenetre.getByText('Signalement envoyé à l’équipe de modération d’Atlas. Merci.')).toBeVisible();
  const file = await apiPour('demo-moderateur').get('/api/v1/admin/reported-listings?view=OPEN');
  const signalee = (file.content ?? file).find((l: any) => l.id === annonce.id || l.annonceId === annonce.id);
  expect(signalee, 'l’annonce est dans la file du modérateur').toBeTruthy();
  expect(signalee.reports.map((r: any) => [r.reasonCode, r.origin])).toEqual([['REPORT_INCORRECT_INFO', 'ASSISTANT']]);

  // 7. Il demande à être recontacté : le rappel, ce qui part, et la case qui nomme l'agence (CA-AGT-021).
  // Le signalement envoyé, la fenêtre revient aux questions de l'annonce.
  await fenetre.getByRole('button', { name: 'Être recontacté(e)' }).click();
  await expect(fenetre.getByText('Ne payez rien avant d’avoir visité le bien.')).toBeVisible();
  await expect(fenetre.getByText(`Votre demande sera transmise à ${agence}, avec vos questions et vos messages sur cette annonce.`)).toBeVisible();
  const accord = fenetre.getByRole('checkbox', { name: `J’accepte d’être recontacté(e) par ${agence} au sujet de ma demande, par téléphone, WhatsApp ou e-mail.` });
  const nom = `Visiteur ${Date.now().toString(36).toUpperCase()}`;
  await fenetre.getByLabel(/^Votre nom/).fill(nom);
  await fenetre.getByLabel(/^Téléphone/).fill('+2126' + String(Date.now()).slice(-8));
  // Sans la case, rien ne part.
  await expect(fenetre.getByRole('button', { name: 'Transmettre ma demande' })).toBeDisabled();
  expect((await api.get('/api/v1/dossiers?page=0&size=5')).totalElements).toBe(0);
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');
  await accord.check();
  await fenetre.getByRole('button', { name: 'Transmettre ma demande' }).click();
  await expect(fenetre.getByText(`C’est transmis à ${agence}. Vous serez recontacté(e) par téléphone, WhatsApp ou e-mail.`)).toBeVisible();
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');

  // 8. L'agence a un dossier, un seul, au nom du visiteur, sur cette annonce.
  const dossiers = await api.get('/api/v1/dossiers?page=0&size=5');
  expect(dossiers.totalElements).toBe(1);
  expect(dossiers.content[0].leadName).toBe(nom);
  expect(dossiers.content[0].annonceId).toBe(annonce.id);
});

/**
 * En arabe, sur un téléphone (CA-AGT-024, 023, 061 ; EX-AGT-047) : la fenêtre se lit de droite à
 * gauche à 390 px, sans violation axe en clair et en sombre, sans rien qui dépasse de l'écran. Une
 * annonce sans badge n'est pas dite « Vérifié Atlas », et la demande part en arabe.
 */
test('assistant du portail en arabe à 390 px : de droite à gauche, sans badge à tort, demande transmise', async ({ browser, apiPour }) => {
  test.setTimeout(180_000);
  const { api, agence, annonce } = await agenceAvecAssistant(apiPour, 'PARC-ASSIST-AR', false);
  const contexte = await browser.newContext({ viewport: { width: 390, height: 844 } });
  await contexte.addInitScript(() => localStorage.setItem('portal_lang', 'ar'));
  const page = await contexte.newPage();

  // 1. La fiche est en arabe ; la fenêtre s'ouvre de droite à gauche et se présente en arabe.
  await page.goto(`/annonces/${annonce.id}`);
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
  await page.getByRole('button', { name: 'سؤال؟ المساعد يجيب' }).click();
  const fenetre = fenetreDe(page);
  await expect(fenetre).toHaveCSS('direction', 'rtl');
  await expect(fenetre.getByText(`أنا المساعد الآلي لـ Atlas، ولست شخصاً. أجيب انطلاقاً من بطاقة هذا الإعلان الذي نشره ${agence}.`)).toBeVisible();
  await expect(fenetre.getByText('Bonjour')).toHaveCount(0);
  // L'agence n'est pas vérifiée : l'assistant ne cite pas le badge.
  await expect(fenetre.getByText('موثّق من Atlas')).toHaveCount(0);
  await sansDebordement(page);
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');

  // 2. Une question de la fiche, puis une recherche : les choix tiennent dans l'écran.
  await fenetre.getByRole('button', { name: 'الثمن', exact: true }).click();
  await expect(fenetre.getByText(/^الثمن المعروض في البطاقة: /)).toBeVisible();
  await fenetre.getByRole('button', { name: 'البحث عن عقار آخر' }).click();
  await fenetre.getByRole('button', { name: 'شراء' }).click();
  await fenetre.getByRole('button', { name: 'جميع المدن' }).click();
  await sansDebordement(page);
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');
  await fenetre.getByRole('button', { name: 'إلغاء' }).click();

  // 3. Le signalement, en arabe ; le modérateur le reçoit avec son origine.
  await fenetre.getByRole('button', { name: 'الإبلاغ عن هذا الإعلان' }).click();
  await fenetre.getByRole('combobox').selectOption({ value: 'REPORT_FRAUD' });
  await sansDebordement(page);
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');
  await fenetre.getByRole('button', { name: 'إرسال البلاغ' }).click();
  await expect(fenetre.getByText('تم إرسال البلاغ إلى فريق الإشراف في Atlas. شكراً.')).toBeVisible();
  const file = await apiPour('demo-moderateur').get('/api/v1/admin/reported-listings?view=OPEN');
  const signalee = (file.content ?? file).find((l: any) => l.id === annonce.id || l.annonceId === annonce.id);
  expect(signalee.reports.map((r: any) => [r.reasonCode, r.origin])).toEqual([['REPORT_FRAUD', 'ASSISTANT']]);

  // 4. Le passage de main : rappel, case qui nomme l'agence, formulaire dans l'écran.
  await fenetre.getByRole('button', { name: 'أريد أن يتم التواصل معي' }).click();
  await expect(fenetre.getByText('لا تدفع أي مبلغ قبل زيارة العقار.')).toBeVisible();
  await expect(fenetre.getByText(`سيُرسَل طلبك إلى ${agence}، مع أسئلتك ورسائلك حول هذا الإعلان.`)).toBeVisible();
  const nom = `زائر ${Date.now().toString(36).toUpperCase()}`;
  await fenetre.getByLabel(/^اسمك/).fill(nom);
  await fenetre.getByRole('textbox', { name: 'البريد الإلكتروني' }).fill(`visiteur.${Date.now().toString(36)}@parcours.test`);
  await fenetre.getByRole('checkbox', { name: `أوافق على أن يتواصل معي ${agence} بخصوص طلبي، عبر الهاتف أو واتساب أو البريد الإلكتروني.` }).check();
  await sansDebordement(page);
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');
  await fenetre.getByRole('button', { name: 'إرسال طلبي' }).click();
  await expect(fenetre.getByText(`تم الإرسال إلى ${agence}. سيتم التواصل معك عبر الهاتف أو واتساب أو البريد الإلكتروني.`)).toBeVisible();
  await sansDebordement(page);
  await sansViolationAxe(page, '[role="dialog"][aria-labelledby="pa-title"]');

  // 5. Le dossier est chez l'agence, au nom du visiteur.
  const dossiers = await api.get('/api/v1/dossiers?page=0&size=5');
  expect(dossiers.totalElements).toBe(1);
  expect(dossiers.content[0].leadName).toBe(nom);
});
