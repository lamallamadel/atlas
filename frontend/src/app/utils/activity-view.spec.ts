import { activityView, dayLabel, groupByDay, channelName, failureLabel } from './activity-view';

const view = (type: string, content = '') => activityView({ type, content, createdAt: '2026-12-14T11:20:00' });

describe('chronologie du dossier', () => {
  it('traduit les textes du serveur : ni code, ni anglais', () => {
    expect(view('STATUS_CHANGE', 'Status changed from CRM_QUALIFYING to CRM_QUALIFIED')).toMatchObject({ category: 'step', title: 'Étape : En qualification → Qualifié', text: '' });
    expect(view('STATUS_CHANGE', 'Status changed from CRM_NEW to CRM_CLOSED_LOST: Prix trop élevé').text).toBe('Prix trop élevé');
    expect(view('STATUS_CHANGE', 'Status changed from null to CRM_NEW: Initial dossier creation')).toMatchObject({ title: 'Dossier créé', text: '' });
    expect(view('MESSAGE_SENT', 'Outbound WHATSAPP message sent to +212600000001')).toMatchObject({ category: 'msg', title: 'Message WhatsApp envoyé', text: 'À +212600000001' });
    expect(view('MESSAGE_FAILED', 'Outbound EMAIL message failed: BOUNCED').title).toBe('Message e-mail non envoyé');
    expect(view('MESSAGE_FAILED', 'Outbound EMAIL message failed: CONFIG_ERROR').text).toContain('n’a pas encore relié ce canal');
    expect(view('MESSAGE_FAILED', 'Outbound EMAIL message failed: CODE_INCONNU').text).not.toContain('CODE_INCONNU');
    expect(view('APPOINTMENT_SCHEDULED', 'Appointment scheduled for 2026-12-17T15:00 at Malabata')).toMatchObject({ category: 'visit', title: 'Rendez-vous créé', text: 'jeudi 17 décembre à 15:00, Malabata' });
    expect(view('CONSENT_GRANTED', 'Consent granted for MARKETING via WHATSAPP')).toMatchObject({ title: 'Accord donné', text: 'WhatsApp, prospection' });
    expect(view('CALL_LOGGED', 'Appel sortant\u00a0: joint, 12\u00a0min. Cherche un 3 pièces.')).toMatchObject({ category: 'call', title: 'Appel sortant\u00a0: joint, 12\u00a0min', text: 'Cherche un 3 pièces.' });
    expect(view('TYPE_FUTUR').title).toBe('Événement');
  });

  it('ne touche pas au texte d’une note, même en anglais', () => {
    expect(view('NOTE', 'Status changed from A to B').text).toBe('Status changed from A to B');
  });

  it('regroupe par jour', () => {
    const now = new Date(2026, 11, 16, 9);
    expect(dayLabel('2026-12-16T08:00:00', now)).toBe('Aujourd’hui');
    expect(dayLabel('2026-12-15T23:59:00', now)).toBe('Hier');
    expect(dayLabel('2026-12-14T11:00:00', now)).toBe('Lundi 14 décembre');
    expect(dayLabel('2025-12-14T11:00:00', now)).toBe('Dimanche 14 décembre 2025');
    expect(groupByDay([{ createdAt: '2026-12-16T08:00:00' }, { createdAt: '2026-12-14T11:00:00' }, { createdAt: '2026-12-14T10:00:00' }], now).map(g => [g.day, g.items.length]))
      .toEqual([['Aujourd’hui', 1], ['Lundi 14 décembre', 2]]);
  });

  it('la demande écrite par le client se lit comme un message, pas comme une note', () => {
    const v = activityView({ type: 'NOTE', content: 'Je cherche un T3', createdAt: '2026-12-30T10:00:00', metadata: { kind: 'CLIENT_REQUEST' } });
    expect([v.category, v.title, v.text]).toEqual(['msg', 'Demande du client', 'Je cherche un T3']);
  });

  it('une cause d’échec se lit en français', () => {
    expect([failureLabel('CONFIG_ERROR'), failureLabel('X_Y'), channelName('IN_APP')]).toEqual(['Canal non relié', 'Autre échec (X_Y)', 'Alertes dans Atlas']);
  });
});
