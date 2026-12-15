import { agenceNeuve, choisir, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 8 — Admin d'une agence neuve (hors démo) : essai → offre annuelle Essentiel + 1 utilisateur
 * → facture à régler par virement (RIB affiché) → l'équipe Atlas marque le virement reçu →
 * l'agence est active jusqu'à la fin de la période facturée.
 */
test('admin : essai → offre → virement → paiement marqué par la plateforme', async ({ page, browser, apiPour }) => {
  const admin = agenceNeuve('PARC-ABO');
  const api = apiPour(admin);
  await connecter(page, admin);
  await page.goto('/pro/parametres/abonnement');
  const abonnement = page.getByRole('region', { name: 'Abonnement' });
  await expect(abonnement).toContainText('Essai gratuit : 14 jours restants');
  await sansViolationAxe(page, 'main');

  await choisir(abonnement, 'Durée de l’abonnement', 'Annuel −20 %');
  await choisir(abonnement, 'Palier', 'Essentiel', false);
  await abonnement.getByRole('button', { name: 'Un utilisateur de plus' }).click();
  await expect(abonnement.getByRole('spinbutton', { name: 'Utilisateurs en plus' })).toHaveValue('1');
  // (690 × 12 + 99 × 12) × 0,8 = 7 574,40 HT ; TVA 20 % → 9 089,28 TTC
  await expect(abonnement).toContainText('7 574,40 MAD');
  await expect(abonnement).toContainText('9 089,28 MAD TTC');
  await abonnement.getByRole('button', { name: 'Recevoir la facture' }).click();

  const facture = abonnement.getByRole('heading', { name: /^Facture ATL-\d{4}-\d{5} à régler$/ });
  await expect(facture).toBeVisible();
  const numero = (await facture.textContent())!.match(/ATL-\d{4}-\d{5}/)![0];
  await expect(abonnement).toContainText('000 000 0000000000000000 00');
  await expect(abonnement.getByRole('table', { name: 'Factures de l’abonnement' }).getByRole('row', { name: new RegExp(numero) }))
    .toContainText('À payer');

  const avant = await api.get('/api/v1/billing/subscription');
  expect(avant).toMatchObject({ state: 'TRIAL', plan: 'ESSENTIEL', period: 'ANNUAL', method: 'TRANSFER', extraUsers: 1, seats: 4 });
  const ouverte = (await api.get('/api/v1/billing/invoices')).find((f: any) => f.number === numero);
  expect(ouverte).toMatchObject({ status: 'OPEN', amountTtcCents: 908928, method: 'TRANSFER' });

  // L'agence ne peut pas se déclarer payée elle-même.
  expect((await api.raw('POST', `/api/v1/admin/billing/invoices/${ouverte.id}/paid`, {})).status()).toBe(403);

  // Équipe Atlas : rapprochement du virement.
  const plateforme = await (await browser.newContext()).newPage();
  await connecter(plateforme, 'demo-superadmin');
  await plateforme.goto('/plateforme/abonnements');
  const ligne = plateforme.getByRole('table', { name: 'Abonnements des agences' }).getByRole('row').filter({ hasText: admin.orgId });
  await ligne.getByRole('button', { name: `Virement reçu pour la facture ${numero}` }).click();
  await ligne.getByRole('button', { name: 'Confirmer' }).click();
  await expect(ligne.getByText('Indiquez la référence du virement reçu.')).toBeVisible();
  await ligne.getByLabel('Référence du virement').fill(`VIR-${numero}`);
  await ligne.getByRole('button', { name: 'Confirmer' }).click();
  await expect(plateforme.getByText(`Virement enregistré pour ${admin.orgId}.`, { exact: true })).toBeVisible();
  await expect(ligne).not.toContainText('Essai gratuit');
  await sansViolationAxe(plateforme, 'main');

  const apres = await api.get('/api/v1/billing/subscription');
  expect(apres.state).toBe('ACTIVE');
  expect(apres.openInvoice).toBeNull();
  expect(apres.coveredUntil).toMatch(/^2027-12-2/);
  expect((await api.get('/api/v1/billing/invoices')).find((f: any) => f.number === numero).status).toBe('PAID');

  // L'agence voit l'abonnement payé et la facture réglée.
  await page.reload();
  await expect(abonnement).toContainText(/Abonnement Essentiel payé jusqu’au \d+ décembre 2027/);
  await expect(abonnement.getByRole('table', { name: 'Factures de l’abonnement' }).getByRole('row', { name: new RegExp(numero) }))
    .toContainText('Payée');
  await sansViolationAxe(page, 'main');
});
