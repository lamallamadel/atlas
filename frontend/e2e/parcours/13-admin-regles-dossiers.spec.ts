import { agenceNeuve, connecter, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 13 — Règles des dossiers : l'admin d'une agence neuve personnalise les règles « Achat »
 * (plus de visite directe depuis « Nouveau » ; la qualification réservée aux managers), publie,
 * active : le dossier ne propose plus ce passage. Puis retour aux règles standard.
 */
test('admin : règles des dossiers personnalisées, publiées, actives, puis retour au standard', async ({ page, apiPour }) => {
  const admin = agenceNeuve('PARC-REGLES');
  const api = apiPour(admin);
  const lead = await api.nouveauLead('Acheteur règles');
  const cibles = async () =>
    (await api.get(`/api/v1/dossiers/${lead.id}/transitions`)).transitions.map((t: any) => t.statusCode);
  expect(await cibles()).toContain('CRM_VISIT_PLANNED');

  await connecter(page, admin);
  await page.goto('/pro/dashboard');
  await page.getByRole('navigation').getByRole('link', { name: 'Règles et modèles' }).click();
  await expect(page.getByText('Les règles standard d’Atlas s’appliquent à ce type de dossier.')).toBeVisible();
  await page.getByRole('button', { name: 'Personnaliser les règles' }).click();

  const depuisNouveau = page.getByRole('group', { name: 'Depuis « Nouveau »' });
  await depuisNouveau.getByRole('checkbox', { name: /^Nouveau → Visite/ }).uncheck();
  await page.getByRole('combobox', { name: /^Qui peut faire Nouveau → Qualifi/ }).selectOption('MANAGERS');
  await sansViolationAxe(page, 'main');
  await page.getByRole('button', { name: 'Enregistrer le brouillon' }).click();
  await page.getByRole('button', { name: 'Publier' }).click();
  await page.getByRole('button', { name: 'Activer pour l’agence' }).click();
  await expect(page.getByText(/Les règles de l’agence s’appliquent \(version \d+\)/)).toBeVisible();

  // Le dossier suit les nouvelles règles.
  expect(await cibles()).not.toContain('CRM_VISIT_PLANNED');
  const versions = (await api.get('/api/v1/workflow/definitions?caseType=CRM_LEAD_BUY')).content;
  const active = versions.find((v: any) => v.isActive);
  expect(active).toMatchObject({ isPublished: true, caseType: 'CRM_LEAD_BUY' });
  const qualif = active.transitionsJson.find((t: any) => t.fromState === 'CRM_NEW' && t.toState === 'CRM_QUALIFIED');
  expect(qualif.allowedRoles).toEqual(['MANAGER', 'ADMIN', 'SUPER_ADMIN']);

  // Retour au standard.
  await page.getByRole('button', { name: 'Revenir aux règles standard' }).click();
  await page.getByRole('button', { name: 'Oui, revenir au standard' }).click();
  await expect(page.getByText('Les règles standard d’Atlas s’appliquent à ce type de dossier.')).toBeVisible();
  expect(await cibles()).toContain('CRM_VISIT_PLANNED');
  await sansViolationAxe(page, 'main');
});
