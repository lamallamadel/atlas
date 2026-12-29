import { DemoAccount } from '../../src/app/pages/login/demo-accounts';
import { fauxGoogleAgenda } from './faux-google-agenda';
import { agenceNeuve, connecter, creneauLibre, expect, sansViolationAxe, test } from './support';

/**
 * Parcours 16 — Agenda Google : un agent relie son Google Agenda depuis Paramètres → Agenda (faux
 * Google local), revient sur Atlas, voit l'agenda connecté ; son rendez-vous Atlas a été ajouté à
 * l'agenda et ses plages occupées relevées. Puis il le retrouve dans Paramètres → Intégrations et
 * le déconnecte depuis sa carte.
 */
test('agent : Google Agenda connecté, rendez-vous ajouté, plages occupées relevées', async ({ page, apiPour }) => {
  const google = await fauxGoogleAgenda();
  try {
    const admin = agenceNeuve('PARC-AGENDA');
    const agent = { ...admin, sub: `${admin.orgId.toLowerCase()}-agent`, name: `Agent ${admin.orgId}`, roles: ['AGENT'] } as DemoAccount;
    const api = apiPour(admin);
    const lead = await api.nouveauLead('Client agenda');
    const { jour } = await creneauLibre(apiPour(agent));
    await api.send('POST', '/api/v1/appointments', {
      dossierId: lead.id, startTime: `${jour}T10:00:00`, endTime: `${jour}T11:00:00`,
      location: '12 rue de Fès, Tanger', assignedTo: agent.sub, status: 'SCHEDULED',
    });

    await connecter(page, agent);
    await page.goto('/pro/parametres/agenda');
    await expect(page.getByRole('heading', { name: 'Agenda' })).toBeVisible();
    await sansViolationAxe(page, 'main');
    await page.getByRole('button', { name: 'Connecter Google Agenda' }).click();

    await expect(page).toHaveURL(/\/pro\/parametres\/agenda\?agenda=connecte/);
    await expect(page.getByRole('status')).toHaveText('Agenda connecté : vos rendez-vous Atlas y sont ajoutés.');
    await expect(page.getByText('Compte : agent.parcours@gmail.test')).toBeVisible();
    await expect(page.getByText('Connecté', { exact: true })).toBeVisible();
    await sansViolationAxe(page, 'main');

    expect(google.events).toEqual([{ summary: `Rendez-vous Atlas — ${lead.leadName}`, location: '12 rue de Fès, Tanger' }]);
    const etat = await apiPour(agent).get('/api/v1/calendar');
    expect(etat).toMatchObject({ provider: 'GOOGLE', status: 'CONNECTED', eventsPushed: 1, busyBlocks: 1 });
    expect(JSON.stringify(etat)).not.toContain('at-parcours');

    // L'agenda est aussi une application du socle (SF-15) : carte dans Paramètres → Intégrations,
    // déconnexion avec le choix de garder ce qui a été rattaché (gardé par défaut).
    // Le catalogue range la tuile dans « Reliées » ; la tuile ouvre la fiche de l'application.
    await page.goto('/pro/parametres/integrations');
    const reliees = page.getByRole('region', { name: /Reliées/ });
    await expect(reliees.getByRole('link', { name: 'Google Agenda : Connecté' })).toBeVisible();
    await sansViolationAxe(page, 'main');
    await reliees.getByRole('link', { name: 'Google Agenda : Connecté' }).click();
    await expect(page).toHaveURL(/integration=calendar-google/);
    const carte = page.getByRole('article', { name: 'Google Agenda' });
    await expect(carte.getByText('Connecté', { exact: true })).toBeVisible();
    await expect(carte.getByText('Compte agent.parcours@gmail.test')).toBeVisible();
    await sansViolationAxe(page, 'main');
    await carte.getByRole('button', { name: 'Déconnecter' }).click();
    await expect(carte.getByRole('radio', { name: /Les garder/ })).toBeChecked();
    await sansViolationAxe(page, 'main');
    await carte.getByRole('button', { name: 'Déconnecter' }).click();
    await expect(carte.getByText('Non relié', { exact: true })).toBeVisible();
    const apres = await apiPour(agent).get('/api/v1/calendar');
    expect(apres.provider).toBeNull();
  } finally {
    await google.close();
  }
});
