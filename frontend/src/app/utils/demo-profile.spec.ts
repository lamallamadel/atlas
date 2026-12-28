import { demoProfileLines } from './demo-profile';

describe('demoProfileLines', () => {
  it('donne une ligne par réponse, avec les libellés du formulaire', () => {
    expect(demoProfileLines({ city: 'Tanger', actorType: 'agence', teamSize: '4-10', desiredPlan: 'reseau', needs: ['CRM & leads', ' '] })).toEqual([
      { label: 'Ville', value: 'Tanger' },
      { label: 'Profil', value: 'Agence' },
      { label: 'Équipe', value: '4-10 personnes' },
      { label: 'Offre souhaitée', value: 'Réseau' },
      { label: 'Besoins', value: 'CRM & leads' },
    ]);
  });

  it('ne montre rien sans profil, et garde un code inconnu tel quel', () => {
    expect(demoProfileLines(null)).toEqual([]);
    expect(demoProfileLines({ actorType: 'AGENCY' })).toEqual([{ label: 'Profil', value: 'AGENCY' }]);
  });
});
