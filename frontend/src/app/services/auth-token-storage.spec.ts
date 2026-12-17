import { AtlasTokenStorage } from './auth-token-storage';

describe('AtlasTokenStorage', () => {
  let storage: AtlasTokenStorage;

  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    storage = new AtlasTokenStorage();
  });

  afterEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  it('partage le refresh token entre onglets (localStorage)', () => {
    storage.setItem('refresh_token', 'R1');

    expect(localStorage.getItem('atlas.oidc.refresh_token')).toBe('R1');
    // un autre onglet = une autre instance, même chaîne
    expect(new AtlasTokenStorage().getItem('refresh_token')).toBe('R1');
  });

  it('garde nonce et vérificateur PKCE dans l’onglet (sessionStorage)', () => {
    storage.setItem('PKCE_verifier', 'v');
    storage.setItem('nonce', 'n');

    expect(sessionStorage.getItem('atlas.oidc.PKCE_verifier')).toBe('v');
    expect(localStorage.getItem('atlas.oidc.PKCE_verifier')).toBeNull();
    expect(storage.getItem('nonce')).toBe('n');
  });

  it('garde access et id token en mémoire seulement', () => {
    storage.setItem('access_token', 'A');
    storage.setItem('id_token', 'I');

    expect(storage.getItem('access_token')).toBe('A');
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
    expect(new AtlasTokenStorage().getItem('access_token')).toBeNull();
  });

  it('reprend les jetons d’un autre onglet, sans le refresh token ni les valeurs de l’onglet', () => {
    storage.setItem('PKCE_verifier', 'mien');
    storage.adopt({ access_token: 'A2', expires_at: '123', refresh_token: 'pirate', PKCE_verifier: 'autre' });

    expect(storage.getItem('access_token')).toBe('A2');
    expect(storage.getItem('expires_at')).toBe('123');
    expect(storage.getItem('refresh_token')).toBeNull();
    expect(storage.getItem('PKCE_verifier')).toBe('mien');
  });

  it('tabTokens donne la mémoire à transmettre', () => {
    storage.setItem('access_token', 'A');
    storage.setItem('refresh_token', 'R');

    expect(storage.tabTokens()).toEqual({ access_token: 'A' });
  });

  it('clear efface tout', () => {
    storage.setItem('access_token', 'A');
    storage.setItem('refresh_token', 'R');
    storage.setItem('nonce', 'n');

    storage.clear();

    expect(storage.getItem('access_token')).toBeNull();
    expect(storage.getItem('refresh_token')).toBeNull();
    expect(storage.getItem('nonce')).toBeNull();
  });
});
