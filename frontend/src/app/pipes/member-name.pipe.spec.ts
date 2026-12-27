import { canFollowDossiers } from '../services/team-api.service';
import { memberName } from './member-name.pipe';

describe('memberName', () => {
  const id = '6fa64256-d16f-45df-9766-ab6e65a26c9e';

  it('donne le nom du membre, jamais son identifiant', () => {
    expect(memberName(id, [{ userId: id, name: 'Manager Demo' }])).toBe('Manager Demo');
    expect(memberName(id, [])).toBe('un membre de l’agence');
    expect(memberName(null, [])).toBe('un membre de l’agence');
  });

  it('garde un auteur déjà lisible', () => {
    expect(memberName('Équipe Atlas', [])).toBe('Équipe Atlas');
    expect(memberName('system', [])).toBe('Atlas');
  });

  it('ne propose pas le comptable pour suivre un dossier', () => {
    expect(canFollowDossiers({ role: 'ACCOUNTANT' })).toBe(false);
    expect(canFollowDossiers({ role: 'AGENT' })).toBe(true);
    expect(canFollowDossiers({ role: null })).toBe(true);
  });
});
