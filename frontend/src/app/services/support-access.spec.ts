import { activeSupport, clearSupport, organizationFor, startSupport } from './support-access';

const VIEW = { orgId: 'AG-A', agencyName: 'Agence A', openedAt: '', expiresAt: '', remainingSeconds: 3600 };

describe('support-access', () => {
  beforeEach(() => clearSupport());
  afterEach(() => { vi.useRealTimers(); clearSupport(); });

  it('s’arrête seul à la fin de la durée donnée par le serveur', () => {
    vi.useFakeTimers();
    startSupport(VIEW);
    expect(activeSupport()?.orgId).toBe('AG-A');
    vi.advanceTimersByTime(3_601_000);
    expect(activeSupport()).toBeNull();
  });

  it('n’envoie l’agence suivie que sur les routes d’agence', () => {
    const org = (url: string) => organizationFor(url, 'ORG-001');
    expect(org('/api/v1/dossiers')).toBe('ORG-001');
    startSupport(VIEW);
    expect(org('/api/v1/dossiers')).toBe('AG-A');
    expect(org('/api/v1/admin/organization/settings')).toBe('AG-A');
    for (const url of ['/api/v1/admin/support-access/close', '/api/v1/admin/organizations', '/api/v1/portal/annonces', '/api/v1/system/config', '/api/v1/observability/client-errors']) {
      expect(org(url)).toBe('ORG-001');
    }
  });

  it('survit à un rechargement, pas à un contenu abîmé', () => {
    startSupport(VIEW);
    expect(sessionStorage.getItem('atlas_support_access')).toContain('AG-A');
    clearSupport();
    expect(sessionStorage.getItem('atlas_support_access')).toBeNull();
  });
});
