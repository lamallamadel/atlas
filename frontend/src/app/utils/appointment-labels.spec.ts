import { appointmentTitle, assigneeLabel, formatSlot } from './appointment-labels';

describe('Libellés des rendez-vous', () => {
  it('titre par le nom du client, numéro seulement sans nom', () => {
    expect(appointmentTitle({ id: 7, leadName: 'Karim Alaoui' })).toBe('Karim Alaoui');
    expect(appointmentTitle({ id: 7, leadName: '  ' })).toBe('Rendez-vous n° 7');
    expect(appointmentTitle({ id: 7 })).toBe('Rendez-vous n° 7');
  });

  it('nomme l’agent, identifiant seulement si le nom manque', () => {
    expect(assigneeLabel({ assignedTo: 'demo-agent1', assignedToName: 'Yassine Alaoui' })).toBe('Yassine Alaoui');
    expect(assigneeLabel({ assignedTo: 'demo-agent1' })).toBe('demo-agent1');
    expect(assigneeLabel({})).toBeNull();
  });

  it('donne le jour et l’heure d’un rendez-vous', () => {
    expect(formatSlot('2026-12-17T10:00:00')).toBe('jeu. 17 déc. à 10:00');
  });
});
