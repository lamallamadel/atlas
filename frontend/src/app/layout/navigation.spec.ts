import { NAV_GROUPS, NavContext, visibleGroups } from './navigation';

const base: NavContext = {
  agencyMember: true,
  manager: false,
  admin: false,
  superAdmin: false,
  hasCoop: false,
  hasB2bDemos: false,
  feature: () => true,
};

const ids = (c: NavContext) => visibleGroups(NAV_GROUPS, c).flatMap((g) => g.items.map((i) => i.id));
const groups = (c: NavContext) => visibleGroups(NAV_GROUPS, c).map((g) => g.id);

describe('navigation', () => {
  it("donne à l'agent la journée et les objets métier, sans pilotage ni administration", () => {
    expect(ids({ ...base, feature: (k: string) => k !== 'module.assistant' })).not.toContain('assistant');
    expect(ids(base)).toEqual(['accueil', 'assistant', 'relances', 'agenda', 'reunions', 'taches', 'dossiers', 'contacts', 'clients', 'campagnes', 'annonces', 'programmes', 'parametres']);
    expect(groups(base)).toEqual(['home', 'activite', 'immobilier', 'compte']);
  });

  it('ne montre Atlas Meeting qu’avec son module', () => {
    expect(ids({ ...base, feature: (k: string) => k !== 'module.meeting' })).not.toContain('reunions');
  });

  it('montre la bourse à un agent seulement si son agence est vérifiée, toujours à un manager', () => {
    expect(ids(base)).not.toContain('bourse');
    expect(ids({ ...base, agencyVerified: true })).toContain('bourse');
    expect(ids({ ...base, manager: true })).toContain('bourse');
  });

  it('ajoute le pilotage pour un manager, selon les modules actifs', () => {
    const manager = { ...base, manager: true, feature: (k: string) => k !== 'module.win_loss' };
    expect(ids(manager)).toContain('rapports');
    expect(ids(manager)).toContain('parcours');
    expect(ids(manager)).toContain('validations');
    expect(ids(manager)).toContain('score-leads');
    expect(ids(base)).not.toContain('score-leads');
    expect(ids(base)).not.toContain('validations');
    expect(ids(manager)).not.toContain('gagnes-perdus');
    expect(ids(manager)).not.toContain('regles');
  });

  it("réserve les règles et le suivi des envois à l'administrateur", () => {
    const admin = { ...base, manager: true, admin: true };
    expect(ids(admin)).toEqual(expect.arrayContaining(['regles', 'envois']));
    expect(ids(base)).not.toContain('envois');
  });

  it('montre Agents IA à l’administrateur et au manager, dès qu’un de ses modules est ouvert (CA-AGT-057)', () => {
    const manager = { ...base, manager: true };
    expect(ids(manager)).toContain('agents-ia');
    expect(ids({ ...manager, admin: true })).toContain('agents-ia');
    expect(ids(base)).not.toContain('agents-ia');
    expect(ids({ ...manager, feature: (k: string) => k === 'module.agent.valuation' })).toContain('agents-ia');
    expect(ids({ ...manager, feature: (k: string) => !k.startsWith('module.agent.') })).not.toContain('agents-ia');
    expect(ids({ ...base, agencyMember: false, accountant: true })).not.toContain('agents-ia');
    const entry = NAV_GROUPS.find((g) => g.id === 'administration')!.items.find((i) => i.id === 'agents-ia')!;
    expect(entry.label).toBe('Agents IA');
    expect(entry.route).toBe('/pro/agents-ia');
  });

  it('montre la plateforme au super administrateur seulement', () => {
    expect(ids({ ...base, superAdmin: true, admin: true, manager: true })).toEqual(
      expect.arrayContaining(['a-traiter', 'reglages', 'moderation', 'organisations', 'demandes-agences', 'zones', 'abonnements', 'usage-agences', 'assistant-portail', 'journal']),
    );
    const platform = NAV_GROUPS.find((g) => g.id === 'plateforme')!;
    expect(platform.items.every((i) => i.route.startsWith('/plateforme/'))).toBe(true);
    expect(groups(base)).not.toContain('plateforme');
  });

  it('montre au modérateur la modération, les signalements et son assistant seulement', () => {
    const moderator = { ...base, agencyMember: false, moderator: true };
    expect(ids(moderator)).toEqual(['a-traiter', 'moderation', 'signalements', 'mcp-ia']);
    expect(ids({ ...base, moderator: true })).toEqual(expect.arrayContaining(['agenda', 'moderation']));
  });

  it('ne montre au comptable que la comptabilité et ses paramètres (SF-25)', () => {
    const accountant = { ...base, agencyMember: false, accountant: true, hasCoop: true, hasB2bDemos: true };
    expect(ids(accountant)).toEqual(['comptabilite', 'parametres']);
  });

  it("n'affiche Coop et les demandes de démo que lorsqu'il y en a", () => {
    expect(ids({ ...base, hasCoop: true, hasB2bDemos: true })).toEqual(expect.arrayContaining(['coop', 'demos']));
    expect(groups(base)).not.toContain('commercial');
  });

  it('cache les entrées réservées aux agences à un compte sans rôle agence', () => {
    const none = { ...base, agencyMember: false };
    expect(ids(none)).not.toContain('relances');
    expect(ids(none)).not.toContain('bourse');
    expect(ids(none)).not.toContain('contacts');
    expect(ids(none)).not.toContain('clients');
  });

  it('a des identifiants uniques et des adresses de l’espace Pro ou de la plateforme', () => {
    const all = NAV_GROUPS.flatMap((g) => g.items);
    expect(new Set(all.map((i) => i.id)).size).toBe(all.length);
    expect(all.every((i) => i.route.startsWith('/pro/') || i.route.startsWith('/plateforme/'))).toBe(true);
  });
});
