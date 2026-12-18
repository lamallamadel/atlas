import { callbackNotice, safeReturnUrl, sessionNotice, withCrossTabLock } from './auth-session';

describe('safeReturnUrl', () => {
  it('garde un chemin de l’application, paramètres compris', () => {
    expect(safeReturnUrl('/pro/mandats?onglet=bourse&demande=12')).toBe('/pro/mandats?onglet=bourse&demande=12');
    expect(safeReturnUrl('/proprietaire')).toBe('/proprietaire');
  });

  it('refuse une autre origine', () => {
    expect(safeReturnUrl('//evil.example/x')).toBeNull();
    expect(safeReturnUrl('/\\evil.example')).toBeNull();
    expect(safeReturnUrl('https://evil.example/')).toBeNull();
    expect(safeReturnUrl('javascript:alert(1)')).toBeNull();
    expect(safeReturnUrl('/pro\n//evil')).toBeNull();
  });

  it('refuse les pages de connexion (boucle)', () => {
    expect(safeReturnUrl('/login')).toBeNull();
    expect(safeReturnUrl('/login?state=expiree')).toBeNull();
    expect(safeReturnUrl('/auth/callback?code=x')).toBeNull();
    expect(safeReturnUrl('/access-denied?raison=agence')).toBeNull();
    // « Se reconnecter » depuis cette page ne doit pas y ramener.
    expect(safeReturnUrl('/session-expired')).toBeNull();
  });

  it('refuse le vide', () => {
    expect(safeReturnUrl(null)).toBeNull();
    expect(safeReturnUrl('')).toBeNull();
    expect(safeReturnUrl('   ')).toBeNull();
  });
});

describe('sessionNotice', () => {
  it('donne le texte et le genre de chaque motif', () => {
    expect(sessionNotice('inactivite')?.text).toContain('30 minutes');
    expect(sessionNotice('deconnecte')?.kind).toBe('info');
    expect(sessionNotice('indisponible')?.kind).toBe('error');
  });

  it('ignore un motif inconnu', () => {
    expect(sessionNotice('nimporte')).toBeNull();
    expect(sessionNotice(null)).toBeNull();
    expect(sessionNotice('constructor')).toBeNull();
  });
});

describe('callbackNotice', () => {
  it('traduit les erreurs OIDC', () => {
    expect(callbackNotice('access_denied')).toBe('annulee');
    expect(callbackNotice('login_required')).toBe('expiree');
    expect(callbackNotice('temporarily_unavailable')).toBe('indisponible');
    expect(callbackNotice('invalid_request')).toBe('invalide');
    expect(callbackNotice('autre_chose')).toBe('echec');
  });
});

describe('withCrossTabLock', () => {
  const original = Object.getOwnPropertyDescriptor(navigator, 'locks');

  afterEach(() => {
    if (original) {
      Object.defineProperty(navigator, 'locks', original);
    } else {
      delete (navigator as unknown as Record<string, unknown>)['locks'];
    }
  });

  it('passe par navigator.locks quand il existe', async () => {
    const request = vi.fn((_name: string, cb: () => Promise<string>) => cb());
    Object.defineProperty(navigator, 'locks', { value: { request }, configurable: true });

    await expect(withCrossTabLock('verrou', async () => 'ok')).resolves.toBe('ok');
    expect(request).toHaveBeenCalledWith('verrou', expect.any(Function));
  });

  it('exécute directement sans Web Locks', async () => {
    Object.defineProperty(navigator, 'locks', { value: undefined, configurable: true });

    await expect(withCrossTabLock('verrou', async () => 42)).resolves.toBe(42);
  });
});
